"""Embeddings do multilingual-e5-small (int8). Entrada: 'query: ' + texto; media dos tokens; norma 1."""
import hashlib, os
from common import *
import onnxruntime as ort
from tokenizers import Tokenizer

MODELS = Path(os.environ.get("SENTINELA_MODELS", ROOT / "ml" / "models"))
MAX_TOKENS = 128


def cut(ids):
    return ids if len(ids) <= MAX_TOKENS else ids[:MAX_TOKENS - 1] + [2]      # 2 = </s>


def session(path):
    o = ort.SessionOptions(); o.intra_op_num_threads = 4; o.enable_cpu_mem_arena = False
    return ort.InferenceSession(str(path), o, providers=["CPUExecutionProvider"])


def run(sess, ids):
    x = np.array([ids], dtype=np.int64)
    feed = {"input_ids": x, "attention_mask": np.ones_like(x), "token_type_ids": np.zeros_like(x)}
    h = sess.run(None, {i.name: feed[i.name] for i in sess.get_inputs()})[0][0]
    v = h.mean(0)
    return v / np.linalg.norm(v)


def embed(texts, model="e5-small-int8.onnx"):
    """Um texto por vez, como no celular: a quantizacao dinamica muda o resultado conforme o lote."""
    key = hashlib.sha256((model + "\0".join(texts)).encode()).hexdigest()[:16]
    cache = DATA / "cache" / f"{key}.npy"
    if cache.exists():
        return np.load(cache)
    tok = Tokenizer.from_file(str(MODELS / "e5-tokenizer.json")).compile()
    s = session(MODELS / model)
    out = np.stack([run(s, cut(tok.encode("query: " + t).ids)) for t in texts]).astype(np.float32)
    cache.parent.mkdir(exist_ok=True); np.save(cache, out)
    return out
