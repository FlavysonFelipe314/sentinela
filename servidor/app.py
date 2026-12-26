"""Ponte entre o Sentinela e o Ollama Cloud.

Existe para a chave da conta não ir dentro do APK. Não guarda nem registra conversa: só contadores em memória.
As ferramentas são executadas no celular; aqui só passam o pedido e o resultado.
"""
import asyncio, collections, contextlib, ipaddress, json, os, pathlib, re, time

import httpx
from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse, StreamingResponse

ROOT = pathlib.Path(__file__).parent
RES = next(p for p in (ROOT / "recursos", ROOT.parent / "core/src/main/resources/sentinela") if p.is_dir())
SYSTEM = (RES / "chat-system.txt").read_text(encoding="utf8")
SPECS = json.loads((RES / "chat-tools.json").read_text(encoding="utf8"))
TOOLS = [{"type": "function", "function": {"name": s["name"], "description": s["description"], "parameters": {
    "type": "object", "properties": {k: {"type": "string", "description": v} for k, v in s.get("args", {}).items()}, "required": list(s.get("args", {}))}}} for s in SPECS]
NAMES = {s["name"]: set(s.get("args", {})) for s in SPECS}

KEY = os.environ.get("OLLAMA_API_KEY", "")
URL = os.environ.get("OLLAMA_URL", "https://ollama.com" if KEY else "http://localhost:11434")
MODEL = os.environ.get("MODELO", "gemma4" if KEY else "gemma4:cloud")
USD_IN, USD_OUT = float(os.environ.get("USD_ENTRADA", ".14")), float(os.environ.get("USD_SAIDA", ".40"))  # por milhão de tokens
DAY_USD = float(os.environ.get("TETO_USD_DIA", "0.50"))
DAY_DEVICE = int(os.environ.get("PEDIDOS_DIA_APARELHO", "200"))
MINUTE_IP = int(os.environ.get("PEDIDOS_MINUTO_IP", "30"))
PROXY = os.environ.get("ATRAS_DE_PROXY") == "1"
# https://www.cloudflare.com/ips (conferido em 26/12/2026)
CLOUDFLARE = [ipaddress.ip_network(x) for x in """173.245.48.0/20 103.21.244.0/22 103.22.200.0/22 103.31.4.0/22 141.101.64.0/18 108.162.192.0/18
190.93.240.0/20 188.114.96.0/20 197.234.240.0/22 198.41.128.0/17 162.158.0.0/15 104.16.0.0/13 104.24.0.0/14 172.64.0.0/13 131.0.72.0/22
2400:cb00::/32 2606:4700::/32 2803:f800::/32 2405:b500::/32 2405:8100::/32 2a06:98c0::/29 2c0f:f248::/32""".split()]
MAX_BODY, MAX_CHARS, MAX_TEXT, MAX_MESSAGES = 200_000, 40_000, 8_000, 60

app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
slots = asyncio.Semaphore(int(os.environ.get("SIMULTANEOS", "3")))  # limite do plano do Ollama


class Meter:
    """Contadores do dia, só em memória. Reiniciar o serviço zera."""
    def __init__(self): self.day = None; self.usd = 0.0; self.devices = collections.Counter(); self.ips = {}

    def allow(self, device, ip, now=None):
        now = now or time.time(); day = int(now // 86_400)
        if day != self.day: self.day, self.usd = day, 0.0; self.devices.clear(); self.ips.clear()
        q = self.ips.setdefault(ip, collections.deque())
        while q and q[0] < now - 60: q.popleft()
        if self.usd >= DAY_USD: return "O limite de hoje da conversa online acabou. Amanhã ela volta."
        if len(q) >= MINUTE_IP: return "Muitas mensagens seguidas. Espere um minuto."
        if self.devices[device] >= DAY_DEVICE: return "Você chegou ao limite de mensagens de hoje."
        q.append(now); self.devices[device] += 1

    def spend(self, tin, tout): self.usd += (tin * USD_IN + tout * USD_OUT) / 1e6


meter = Meter()


def clean(messages):
    """Só deixa passar conversa e resultado de ferramenta conhecida. None se não for uma conversa válida."""
    if not isinstance(messages, list) or not 0 < len(messages) <= MAX_MESSAGES: return None
    out, total = [], 0
    for m in messages:
        if not isinstance(m, dict) or not isinstance(m.get("content", ""), str): return None
        role, text = m.get("role"), m.get("content", ""); total += len(text)
        if len(text) > MAX_TEXT or total > MAX_CHARS: return None
        if role == "user": out.append({"role": role, "content": text})
        elif role == "tool" and m.get("tool_name") in NAMES: out.append({"role": role, "tool_name": m["tool_name"], "content": text})
        elif role == "assistant":
            calls = m.get("tool_calls") or []
            if not isinstance(calls, list) or len(calls) > 8: return None
            calls = [call(c.get("function") if isinstance(c, dict) else None) for c in calls]
            if None in calls: return None
            total += sum(len(json.dumps(c)) for c in calls)
            out.append({"role": role, "content": text, **({"tool_calls": [{"function": c} for c in calls]} if calls else {})})
        else: return None
    return out if total <= MAX_CHARS and out[0]["role"] == "user" and out[-1]["role"] in ("user", "tool") else None


def call(f):
    if not isinstance(f, dict) or f.get("name") not in NAMES: return None
    args = f.get("arguments") or {}
    if not isinstance(args, dict): return None
    return {"name": f["name"], "arguments": {k: str(v)[:4_000] for k, v in args.items() if k in NAMES[f["name"]]}}


def line(**k): return json.dumps(k, ensure_ascii=False) + "\n"


async def talk(messages):
    body = {"model": MODEL, "messages": [{"role": "system", "content": SYSTEM}, *messages], "tools": TOOLS, "stream": True,
            "think": "low" if "gpt-oss" in MODEL else False, "options": {"temperature": 0.3, "num_predict": 500}}
    try:
        async with asyncio.timeout(75), slots, httpx.AsyncClient(timeout=60) as http:
            for attempt in range(3):
                r = await http.send(http.build_request("POST", URL + "/api/chat", json=body, headers={"Authorization": f"Bearer {KEY}"} if KEY else {}), stream=True)
                if r.status_code < 500 or attempt == 2: break
                await r.aclose(); await asyncio.sleep(0.5 * (attempt + 1))  # o Ollama às vezes devolve 502 passageiro
            async with contextlib.aclosing(r):
                if r.status_code != 200:
                    print("modelo respondeu", r.status_code, flush=True)
                    yield line(erro="A IA está indisponível agora."); return
                done = False
                async for raw in r.aiter_lines():
                    if not raw.strip(): continue
                    d = json.loads(raw)
                    if d.get("error"): print("modelo devolveu erro", flush=True); yield line(erro="A IA está indisponível agora."); return
                    m = d.get("message") or {}
                    if m.get("content"): yield line(texto=m["content"])
                    for c in m.get("tool_calls") or []:
                        f = call(c.get("function"))
                        if f: yield line(ferramenta=f["name"], argumentos=f["arguments"])
                    if d.get("done"): done = True; meter.spend(d.get("prompt_eval_count", 0), d.get("eval_count", 0))
                yield line(fim=True) if done else line(erro="A resposta foi interrompida.")
    except (httpx.HTTPError, TimeoutError, ValueError) as e:
        print("falha ao falar com o modelo:", type(e).__name__, flush=True)  # nunca o conteúdo
        yield line(erro="A IA está indisponível agora.")


def no(status, text): return JSONResponse({"erro": text}, status)


def origin(headers, peer):
    """IP de quem pediu. Só acredita no cabeçalho do Cloudflare quando a conexão veio mesmo dele."""
    # Atrás do Traefik, o último endereço da lista é o que ele mesmo viu; os anteriores podem ser forjados.
    ip = (headers.get("x-forwarded-for", "").split(",")[-1].strip() if PROXY else "") or peer
    try:
        if PROXY and any(ipaddress.ip_address(ip) in n for n in CLOUDFLARE):
            real = ipaddress.ip_address(headers.get("cf-connecting-ip", ""))
            return str(ipaddress.ip_network(f"{real}/64", strict=False)) if real.version == 6 else str(real)  # em IPv6, uma casa tem um /64 inteiro
    except ValueError: pass
    return ip


@app.post("/v1/conversa")
async def chat(req: Request):
    raw = b""
    async for part in req.stream():
        raw += part
        if len(raw) > MAX_BODY: return no(413, "Mensagem grande demais.")
    device = req.headers.get("x-aparelho", "")
    if not re.fullmatch(r"[0-9a-f-]{36}", device): return no(400, "Pedido inválido.")
    try: messages = clean(json.loads(raw).get("mensagens"))
    except (ValueError, AttributeError): messages = None
    if messages is None: return no(400, "Pedido inválido.")
    refused = meter.allow(device, origin(req.headers, req.client.host if req.client else "?"))
    if refused: return no(429, refused)
    return StreamingResponse(talk(messages), media_type="application/x-ndjson", headers={"Cache-Control": "no-store", "X-Accel-Buffering": "no"})


@app.get("/saude")
def health(): return {"ok": True}
