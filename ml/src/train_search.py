"""Avalia a busca semantica do assistente com o mesmo embedding da deteccao."""
import json
from common import *
from embed import embed

raw = (RES / "guides.txt").read_text(encoding="utf-8")
G = []
for b in re.split(r"(?m)^# ", raw)[1:]:
    head, body = b.split("\n", 1); i, t, k = head.split(" | "); G.append((i, t, k, body.strip()))
Q = json.loads((TEST_RES / "questions_pt.json").read_text(encoding="utf-8"))
qe = embed([q["q"] for q in Q])
for name, docs in (("titulo", [t for _, t, _, _ in G]), ("titulo+corpo", [f"{t}. {b}" for _, t, _, b in G]), ("titulo+chaves", [f"{t}. {k}" for _, t, k, _ in G])):
    ge = embed(docs)
    # Alguns guias sao "parecidos com tudo"; tirar a media do conjunto corrige isso.
    c = ge.mean(0); S = (qe - c) @ ((ge - c) / np.linalg.norm(ge - c, axis=1, keepdims=True)).T / np.linalg.norm(qe - c, axis=1, keepdims=True)
    ids = [g[0] for g in G]; order = np.argsort(-S, axis=1)
    inn = [i for i, q in enumerate(Q) if q["id"]]; out = [i for i, q in enumerate(Q) if not q["id"]]
    top = lambda n: sum(Q[i]["id"] in [ids[j] for j in order[i, :n]] for i in inn)
    print(f"{name}: 1o {top(1)}/{len(inn)}, 3 primeiros {top(3)}/{len(inn)} | melhor nota dentro: min {S[inn].max(1).min():.3f} mediana {np.median(S[inn].max(1)):.3f} | fora: max {S[out].max():.3f} mediana {np.median(S[out].max(1)):.3f}")

# Classificador de assunto treinado com exemplos de perguntas; "fora" = fora do assunto.
from sklearn.linear_model import LogisticRegression
from sklearn.model_selection import StratifiedKFold, cross_val_predict
L, T = [], []
for line in (ROOT / "ml" / "src" / "intents_pt.txt").read_text(encoding="utf-8").splitlines():
    i, *ex = line.split("|"); L += [i] * len(ex); T += ex
for i, t, k, _ in G: L.append(i); T.append(t)
assert {g[0] for g in G} == set(L) - {"fora"}, {g[0] for g in G} ^ set(L)
L = np.array(L); X = embed(T); mu = X.mean(0)
cvs = {C: cross_val_predict(LogisticRegression(C=C, max_iter=3000, class_weight="balanced"), (X - mu) * 10, L, cv=StratifiedKFold(5, shuffle=True, random_state=7), method="predict_proba", n_jobs=2) for C in (0.1, 0.3, 1, 3)}
labels = np.unique(L); acc = {C: float((labels[p.argmax(1)] == L).mean()) for C, p in cvs.items()}
C = max(acc, key=acc.get); clf = LogisticRegression(C=C, max_iter=3000, class_weight="balanced").fit((X - mu) * 10, L)
P = clf.predict_proba((qe - mu) * 10); pred = labels[P.argmax(1)]
print("assuntos, acerto na validacao cruzada:", {c: round(a, 3) for c, a in acc.items()})
o3 = np.argsort(-P, axis=1)[:, :3]
print(f"TESTE: 1o {sum(pred[i] == Q[i]['id'] for i in inn)}/{len(inn)}, 3 primeiros {sum(Q[i]['id'] in labels[o3[i]] for i in inn)}/{len(inn)}, fora do assunto recusado {sum(pred[i] == 'fora' for i in out)}/{len(out)}, dentro recusado por engano {sum(pred[i] == 'fora' for i in inn)}")
W = (clf.coef_ * 10).astype(np.float32); B = (clf.intercept_ - W @ mu).astype(np.float32)
with open(RES / "intent_head.bin", "wb") as f:                  # n, dim, nomes, vieses, pesos
    import struct
    f.write(b"SNIH" + struct.pack(">ii", len(labels), W.shape[1]))
    for n in labels: f.write(struct.pack(">H", len(n)) + n.encode())
    f.write(B.astype(">f4").tobytes() + W.astype(">f4").tobytes())
names = ("questions_dev.json", "questions_pt.json")
embed([q["q"] for n in names for q in json.loads((TEST_RES / n).read_text(encoding="utf-8"))]).astype(">f4").tofile(TEST_RES / "questions_embeddings.bin")
