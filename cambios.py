#!/usr/bin/env python3
"""Escribe CHANGELOG.md y NOVEDADES.txt a partir de web/cambios.json, que es lo único que se edita a mano."""
import json, os, re, sys
os.chdir(os.path.dirname(os.path.abspath(__file__))); l = json.load(open('web/cambios.json', encoding='utf-8'))
v = re.search(r'VERSION = "([\d.]+)"', open('src/cuartasilla/App.java', encoding='utf-8').read())[1]
if l[0]['v'] != v or not l[0].get('resumen'): sys.exit(f'Falta la versión {v}, con su resumen, al principio de web/cambios.json')
t = '# Historial de cambios\n\n' + '\n'.join(f"## {x['v']} · {'/'.join(reversed(x['fecha'].split('-')))}\n\n" + ''.join(f'- {c}\n' for c in x['cambios']) for x in l); n = l[0]['resumen'] + '\n'
if '--comprueba' in sys.argv:
    if open('CHANGELOG.md', encoding='utf-8').read() != t or open('NOVEDADES.txt', encoding='utf-8').read() != n: sys.exit('El historial no está al día: ejecuta ./cambios.py')
else: open('CHANGELOG.md', 'w', encoding='utf-8').write(t); open('NOVEDADES.txt', 'w', encoding='utf-8').write(n)
