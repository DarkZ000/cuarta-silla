#!/usr/bin/env python3
"""Un jugador simulado contra bots en una mesa de práctica con código «abcd». Uso: jugar.py <puerto> <segundos> <mazo.dck> [mesa]
Con «mesa», entra como quien crea una mesa para amigos, añade un rival automático y empieza la partida.
Termina con error si la partida no empieza, el motor falla o no se pasa del turno 3."""
import json, random, sys, time, urllib.request, urllib.error
B='http://127.0.0.1:'+sys.argv[1]; T=float(sys.argv[2]); random.seed(4); MESA=sys.argv[4:]==['mesa']
def call(p,b=None,f=''):
    r=urllib.request.Request(B+p,data=None if b is None else json.dumps(b).encode(),headers={'X-Ficha':f,'Content-Type':'application/json'})
    try: return json.load(urllib.request.urlopen(r,timeout=60))
    except urllib.error.HTTPError as e: return {'error':json.loads(e.read() or b'{}').get('error',str(e))}
    except Exception as e: return {'error': 'SIN RESPUESTA ' + str(e)}
t0=time.time()
while True:
    if time.time() - t0 > T: sys.exit('El motor no ha llegado a responder')
    try: f=call('/api/entrar',{'nombre':'Yo','codigo':'abcd','clave':'jefe' if MESA else ''})['ficha']; print('responde a los', round(time.time()-t0,1)); break
    except KeyError: time.sleep(1)
while 'error' in (r:=call('/api/accion',{'tipo':'mazo','lista':open(sys.argv[3], encoding='utf-8').read()},f)):
    if time.time() - t0 > T: sys.exit('No acepta el mazo: ' + str(r))
    time.sleep(.5)
if MESA:
    call('/api/accion',{'tipo':'listo','on':True},f)
    for t in ('ia','empezar'):
        while 'error' in (r:=call('/api/accion',{'tipo':t},f)):
            if time.time() - t0 > T: sys.exit('No admite «' + t + '»: ' + str(r))
            time.sleep(1)
print('mazo a los',round(time.time()-t0,1)); v=0; ini=None; err=set(); p=None; ult=0; mudo=0; lento=0; vuelta=0
while time.time()-t0<T:
    t1=time.time(); s=call('/api/estado?v=0',f=f); lento=max(lento,time.time()-t1); vuelta+=1; p=s.get('partida') or p
    mudo = mudo + 1 if str(s.get('error')).startswith('SIN') else 0
    if mudo > 10: print('EL MOTOR HA DEJADO DE RESPONDER'); break
    if p and p['turno'] != ult: ult=p['turno']; print('  turno', ult, 'a los', round(time.time()-t0), flush=True)
    if s.get('averia'): print('AVERIA',s['averia']); break
    if s.get('error'): err.add(s['error'])
    if not p: time.sleep(.3); continue
    if not ini: ini=time.time()-t0; print('partida a los',round(ini,1))
    if p['fin']: break
    q=p.get('preg'); sl=p['s']; b=p['b']
    if q:
        k=q['tipo']; call('/api/accion',{'tipo':'respuesta','id':q['id'],'valor':list(range(max(q['min'],min(1,q['max'])))) if k in('lista','orden') else q['sel'] if k=='botones' else '1' if k=='texto' else [o['ini'] for o in q['opciones']]},f)
    else:
        c=[x for x in sl['ok']+sl['obj'] if x not in sl['sel'] and x.lstrip('-').isdigit()]; pj=[x for x in sl['obj'] if x.startswith('p')]
        if c and not b[0][1]: call('/api/accion',{'tipo':'carta','id':int(c[0])},f)
        elif pj and not b[0][1]: call('/api/accion',{'tipo':'jugador','id':int(pj[0][1:])},f)
        elif sl['act'] and random.random()<.5 and p['msg'].startswith('Prioridad'): call('/api/accion',{'tipo':'carta','id':int(random.choice(sl['act']))},f)
        elif b[0][1]: call('/api/accion',{'tipo':'ok','e':p['e']},f)
        elif b[1][1]: call('/api/accion',{'tipo':'no','e':p['e']},f)
    time.sleep(.04)
print('turno',p and p['turno'],'fin',p and p['fin'],[(j['n'],j['vida'],len(j['mesa'])) for j in p['jug']] if p else '',err)
print('respuesta más lenta', round(lento,2), 's; consultas', vuelta)
if mudo > 10 or not p or p['turno'] < 4: sys.exit('La partida no ha avanzado')
