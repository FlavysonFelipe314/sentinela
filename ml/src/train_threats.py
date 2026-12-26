"""Monta a base de ameacas conhecidas que vai dentro do app, a partir de listas publicas ja baixadas.

SENTINELA_THREATS aponta para a pasta com phishing.txt (Phishing.Database, MIT), ioc.yaml e watchware.yaml
(AssoEchap/stalkerware-indicators, CC-BY 4.0). As listas sao dados de terceiros: so viram texto e hashes.
"""
import hashlib, os, yaml
from common import *
SRC = Path(os.environ["SENTINELA_THREATS"])
HOST = re.compile(r"(?=.{4,253}$)([a-z0-9_]([a-z0-9_-]{0,61}[a-z0-9_])?\.)+[a-z][a-z0-9-]{1,62}")
h8 = lambda d: hashlib.sha256(d.encode()).digest()[:8]
hosts = {l.strip().lower().removeprefix("www.") for l in (SRC / "phishing.txt").read_text(encoding="utf-8", errors="ignore").splitlines()}
hosts = {h for h in hosts if HOST.fullmatch(h)}
# Certificados de teste publicos do Android: qualquer um pode assinar com eles.
PUBLIC = {"61ED377E85D386A8DFEE6B864BD85B0BFAA5AF81", "27196E386B875E76ADF700E7EA84E4C6EEE33DFA", "5B368CFF2DA2686996BC95EAC190EAA4F5630FE5", "B79DF4A82E90B57EA76525AB7037AB238A42F5D3"}
rows = []; c2 = set()
for f in ("ioc.yaml", "watchware.yaml"):
    for a in yaml.safe_load((SRC / f).read_text(encoding="utf-8")):
        pk = sorted({p.strip() for p in a.get("packages") or [] if re.fullmatch(r"[A-Za-z][\w.]+", str(p).strip())})
        ce = sorted({str(c).upper() for c in a.get("certificates") or [] if re.fullmatch(r"[0-9A-Fa-f]{40}", str(c))} - PUBLIC)
        rows.append("|".join([re.sub(r"[|\n]", " ", a["name"]), "spy" if a["type"] == "stalkerware" else "watch", ",".join(pk), ",".join(ce)]))
        if a["type"] == "stalkerware": c2 |= {d for d in ((a.get("c2") or {}).get("domains") or []) if HOST.fullmatch(str(d))}
(RES / "spies.txt").write_text("# Fonte: Echap, stalkerware-indicators, CC-BY 4.0. nome|tipo|pacotes|certificados SHA-1\n" + "\n".join(rows) + "\n", encoding="utf-8", newline="\n")
data = sorted({h8(h) for h in hosts | c2})
(RES / "phishing.bin").write_bytes(b"".join(data))
rep = (RES / "reputation.bin").read_bytes(); rep = {rep[i:i + 8] for i in range(0, len(rep), 8)}
print(f"sites {len(data)}, espioes {len(rows)}, dominios de espioes {len(c2)}, listados que tambem sao populares: {sum(h8(h) in rep for h in hosts)}")
print("exemplos populares na lista:", sorted(h for h in hosts if h8(h) in rep)[:25])
