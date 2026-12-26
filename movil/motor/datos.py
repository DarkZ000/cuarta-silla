#!/usr/bin/env python3
"""Reúne los datos del motor que usa la app en un zip. Uso: datos.py <res de Forge> <salida.zip>"""
import os, sys, zipfile
r, out = sys.argv[1:3]; n = 0
QUE = ['cardsfolder', 'tokenscripts', 'editions', 'setlookup', 'formats', 'lists', 'ai', 'blockdata', 'quest/commanderprecons', 'languages/en-US.properties', 'languages/es-ES.properties', 'languages/cardnames-es-ES.txt', 'defaults']
with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    dentro = None
    if not os.path.exists(f'{r}/cardsfolder/cardsfolder.zip'):  # desde el código fuente: se empaquetan las cartas como en la versión oficial
        dentro = out + '.cartas'; c = zipfile.ZipFile(dentro, 'w', zipfile.ZIP_DEFLATED, compresslevel=9)
        for d, _, fs in os.walk(f'{r}/cardsfolder', followlinks=True):
            for f in sorted(fs):
                if f.endswith('.txt'): c.write(os.path.join(d, f), os.path.relpath(os.path.join(d, f), f'{r}/cardsfolder'))
        c.close(); z.write(dentro, 'res/cardsfolder/cardsfolder.zip', zipfile.ZIP_STORED); os.remove(dentro)
    for q in QUE:
        p = f'{r}/{q}'
        if os.path.isfile(p): z.write(p, 'res/' + q); n += 1; continue
        for d, _, fs in os.walk(p, followlinks=True):
            if q == 'cardsfolder' and dentro: break
            for f in sorted(fs):
                a = os.path.join(d, f); z.write(a, 'res/' + os.path.relpath(a, r), zipfile.ZIP_STORED if f.endswith('.zip') else None); n += 1
print(n, 'ficheros,', os.path.getsize(out) >> 20, 'MB')
