"""Treina a IA que analisa apps. Dados: LAMDA (IQSeC Lab, ICLR 2026, licenca MIT), 1 milhao de apps de 2013 a 2025, so tabelas.

A medida e feita no futuro: treina ate um ano e testa nos seguintes, como acontece no celular.
As listas de API ficam de fora: a extracao da base difere da que da para fazer no aparelho (ver docs/MODELOS.md).
"""
import csv, glob, json, os, struct
import numpy as np
from pathlib import Path
from scipy.sparse import csr_matrix, vstack
from sklearn.linear_model import SGDClassifier
import apkfeat

ROOT = Path(__file__).resolve().parents[2]; SRC = Path(os.environ.get("SENTINELA_MALWARE", ROOT / "ml/data/malware")); LAM = SRC / "lamda"
RES = ROOT / "core/src/main/resources/sentinela"; TEST = ROOT / "core/src/test/resources"; rng = np.random.default_rng(7)
YEARS = [2013, 2014, *range(2016, 2026)]
names = np.array([r[0] for r in list(csv.reader(open(LAM / "feature_mapping.csv", encoding="utf-8")))[1:]])
kind = np.array([n.split("_")[0] for n in names]); cols = np.where(~np.isin(kind, ["UsedPermissionsList", "RestrictedApiList", "SuspiciousApiList"]))[0]; names = names[cols]

def load(y, p):
    # Sem allow_pickle: o arquivo vem da internet e pickle executaria codigo. Familia e hash ficam de fora por isso.
    z = np.load(LAM / f"{y}_X_{p}.npz"); X = csr_matrix((np.ones(len(z["data"]), np.float32), z["indices"], z["indptr"]), shape=z["shape"])
    return X[:, cols], np.load(LAM / f"{y}_meta_{p}.npz")["y"].astype(int)
D = {(y, p): load(y, p) for y in YEARS for p in ("train", "test")}
def cat(years, parts=("train",)):
    a = [D[y, p] for y in years for p in parts]; return vstack([x for x, _ in a]).tocsr(), np.concatenate([y for _, y in a])
def fit(X, y): return SGDClassifier(loss="log_loss", alpha=3e-6, max_iter=12, tol=None, average=True, class_weight="balanced", random_state=7).fit(X, y)
fd = csr_matrix(np.array([[n in t for n in names] for t in (apkfeat.tokens(f) for f in sorted(glob.glob(str(SRC / "fdroid/*.apk"))))], dtype=np.float32))
seen_rows = lambda X: {X.indices[a:b].tobytes() for a, b in zip(X.indptr, X.indptr[1:])}

report = {"apps": int(sum(len(y) for _, y in D.values())), "maliciosos": int(sum(y.sum() for _, y in D.values())), "sinais": len(cols), "no_futuro": []}
for last in (2020, 2021, 2022):
    X, y = cat([a for a in YEARS if a <= last]); f = fit(X, y).decision_function; V, v = D[last, "test"]; cut = np.quantile(f(V)[v == 0], 0.99); known = seen_rows(X)
    for yr in [a for a in YEARS if last < a <= 2024]:
        T, t = cat([yr], ("train", "test")); s = f(T); new = np.array([r not in known for r in (T.indices[a:b].tobytes() for a, b in zip(T.indptr, T.indptr[1:]))])
        ben = np.where(t == 0)[0]; mal = np.where(t == 1)[0]; host = T[rng.choice(ben, len(mal))]; packed = ((T[mal] + host) > 0).astype(np.float32)
        r = {"treino_ate": last, "teste": yr, "virus": int(t.sum()), "pega": round(float((s[mal] > cut).mean()), 3), "pega_ineditos": round(float((s[(t == 1) & new] > cut).mean()), 3),
             "pega_escondido_em_app_legitimo": round(float((f(packed) > cut).mean()), 3), "alarme_falso": round(float((s[ben] > cut).mean()), 4), "fdroid_acusados": f"{int((f(fd) > cut).sum())} de {fd.shape[0]}"}
        report["no_futuro"].append(r); print(r, flush=True)

X, y = cat(YEARS); model = fit(X, y); w = model.coef_[0].astype(np.float32); b = float(model.intercept_[0]); keep = np.abs(w) > 1e-3
H, h = cat([2022, 2023, 2024, 2025], ("test",)); s = H @ np.where(keep, w, 0) + b; cuts = [float(np.quantile(s[h == 0], 1 - q)) for q in (0.005, 0.001)]
report["final"] = {"corte": [round(c, 3) for c in cuts], "alarme_falso": ["0,5%", "0,1%"], "pega_2022_a_2025_reservados": [round(float((s[h == 1] > c).mean()), 3) for c in cuts], "fdroid_acusados": [int(((fd @ np.where(keep, w, 0) + b) > c).sum()) for c in cuts], "sinais_usados": int(keep.sum())}
print(json.dumps(report["final"], ensure_ascii=False)); (ROOT / "ml/reports/apps.json").write_text(json.dumps(report, indent=1, ensure_ascii=False), encoding="utf-8")
print("mais suspeitos:", [names[i] for i in np.argsort(-w)[:12]])
with open(RES / "app_model.bin", "wb") as o:                         # big-endian, lido por AppModel
    o.write(struct.pack(">fffi", b, *cuts, int(keep.sum())))
    for i in np.where(keep)[0]: t = names[i].encode(); o.write(struct.pack(">H", len(t)) + t + struct.pack(">f", w[i]))
pick = np.r_[rng.choice(np.where(h == 1)[0], 20, replace=False), rng.choice(np.where(h == 0)[0], 20, replace=False)]
(TEST / "app_parity.txt").write_text("\n".join("\t".join([f"{s[i]:.4f}", *names[H[i].indices]]) for i in pick) + "\n", encoding="utf-8")
sha = sorted({r["SHA256"].strip().lower() for r in csv.DictReader(open(SRC / "tables/samples.csv", encoding="utf-8")) if len(r["SHA256"].strip()) == 64})
(RES / "app_hashes.bin").write_bytes(b"".join(bytes.fromhex(x)[:8] for x in sha)); print("modelo KB:", os.path.getsize(RES / "app_model.bin") // 1024)
