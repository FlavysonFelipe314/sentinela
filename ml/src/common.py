"""Contrato de features compartilhado com o Kotlin (core/.../HashedFeatures.kt).

Qualquer mudanca aqui precisa ser espelhada la. O teste ModelParityTest garante isso.
"""
import re, site, struct, sys, unicodedata
from pathlib import Path

if sys.flags.isolated:
    sys.path.append(site.getusersitepackages())
import numpy as np
from scipy.sparse import csr_matrix

ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / "ml" / "data"
RES = ROOT / "core" / "src" / "main" / "resources" / "sentinela"
TEST_RES = ROOT / "core" / "src" / "test" / "resources"
FNV_OFFSET, FNV_PRIME = 2166136261, 16777619
URL_BUCKETS, TEXT_BUCKETS = 1 << 17, 1 << 15


def words_file(name):
    lines = (RES / name).read_text(encoding="utf-8").splitlines()
    return {w for l in lines if not l.startswith("#") for w in l.split()}


SUFFIXES, SHARED = words_file("public_suffixes.txt"), words_file("shared_hosts.txt")


def host_of(url):
    h = re.sub(r"^[a-z][a-z0-9+.-]*://", "", url.strip().lower())
    h = re.split(r"[/?#\\]", h, maxsplit=1)[0].rsplit("@", 1)[-1]
    h = re.sub(r":\d*$", "", h).strip(".")
    return h[4:] if h.startswith("www.") else h


def registrable(host):
    p = host.split(".")
    if re.fullmatch(r"[\d.]+", host) or len(p) <= 2:
        return host
    return ".".join(p[-3:] if ".".join(p[-2:]) in SUFFIXES else p[-2:])


def _to_csr(rows, cols, n_rows, buckets):
    """Presenca binaria com norma L2 = 1 por linha."""
    key = np.unique(rows.astype(np.int64) * buckets + cols.astype(np.int64))
    r, c = key // buckets, key % buckets
    count = np.bincount(r, minlength=n_rows)
    return csr_matrix(((1 / np.sqrt(count[r])).astype(np.float32), (r, c)), shape=(n_rows, buckets))


def host_matrix(hosts):
    """n-gramas de 3 a 5 bytes de '^host$', FNV-1a 32 bits, vetorizado."""
    blobs = [("^" + h + "$").encode("utf-8") for h in hosts]
    data = np.frombuffer(b"".join(blobs), dtype=np.uint8).astype(np.uint32)
    lens = np.array([len(b) for b in blobs])
    row = np.repeat(np.arange(len(blobs)), lens)
    rows, cols = [], []
    for n in (3, 4, 5):
        m = len(data) - n + 1
        ok = row[:m] == row[n - 1:]
        h = np.full(m, FNV_OFFSET, dtype=np.uint32)
        for k in range(n):
            h = (h ^ data[k:k + m]) * np.uint32(FNV_PRIME)
        rows.append(row[:m][ok]); cols.append(h[ok] % URL_BUCKETS)
    return _to_csr(np.concatenate(rows), np.concatenate(cols), len(hosts), URL_BUCKETS)


def fnv(s):
    h = FNV_OFFSET
    for b in s.encode("utf-8"):
        h = ((h ^ b) * FNV_PRIME) & 0xFFFFFFFF
    return h


def tokens(text):
    t = unicodedata.normalize("NFD", text.lower())
    t = re.sub(r"[\u0300-\u036f]", "", t)
    t = re.sub(r"(https?://|www\.)[^ \n\t]+|[a-z0-9-]+(\.[a-z0-9-]+)*\.(com|net|org|br|me|ly|app|top|xyz|site|online|shop|info|link|club|vip|live)(/[^ \n\t]*)?", " xxurl ", t)
    t = re.sub(r"(r\$|\$|£|€) ?[0-9][0-9.,]*", " xxmoney ", t)
    t = re.sub(r"[0-9][0-9 ()-]{7,}[0-9]", " xxphone ", t)
    t = re.sub(r"[0-9]+", " xxnum ", t)
    return re.findall(r"[a-z]+", t)


def text_matrix(texts):
    rows, cols = [], []
    for i, t in enumerate(texts):
        tk = tokens(t)
        for g in tk + [a + " " + b for a, b in zip(tk, tk[1:])]:
            rows.append(i); cols.append(fnv(g) % TEXT_BUCKETS)
    return _to_csr(np.array(rows, dtype=np.int64), np.array(cols, dtype=np.int64), len(texts), TEXT_BUCKETS)


def quantize(weights):
    scale = float(np.abs(weights).max()) / 127
    return np.round(weights / scale).astype(np.int8), scale


def save_model(path, q, scale, bias, warn, block):
    """Formato: 'SNTL', versao, buckets (int32 BE), escala, vies, 2 limiares (float32 BE), pesos int8."""
    path.write_bytes(b"SNTL" + struct.pack(">iiffff", 1, len(q), scale, bias, warn, block) + q.tobytes())


def scores(X, q, scale, bias):
    z = X @ (q.astype(np.float32) * np.float32(scale)) + bias
    return 1 / (1 + np.exp(-z))
