"""Treina o classificador de mensagens (pt-BR sintetico + SMS Spam Collection em ingles)."""
import json
from common import *
from corpus_pt import generate
from sklearn.linear_model import SGDClassifier
from sklearn.metrics import roc_auc_score

rng = np.random.default_rng(7)
pt = generate(rng)
en = []
for l in open(DATA / "uci_sms" / "SMSSpamCollection", encoding="utf-8"):
    label, text = l.rstrip("\n").split("\t", 1)
    en.append((text, int(label == "spam"), "en:" + text))          # textos repetidos ficam na mesma particao
rows = pt + en
y = np.array([r[1] for r in rows])
is_pt = np.array([not r[2].startswith("en:") for r in rows])
# Particao por modelo de frase: variacoes do mesmo modelo nunca se dividem entre treino e validacao.
part = np.array([fnv("m:" + r[2]) % 5 for r in rows])
X = text_matrix([r[0] for r in rows])
weight = np.where(is_pt, 2.0, 1.0)


def fit(mask):
    m = SGDClassifier(loss="log_loss", alpha=2e-5, max_iter=30, tol=None, class_weight="balanced", random_state=7, average=True)
    return m.fit(X[mask], y[mask], sample_weight=weight[mask])


oof = np.zeros(len(rows))
for k in range(5):
    m = fit(part != k)
    oof[part == k] = m.predict_proba(X[part == k])[:, 1]
final = fit(np.ones(len(rows), bool))
q, scale = quantize(final.coef_[0]); bias = float(final.intercept_[0])
warn = float(np.quantile(oof[y == 0], 0.98)); block = float(np.quantile(oof[y == 0], 0.995))

hold = json.loads((TEST_RES / "holdout_pt.json").read_text(encoding="utf-8"))
hy = np.array([h["y"] for h in hold]); hs = scores(text_matrix([h["t"] for h in hold]), q, scale, bias)
rate = lambda s, t: round(float((s >= t).mean()), 4)
report = {
    "exemplos": {"pt_sintetico": len(pt), "ingles_uci": len(en)},
    "validacao_cruzada": {n: {"roc_auc": round(roc_auc_score(y[m], oof[m]), 4), "recall_aviso": rate(oof[m & (y == 1)], warn), "falso_positivo_aviso": rate(oof[m & (y == 0)], warn)} for n, m in (("pt_modelos_de_frase_ineditos", is_pt), ("ingles_uci", ~is_pt))},
    "holdout_manual_pt": {"n": len(hold), "roc_auc": round(roc_auc_score(hy, hs), 4), "recall_aviso": rate(hs[hy == 1], warn), "falso_positivo_aviso": rate(hs[hy == 0], warn)},
    "limiares": {"aviso": round(warn, 4), "bloqueio": round(block, 4)},
}
save_model(RES / "message_model.bin", q, scale, bias, warn, block)
golden = [r[0] for r in rows[:: max(1, len(rows) // 200)]] + [h["t"] for h in hold]
(TEST_RES / "message_golden.json").write_text(json.dumps([{"t": t, "p": round(float(p), 6)} for t, p in zip(golden, scores(text_matrix(golden), q, scale, bias))], ensure_ascii=False), encoding="utf-8")
(ROOT / "ml" / "reports").mkdir(exist_ok=True)
(ROOT / "ml" / "reports" / "messages.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
print(json.dumps(report, indent=1, ensure_ascii=False))
