#!/usr/bin/env python3
"""Saca del jar de Forge lo que hace falta en Android y sustituye Predicate.not, que no existe antes de Android 13.
Uso: filtrar.py <jar de Forge> <salida.jar>"""
import struct, sys, zipfile
FUERA = ('META-INF/', 'module-info', 'com/miglayout', 'net/miginfocom', 'javazoom', 'org/lwjgl', 'com/formdev', 'io/netty', 'org/eclipse', 'jakarta/', 'org/osgi', 'net/jpountz', 'org/hamcrest', 'org/junit', 'com/sun/', 'forge/view/', 'forge/screens/', 'forge/toolbox/', 'forge/menus/',
        'junit/', 'com/jhlabs', 'com/twelvemonkeys', 'freemarker', 'org/tritonus', 'com/sipgate', 'org/xmlpull', 'com/jogamp', 'jogamp', 'org/oxbow', 'org/jdesktop', 'org/mozilla', 'net/java', 'com/esotericsoftware', 'org/testng', 'org/mockito')

def cambia(b):
    if b'java/util/function/Predicate' not in b: return b
    n = struct.unpack('>H', b[8:10])[0]; p = 10; i = 1; cp = [None] * n
    while i < n:
        t = b[p]; cp[i] = (t, p)
        p += 3 + struct.unpack('>H', b[p+1:p+3])[0] if t == 1 else {3: 5, 4: 5, 5: 9, 6: 9, 7: 3, 8: 3, 15: 4, 16: 3, 19: 3, 20: 3}.get(t, 5); i += 2 if t in (5, 6) else 1
    h = lambda q: struct.unpack('>H', b[q:q+2])[0]
    def u(k): q = cp[k][1]; return b[q+3:q+3+h(q+1)]
    o = bytearray(b); hay = False
    for e in cp:
        if e and e[0] == 11:
            q = e[1]; nt = cp[h(q+3)][1]
            if u(h(cp[h(q+1)][1]+1)) == b'java/util/function/Predicate' and u(h(nt+1)) == b'not': o[q] = 10; o[q+1:q+3] = struct.pack('>H', n + 1); hay = True
    if not hay: return b
    s = b'cuartasilla/Compat'; o[p:p] = b'\x01' + struct.pack('>H', len(s)) + s + b'\x07' + struct.pack('>H', n); o[8:10] = struct.pack('>H', n + 2); return bytes(o)

z = zipfile.ZipFile(sys.argv[1]); v = set(); c = k = 0
with zipfile.ZipFile(sys.argv[2], 'w', zipfile.ZIP_DEFLATED, compresslevel=1) as s:
    for x in z.namelist():
        if x.endswith('/') or x in v or x.startswith(FUERA) or 'module-info' in x: continue
        v.add(x)
        if x.endswith('.class'): b = z.read(x); d = cambia(b); k += d is not b; c += 1; s.writestr(x, d)
print(c, 'clases;', k, 'adaptadas')
