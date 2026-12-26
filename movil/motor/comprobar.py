#!/usr/bin/env python3
"""Busca clases y métodos de Java que usa el motor y no existen en una versión de Android.
Uso: comprobar.py <android.jar> <jar o carpeta>... [--detalle]"""
import collections, os, struct, sys, zipfile

def lee(b):
    """Devuelve (nombre, superclase, interfaces, miembros propios, referencias)."""
    n = struct.unpack('>H', b[8:10])[0]; p = 10; cp = [None] * n; i = 1
    while i < n:
        t = b[p]
        if t == 1: l = struct.unpack('>H', b[p+1:p+3])[0]; cp[i] = (1, b[p+3:p+3+l].decode('utf-8', 'replace')); p += 3 + l
        elif t in (3, 4): p += 5
        elif t in (5, 6): p += 9; i += 1
        elif t in (7, 8, 16, 19, 20): cp[i] = (t, struct.unpack('>H', b[p+1:p+3])[0]); p += 3
        elif t in (9, 10, 11, 12, 17, 18): cp[i] = (t, *struct.unpack('>HH', b[p+1:p+5])); p += 5
        elif t == 15: cp[i] = (15, b[p+1], struct.unpack('>H', b[p+2:p+4])[0]); p += 4
        else: raise ValueError(t)
        i += 1
    u = lambda k: cp[k][1]; c = lambda k: u(cp[k][1]) if k else None
    _, me, sup, ni = struct.unpack('>HHHH', b[p:p+8]); p += 8; its = [c(k) for k in struct.unpack('>%dH' % ni, b[p:p+2*ni])]; p += 2 * ni; mi = set()
    for _ in range(2):
        q = struct.unpack('>H', b[p:p+2])[0]; p += 2
        for _ in range(q):
            _, a, d, at = struct.unpack('>HHHH', b[p:p+8]); p += 8; mi.add((u(a), u(d)))
            for _ in range(at): p += 6 + struct.unpack('>I', b[p+2:p+6])[0]
    ref = set()
    for e in cp:
        if e and e[0] in (9, 10, 11): nt = cp[e[2]]; ref.add((c(e[1]), u(nt[1]), u(nt[2])))
        elif e and e[0] == 7 and not u(e[1]).startswith('['): ref.add((u(e[1]), None, None))
    return c(me), c(sup), its, mi, ref

def clases(p):
    if os.path.isdir(p):
        for d, _, fs in os.walk(p):
            for f in fs:
                if f.endswith('.class'): yield open(os.path.join(d, f), 'rb').read()
    else:
        z = zipfile.ZipFile(p)
        for n in z.namelist():
            if n.endswith('.class') and 'module-info' not in n and not n.startswith('META-INF/'): yield z.read(n)

def main():
    det = '--detalle' in sys.argv; a = [x for x in sys.argv[1:] if not x.startswith('--')]; droid = {}; mias = {}
    for b in clases(a[0]): c = lee(b); droid[c[0]] = c
    for p in a[1:]:
        for b in clases(p): c = lee(b); mias.setdefault(c[0], c)
    def esta(cl, n, d, v=None):
        v = v or set()
        if cl is None or cl in v: return False
        v.add(cl); c = droid.get(cl) or mias.get(cl)
        if not c: return False
        # Los polimórficos de MethodHandle no llevan firma fija
        return (n, d) in c[3] or cl.startswith('java/lang/invoke/') and any(x == n for x, _ in c[3]) or any(esta(s, n, d, v) for s in [c[1], *c[2]])
    faltan = collections.defaultdict(set)
    for c in mias.values():
        for cl, n, d in c[4]:
            if cl.startswith('['): continue
            if cl not in droid and cl not in mias:
                if cl.startswith(('java/', 'javax/', 'sun/', 'jdk/', 'com/sun/')): faltan[(cl, '')].add(c[0])
            elif n and cl in droid and not esta(cl, n, d): faltan[(cl, n + d)].add(c[0])
    for (cl, m), q in sorted(faltan.items(), key=lambda x: (x[0])):
        print(f"{cl.replace('/', '.')}{'.' + m if m else ''}  <- {len(q)}: {', '.join(sorted(q)[:200 if det else 4])}")
    print(len(faltan), 'cosas que no existen')
if __name__ == '__main__': main()
