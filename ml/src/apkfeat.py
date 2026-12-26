"""Extrai de um APK os mesmos sinais usados no treino. Espelhado em core/apps/ApkScan.kt. So le o arquivo, nunca executa."""
import re, struct, zipfile

def dex_strings(b):
    """Tabela de textos do DEX: nomes de classes e funcoes chamadas, comandos e constantes."""
    if b[:4] != b"dex\n": return set()
    n, off = struct.unpack_from("<II", b, 56); out = set()
    for o in struct.unpack_from(f"<{n}I", b, off):
        while b[o] & 0x80: o += 1
        o += 1
        if 0 < (e := b.find(b"\0", o, o + 160)): out.add(b[o:e])
    return out

def _axml(b):
    """Le o manifesto binario: (tag, {atributo: valor}) de cada elemento."""
    pool, pos, out = [], 8, []
    while pos + 8 <= len(b):
        t, h, size = struct.unpack_from("<HHI", b, pos)
        if size < 8: break
        if t == 1:
            cnt, _, flags, start, _ = struct.unpack_from("<5I", b, pos + 8)
            for o in struct.unpack_from(f"<{cnt}I", b, pos + h):
                p = pos + start + o
                if flags & 256:
                    p += 2 if b[p] & 0x80 else 1
                    l = b[p]; p += 1
                    if l & 0x80: l = (l & 0x7F) << 8 | b[p]; p += 1
                    pool.append(b[p:p + l].decode("utf-8", "replace"))
                else:
                    l = struct.unpack_from("<H", b, p)[0]; p += 2
                    if l & 0x8000: l = (l & 0x7FFF) << 16 | struct.unpack_from("<H", b, p)[0]; p += 2
                    pool.append(b[p:p + 2 * l].decode("utf-16-le", "replace"))
        elif t == 0x102:
            name = struct.unpack_from("<I", b, pos + h + 4)[0]; ast, asz, ac = struct.unpack_from("<3H", b, pos + h + 8); at = {}
            for i in range(ac):
                _, an, raw, _, _, ty, data = struct.unpack_from("<IIIHBBI", b, pos + h + ast + i * asz)
                at[pool[an]] = pool[data] if ty == 3 else data
            out.append((pool[name], at))
        pos += size
    return out

def dex_calls(b):
    """Funcoes que o codigo chama, no formato Classe;.metodo, lidas da tabela de referencias do DEX."""
    if b[:4] != b"dex\n": return set()
    ns, so, nt, to = struct.unpack_from("<4I", b, 56); nm, mo = struct.unpack_from("<II", b, 88)
    soff = struct.unpack_from(f"<{ns}I", b, so); types = struct.unpack_from(f"<{nt}I", b, to)
    def text(i):
        o = soff[i]
        while b[o] & 0x80: o += 1
        return b[o + 1:b.index(b"\0", o + 1)]
    cls = {t: n for t, i in enumerate(types) if (n := text(i)).startswith((b"Landroid/", b"Landroidx/", b"Ljava/"))}
    return {cls[c] + b"." + text(m) for c, _, m in struct.iter_unpack("<HHI", b[mo:mo + 8 * nm]) if c in cls}

URL = re.compile(rb"https?://([A-Za-z0-9.-]+)")
KINDS = {"activity": "ActivityList_", "service": "ServiceList_", "receiver": "BroadcastReceiverList_", "action": "IntentFilterList_", "category": "IntentFilterList_", "uses-feature": "HardwareComponentsList_"}

def tokens(path):
    """Sinais com os mesmos nomes da base LAMDA."""
    out = set()
    with zipfile.ZipFile(path) as z:
        for t, a in _axml(z.read("AndroidManifest.xml")):
            n = str(a.get("name", ""))
            if t.startswith("uses-permission"): out.add("RequestedPermissionList_" + n)
            elif t in KINDS: out.add(KINDS[t] + n)
        for f in z.namelist():
            if f.startswith("classes") and f.endswith(".dex"):
                b = z.read(f)
                for c in dex_calls(b):
                    k, m = c.decode("latin1").split(";.", 1); out.add(f"RestrictedApiList_{k[1:].replace('/', '.')}.{m}"); out.add(f"SuspiciousApiList_{k}.{m}"); out.add(f"SuspiciousApiList_{k};->{m}")
                for x in dex_strings(b): out.update("URLDomainList_" + d.decode("latin1").lower() for d in URL.findall(x))
    return out
