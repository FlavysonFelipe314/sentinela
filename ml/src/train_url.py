"""Treina o classificador de dominios. So o host entra no modelo: ver docs/MODELOS.md sobre o vies da base."""
import csv, hashlib, json, re
from common import *
from joblib import Parallel, delayed
from sklearn.linear_model import SGDClassifier
from sklearn.metrics import average_precision_score, roc_auc_score

rng = np.random.default_rng(7)
SUBS = ("m app login mail api blog loja shop docs accounts suporte conta portal minhaconta news static cdn ajuda help "
        "cliente store auth secure en pt status web servicos sistemas dev support my").split()
MAX_PER_DOMAIN = 100      # impede que web.app & cia dominem o treino
TOP_REPUTATION = 20_000

raw = []
with open(DATA / "phiusiil" / "PhiUSIIL_Phishing_URL_Dataset.csv", encoding="utf-8-sig", newline="") as f:
    for r in csv.DictReader(f):
        raw.append((r["URL"], 1 - int(r["label"])))        # na base original, 1 = legitimo
shape = np.array([bool(re.fullmatch(r"https://www\.[^/]+/?", u)) for u, _ in raw])
y_raw = np.array([y for _, y in raw])
naive_acc = float(((~shape).astype(int) == y_raw).mean())

ranked = [l.rstrip("\n").split(",")[1].lower() for l in open(DATA / "tranco" / "top-1m.csv", encoding="utf-8")]
reputation = [d for d in ranked[:TOP_REPUTATION] if d not in SHARED]
rep_set = set(reputation)

def valid(h):
    return "." in h and 4 <= len(h) <= 253 and re.fullmatch(r"[a-z0-9._-]+", h)

phish = {h for u, y in raw if y == 1 and valid(h := host_of(u)) and registrable(h) not in rep_set}
legit = {h for u, y in raw if y == 0 and valid(h := host_of(u))}
tail = [ranked[i] for i in rng.choice(np.arange(TOP_REPUTATION, len(ranked)), 90_000, replace=False)]
legit |= {h for h in tail if valid(h)}
legit = {h for h in legit if registrable(h) not in rep_set} - phish

items, per = [], {}
for h, y in rng.permutation(np.array([(h, 1) for h in sorted(phish)] + [(h, 0) for h in sorted(legit)], dtype=object)):
    d = registrable(h)
    per[d] = per.get(d, 0) + 1
    if per[d] <= MAX_PER_DOMAIN:
        items.append((h, y, d))
# Particao por dominio registravel: nenhum dominio aparece em dois conjuntos.
part = np.array([fnv("split:" + d) % 10 for _, _, d in items])
y = np.array([i[1] for i in items], dtype=int)
hosts = [i[0] for i in items]
# Sites legitimos das bases quase nunca trazem subdominio; sem isto o modelo aprenderia "subdominio = golpe".
aug = rng.random(len(items)) < 0.35
hosts = [f"{SUBS[rng.integers(len(SUBS))]}.{h}" if a and t == 0 else h for h, a, t in zip(hosts, aug, y)]

X = host_matrix(hosts)
tr, va, te = part < 7, part == 7, part > 7
def fit(alpha):
    m = SGDClassifier(loss="log_loss", alpha=alpha, max_iter=12, tol=None, class_weight="balanced", random_state=7, average=True)
    m.fit(X[tr], y[tr])
    return average_precision_score(y[va], m.decision_function(X[va])), alpha, m

# Hiperparametro escolhido na validacao; o teste so e usado uma vez, no relatorio.
sweep = Parallel(n_jobs=4, prefer="threads")(delayed(fit)(a) for a in (1e-6, 4e-6, 1e-5, 3e-5))
print("pr_auc na validacao:", {a: round(v, 4) for v, a, _ in sweep})
clf = max(sweep, key=lambda t: t[0])[2]
q, scale = quantize(clf.coef_[0]); bias = float(clf.intercept_[0])
s_float = clf.decision_function(X[te]); sv, st = scores(X[va], q, scale, bias), scores(X[te], q, scale, bias)
warn, block = (float(np.quantile(sv[y[va] == 0], 1 - f)) for f in (0.01, 0.001))

def at(s, yy, t):
    return {"limiar": round(t, 4), "recall": round(float((s[yy == 1] >= t).mean()), 4), "falso_positivo": round(float((s[yy == 0] >= t).mean()), 4)}

no_shared = np.array([d not in SHARED for _, _, d in items])[te]
report = {
    "atalho_da_base": {"regra": "https + www + sem caminho = legitimo", "acuracia_sem_nenhuma_ia": round(naive_acc, 4)},
    "exemplos": {k: {"golpe": int(y[m].sum()), "legitimo": int((1 - y[m]).sum())} for k, m in (("treino", tr), ("validacao", va), ("teste", te))},
    "teste": {"roc_auc_float": round(roc_auc_score(y[te], s_float), 4), "roc_auc_int8": round(roc_auc_score(y[te], st), 4),
              "pr_auc_int8": round(average_precision_score(y[te], st), 4), "aviso": at(st, y[te], warn), "bloqueio": at(st, y[te], block)},
    "teste_sem_hospedagem_gratuita": {"roc_auc_int8": round(roc_auc_score(y[te][no_shared], st[no_shared]), 4), "aviso": at(st[no_shared], y[te][no_shared], warn)},
}
save_model(RES / "url_model.bin", q, scale, bias, warn, block)
(RES / "reputation.bin").write_bytes(b"".join(sorted({hashlib.sha256(d.encode()).digest()[:8] for d in reputation})))
sample = [hosts[i] for i in rng.choice(np.flatnonzero(te), 300, replace=False)]
TEST_RES.mkdir(parents=True, exist_ok=True)
(TEST_RES / "url_golden.tsv").write_text("".join(f"{h}\t{p:.6f}\n" for h, p in zip(sample, scores(host_matrix(sample), q, scale, bias))), encoding="utf-8")
(ROOT / "ml" / "reports").mkdir(exist_ok=True)
(ROOT / "ml" / "reports" / "url.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
print(json.dumps(report, indent=1, ensure_ascii=False))
