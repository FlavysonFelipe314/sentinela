"""Cabeca de classificacao sobre embeddings multilingues."""
import json, sys
from common import *
from corpus_pt import generate
import corpus_pt_livre as livre
from embed import embed
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import roc_auc_score

rng = np.random.default_rng(7)
rows = [(t, 1, f"L1-{i}", 3.0) for i, t in enumerate(livre.SCAM)] + [(t, 0, f"L0-{i}", 3.0) for i, t in enumerate(livre.HAM)]
rows += [(t, y, g, 0.4) for t, y, g in generate(rng, 8)]
uci = [l.rstrip("\n").split("\t", 1) for l in open(DATA / "uci_sms" / "SMSSpamCollection", encoding="utf-8")]
for lab, n in (("spam", 300), ("ham", 600)):
    pick = sorted({t for l, t in uci if l == lab})
    rows += [(pick[i], int(lab == "spam"), "en" + pick[i], 0.3) for i in rng.choice(len(pick), n, replace=False)]
y = np.array([r[1] for r in rows]); w = np.array([r[3] for r in rows]); free = np.array([r[2][0] == "L" for r in rows])
part = np.array([fnv("n:" + r[2]) % 5 for r in rows])
X = embed([r[0] for r in rows])
mean = X.mean(0)


def fit(m, C):
    return LogisticRegression(C=C, max_iter=2000, class_weight="balanced").fit((X[m] - mean) * 10, y[m], sample_weight=w[m])


def oof(C):
    p = np.zeros(len(rows))
    for k in range(5):
        p[part == k] = fit(part != k, C).predict_proba((X[part == k] - mean) * 10)[:, 1]
    return p


cv = {C: oof(C) for C in (0.01, 0.03, 0.1, 0.3, 1.0)}
auc = {C: roc_auc_score(y[free], p[free]) for C, p in cv.items()}
C = max(auc, key=auc.get)
warn, block = (float(np.quantile(cv[C][free & (y == 0)], q)) for q in (0.95, 0.985))
clf = fit(np.ones(len(rows), bool), C)
print("AUC frases livres (validacao cruzada):", {c: round(a, 4) for c, a in auc.items()}, "limiares", round(warn, 3), round(block, 3))


def evaluate(name):
    h = json.loads((TEST_RES / name).read_text(encoding="utf-8"))
    hy = np.array([i["y"] for i in h]); t = [i["t"] for i in h]
    p = clf.predict_proba((embed(t) - mean) * 10)[:, 1]
    return {"roc_auc": round(roc_auc_score(hy, p), 4), "golpes": f"{(p[hy == 1] >= warn).sum()}/{(hy == 1).sum()}", "falsos": f"{(p[hy == 0] >= warn).sum()}/{(hy == 0).sum()}"}


if __name__ == "__main__":
    for n in sys.argv[1:] or ["holdout_pt.json", "dev_pt.json"]:
        if n.endswith(".json"): print(n, evaluate(n))
    if "nao_exportar" not in sys.argv:
        import struct
        wt = (clf.coef_[0] * 10).astype(np.float32); b = float(clf.intercept_[0] - (clf.coef_[0] * 10) @ mean)
        (RES / "neural_head.bin").write_bytes(b"SNNH" + struct.pack(">iifff", 1, len(wt), b, warn, block) + wt.astype(">f4").tobytes())
        texts = [h["t"] for n in ("holdout_pt.json", "dev_pt.json", "blind_pt.json", "blind2_pt.json") for h in json.loads((TEST_RES / n).read_text(encoding="utf-8"))]
        E = embed(texts); p = 1 / (1 + np.exp(-(E @ wt + b)))
        (TEST_RES / "neural_golden.json").write_text(json.dumps([{"t": t, "p": round(float(v), 5)} for t, v in zip(texts, p)], ensure_ascii=False), encoding="utf-8")
        np.concatenate([E[0], [p[0]]]).astype(">f4").tofile(TEST_RES / "embedding_golden.bin")
