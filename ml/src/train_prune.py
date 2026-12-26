"""Encolhe o e5-small para celular: mantem so as pecas de vocabulario com caracteres de portugues/ingles.

96 dos 118 MB sao a tabela de embeddings de ~100 idiomas. O protobuf do ONNX e reescrito direto,
trocando apenas as linhas dessa tabela; o resto da rede fica identico.
"""
import json, struct
from common import *
from embed import MODELS, cut, embed, run, session
from tokenizers import Tokenizer

TENSOR = "embeddings.word_embeddings.weight_quantized"
OK = set("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789áàâãäéèêëíìîïóòôõöúùûüçñÁÀÂÃÉÊÍÓÔÕÚÜÇÑ▁ºª°€£§«»“”‘’–—…•·")
OK |= {chr(c) for c in range(33, 127)}
ASSETS = ROOT / "app" / "src" / "main" / "assets" / "neural"


def varint(b, p):
    r = s = 0
    while True:
        c = b[p]; p += 1; r |= (c & 127) << s; s += 7
        if c < 128: return r, p


def enc(n):
    o = bytearray()
    while n > 127: o.append(n & 127 | 128); n >>= 7
    return bytes(o) + bytes([n])


def fields(b, p, e):
    while p < e:
        start = p; k, p = varint(b, p); w = k & 7
        if w == 0: v, p = varint(b, p); yield k >> 3, start, p, v
        elif w == 2: n, p = varint(b, p); yield k >> 3, start, p + n, (p, p + n); p += n
        else: p += 4 if w == 5 else 8; yield k >> 3, start, p, None


def ld(field, payload): return enc(field << 3 | 2) + enc(len(payload)) + payload


def rewrite(b, keep):
    out = []
    for f, s, e, v in fields(b, 0, len(b)):
        if f != 7: out.append(b[s:e]); continue
        graph = []
        for gf, gs, ge, gv in fields(b, *v):
            if gf == 5:
                parts = list(fields(b, *gv))
                if any(pf == 8 and b[slice(*pv)] == TENSOR.encode() for pf, _, _, pv in parts):
                    raw = next(pv for pf, _, _, pv in parts if pf == 9)
                    table = np.frombuffer(b, np.uint8, raw[1] - raw[0], raw[0]).reshape(-1, 384)[keep]
                    t = b"".join(b[ps:pe] for pf, ps, pe, _ in parts if pf not in (1, 9))
                    graph.append(ld(5, enc(8) + enc(len(keep)) + enc(8) + enc(384) + t + ld(9, table.tobytes()))); continue
            graph.append(b[gs:ge])
        out.append(ld(7, b"".join(graph)))
    return b"".join(out)


tj = json.loads((MODELS / "e5-tokenizer.json").read_text(encoding="utf-8"))
vocab = tj["model"]["vocab"]
# 0..3 = <s> <pad> </s> <unk>. Um emoji vira <unk>, o que nao muda o sentido de uma mensagem.
keep = [0, 1, 2, 3] + [i for i in range(4, len(vocab)) if vocab[i][0] and set(vocab[i][0]) <= OK]
print("vocabulario:", len(vocab), "->", len(keep))
tj["model"]["vocab"] = [vocab[i] for i in keep]
tj["added_tokens"] = [a for a in tj["added_tokens"] if a["id"] < 4]
small_tok = json.dumps(tj, ensure_ascii=False)
ASSETS.mkdir(parents=True, exist_ok=True)
(MODELS / "e5-small-pt.onnx").write_bytes(rewrite((MODELS / "e5-small-int8.onnx").read_bytes(), np.array(keep)))
(MODELS / "e5-pt-tokenizer.json").write_text(small_tok, encoding="utf-8")
(ASSETS / "e5-small-pt.onnx").write_bytes((MODELS / "e5-small-pt.onnx").read_bytes())
with open(ASSETS / "vocab.bin", "wb") as f:                     # int32 n; depois: tamanho u8, utf-8, score float32
    f.write(struct.pack(">i", len(keep)))
    for i in keep:
        p = vocab[i][0].encode("utf-8"); f.write(struct.pack(">B", len(p)) + p + struct.pack(">f", vocab[i][1]))

texts = [h["t"] for n in ("holdout_pt.json", "dev_pt.json") for h in json.loads((TEST_RES / n).read_text(encoding="utf-8"))]
a = embed(texts); tok = Tokenizer.from_str(small_tok).compile(); s = session(MODELS / "e5-small-pt.onnx")
full = Tokenizer.from_file(str(MODELS / "e5-tokenizer.json")).compile()
b = np.stack([run(s, cut(tok.encode("query: " + t).ids)) for t in texts])
same = np.mean([[keep[i] for i in tok.encode(t).ids] == full.encode(t).ids for t in texts])
cos = (a * b).sum(1)
print(f"tamanho {(MODELS / 'e5-small-pt.onnx').stat().st_size / 1e6:.1f} MB | frases com tokens identicos {same:.0%} | cosseno minimo {cos.min():.5f} medio {cos.mean():.5f}")
extra = ["", "a", "  dois   espacos ", "R$ 1.250,00", "Olá!! 😀 clique http://x.top/a?b=1", "ﬁm ½ Ⅳ", "ÇÃO\n\tlinha", "日本語 teste", "PIX" * 60]
(TEST_RES / "tokens_golden.json").write_text(json.dumps([{"t": t, "ids": " ".join(map(str, tok.encode(t).ids))} for t in texts + extra], ensure_ascii=False), encoding="utf-8")
