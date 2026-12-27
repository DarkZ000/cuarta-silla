'use strict';
/* Hace en el teléfono lo que en el ordenador hace el launcher: guarda los mazos, busca cartas y se sienta a la mesa de otro. */
window.Movil = (() => {
  const VERSION = '%VERSION%', N = Nucleo, lee = (k, d) => { try { return JSON.parse(localStorage.getItem(k)) ?? d; } catch { return d; } };
  const pon = (k, v) => { try { localStorage.setItem(k, JSON.stringify(v)); } catch { throw new Error('El móvil no tiene espacio para guardar.'); } };
  const cfg = lee('ajustes', {}); let cargando = Nativo.web ? 'Bajando las cartas. La primera vez tarda un poco…' : 'Leyendo las cartas…', fallo = '', cuantas = 0, propias = null;

  // ---- Red: la hace Android, porque una página no puede llamar a otra dirección ----
  let sig = 0; const esperan = {};
  const pide = (url, ficha = '', cuerpo = '') => new Promise(ok => { const id = ++sig; esperan[id] = ok; Nativo.pide(id, url, ficha, cuerpo); });
  const vuelta = (id, c, t) => { const f = esperan[id]; delete esperan[id]; f?.({c, t}); };
  async function baja(url, quien) { const r = await pide(url); if (!r.c) throw new Error('No hay conexión. Comprueba tu conexión a internet.'); if (r.c !== 200) throw new Error(`${quien} ha respondido ${r.c}.`); try { return JSON.parse(r.t); } catch { throw new Error(`No entiendo la respuesta de ${quien}.`); } }
  async function mesa(base, op, ficha, cuerpo) {
    const r = await pide(`${base}/api/${op}`, ficha, JSON.stringify(cuerpo)); if (!r.c) throw new Error('La mesa no responde. Comprueba que siga abierta y que tengas conexión.');
    let j; try { j = JSON.parse(r.t); } catch { throw new Error('En esa dirección no hay una mesa de Cuarta Silla.'); } if (r.c !== 200) throw Object.assign(new Error(j.error || `La mesa ha respondido ${r.c}`), {c: r.c}); return j;
  }

  // ---- Mazos ----
  const todos = () => lee('mazos', {}), legal = d => N.analyze(d).legal;
  const limpia = b => { const n = o => { const r = {}; for (const [k, v] of Object.entries(o || {})) if (v > 0) r[k] = Math.min(v | 0, 999); return r; }; return {name: N.cleanName(b.name), source: b.source || '', commander: [...new Set(b.commander || [])], main: n(b.main), side: n(b.side), unknown: [], guessed: false}; };
  function lista() {
    const m = todos(); return Object.keys(m).sort((a, b) => a.localeCompare(b, 'es')).map(f => { const d = m[f], a = N.analyze(d), c = d.commander[0] && N.find(d.commander[0]); return {file: f, name: d.name, commander: d.commander, ci: a.ci, total: a.total, legal: a.legal, bracket: a.bracket, set: c?.set || '', num: c?.num || ''}; });
  }
  const mazo = f => { const d = todos()[f]; if (!d) throw new Error('No encuentro ese mazo.'); return {...limpia(d), file: f}; };
  function guarda(b) {
    const d = limpia(b), m = todos(), viejo = b.file || '', igual = n => Object.keys(m).find(f => f !== viejo && m[f].name.toLowerCase() === n.toLowerCase());
    if (igual(d.name)) { if (viejo) throw new Error(`Ya tienes otro mazo llamado «${d.name}».`); let i = 2; while (igual(`${d.name} ${i}`)) i++; d.name += ' ' + i; }
    const f = d.name + '.dck'; if (viejo) delete m[viejo]; m[f] = d; pon('mazos', m); return {...d, file: f};
  }
  async function importa(t) {
    t = t.trim(); if (!t) throw new Error('Pega una lista o un enlace.'); let d; const a = t.match(/^(?:https?:\/\/)?(?:www\.)?archidekt\.com\/(?:api\/)?decks\/(\d+)\S*$/);
    if (a) { d = N.archidekt(await baja(`https://archidekt.com/api/decks/${a[1]}/`, 'Archidekt')); d.source = 'https://archidekt.com/decks/' + a[1]; }
    else if (/^(https?:\/\/)?\S*moxfield\.com\/\S+$/i.test(t)) throw new Error('Moxfield no permite importar por enlace. En su web, abre el mazo, entra en More, Export, copia la lista y pégala aquí.');
    else if (/^https?:\/\/\S+$/i.test(t)) throw new Error('De esa web no sé leer enlaces. Exporta el mazo como texto y pégalo aquí.');
    else d = N.parse(t);
    if (d.name === 'Mazo sin nombre' && d.commander.length) d.name = N.cleanName(d.commander[0]); if (!d.commander.length && !Object.keys(d.main).length) throw new Error('No he reconocido ninguna carta en ese texto.'); return d;
  }
  async function reglas() {
    const nombres = async q => { const l = []; let u = 'https://api.scryfall.com/cards/search?unique=cards&q=' + encodeURIComponent(q); for (let i = 0; i < 10 && u?.startsWith('https://api.scryfall.com/'); i++) { if (i) await new Promise(r => setTimeout(r, 600)); const j = await baja(u, 'Scryfall'); l.push(...(j.data || []).map(c => c.name)); u = j.has_more ? j.next_page : null; } return l; };
    const ban = await nombres('banned:commander'); await new Promise(r => setTimeout(r, 600)); const gc = await nombres('is:gamechanger'); if (ban.length < 30 || gc.length < 10) throw new Error('La respuesta de Scryfall parece incompleta. No he cambiado nada.');
    const h = new Date(), j = {...propias, fecha: `${h.getFullYear()}-${String(h.getMonth() + 1).padStart(2, '0')}-${String(h.getDate()).padStart(2, '0')}`, origen: 'Scryfall', baneadas: [...new Set(ban.map(n => N.find(n)?.name || n))].sort(), gameChangers: gc}; delete j.desbaneadas; pon('reglas', j); N.ponReglas(j);
  }

  /* La versión web vive en la misma dirección que las cuentas */
  const WEB = !!Nativo.web, NUBE = WEB ? location.origin : 'https://jugar.cuartasilla.workers.dev';
  const estadoDe = () => ({version: VERSION, nube: NUBE, installed: true, cards: cuantas, loading: cargando, error: fallo, phase: '', percent: -1, forgeVersion: '', player: cfg.player || '', lastHost: cfg.lastHost || '', rulesDate: N.reglas?.date, rulesOrigin: N.reglas?.origin, actualiza: {auto: cfg.auto !== false, ...act, mirado: cfg.mirado || 0}});
  // ---- Versiones nuevas: Android comprueba la firma y descarga; instalar siempre lo confirma la persona ----
  const act = {estado: '', nueva: '', notas: '', error: '', lista: ''};
  async function busca() {
    if (act.estado) return; act.error = ''; act.estado = 'Buscando actualizaciones'; const r = await new Promise(ok => { const id = ++sig; esperan[id] = ok; Nativo.actualiza(id); }); act.estado = '';
    if (r.c !== 200) { act.error = r.t || 'No he podido buscar actualizaciones.'; return; } const j = JSON.parse(r.t); cfg.mirado = Date.now(); pon('ajustes', cfg); act.lista = act.nueva = j.version || ''; act.notas = j.notas || '';
  }
  async function instala() { const r = await new Promise(ok => { const id = ++sig; esperan[id] = ok; Nativo.instala(id); }); if (r.c !== 200) throw new Error(r.t || 'No se ha podido instalar.'); }
  const alArrancar = () => { if (!WEB && cfg.auto !== false) busca().catch(() => {}); };
  async function api(op, b) {
    const [k, q] = op.split('?'), p = Object.fromEntries(new URLSearchParams(q || '')); if (k !== 'status' && !cuantas) throw new Error('Aún estoy leyendo las cartas. Prueba en unos segundos.');
    switch (k) {
      case 'status': return estadoDe();
      case 'decks': return lista();
      case 'todos': return Object.keys(todos()).map(mazo);
      case 'sesion': if (b) { if ('sesion' in b) pon('sesion', b.sesion); if (b.sinc) pon('sinc', b.sinc); } return {sesion: lee('sesion', null), sinc: lee('sinc', null)};
      case 'deck': return b ? guarda(b) : mazo(p.file);
      case 'delete': { const m = todos(); delete m[b.file]; pon('mazos', m); return lista(); }
      case 'analyze': return N.analyze({commander: b.commander, main: b.main, side: b.side});
      case 'search': return N.search(p).map(c => ({...N.json(c), gc: N.esGc(c)}));
      case 'card': { const c = N.find(p.name || ''); if (!c) throw new Error('No conozco esa carta.'); return {...N.json(c, true), gc: N.esGc(c), banned: N.reglas.banned.has(c.k)}; }
      case 'import': return importa(b.text);
      case 'settings': Object.assign(cfg, b); pon('ajustes', cfg); if (b.auto) alArrancar(); return estadoDe();
      case 'amigos': return p.mira ? miraTodos() : listaAmigos();
      case 'amigo': ponAmigo(b.enlace, b.nombre, b.codigo); await miraTodos(true); return listaAmigos();
      case 'quitaamigo': ams = ams.filter(a => a.codigo !== b.codigo); pon('amigos', ams.map(sinEstado)); return listaAmigos();
      case 'actualiza': await busca(); return estadoDe();
      default: throw new Error('Eso solo se puede hacer desde el ordenador.');
    }
  }

  // ---- Amigos: se pregunta directamente al ordenador de cada uno si tiene la mesa abierta ----
  /* Un sitio es «ip:puerto» o, por el puente de internet, la dirección completa «https://…/CÓDIGO» */
  const esPuente = s => s.includes('://'), base = s => esPuente(s) ? s : 'http://' + s, enlaceDe = (s, c) => esPuente(s) ? s + '/' : `http://${s}/?c=${c}`;
  function leeEnlace(t) { t = String(t || '').trim(); let m = /^(https:\/\/[A-Za-z0-9.:-]+)\/([A-Za-z0-9]{6,12})\/?(?:[?#].*)?$/.exec(t); if (m) return {s: `${m[1]}/${m[2].toUpperCase()}`, c: m[2].toUpperCase()}; m = t.match(ENLACE); return m && {s: `${m[1]}:${m[2] || 36743}`, c: (m[3] || '').toUpperCase()}; }
  const ENLACE = /^(?:https?:\/\/)?([A-Za-z0-9.-]+)(?::(\d{1,5}))?\/?(?:\?c=([A-Za-z0-9]+))?.*$/, corto = n => String(n ?? '').replace(/[\u0000-\u001f\u007f]/g, ' ').trim().slice(0, 24).trim();
  const privada = ip => { const m = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(ip); if (!m || m.slice(1).some(x => x > 255)) return false; const a = +m[1], b = +m[2]; return a === 10 || a === 172 && b >= 16 && b < 32 || a === 192 && b === 168 || a === 100 && b >= 64 && b < 128 || a === 25 || a === 26; };
  let ams = lee('amigos', []); const sinEstado = a => ({codigo: a.codigo, nombre: a.nombre, sitios: a.sitios});
  const listaAmigos = () => ams.map(a => ({codigo: a.codigo, nombre: a.nombre || 'Amigo', estado: a.estado || '', sillas: a.sillas || [], plazas: a.plazas || 6, enlace: enlaceDe(a.sitios.find(esPuente) || a.sitios[0], a.codigo)}));
  function junta(a, buena, ips = [], puente = '') { const p = esPuente(buena) ? ':36743' : buena.slice(buena.lastIndexOf(':')), q = leeEnlace(puente), n = [...new Set([buena, ...(q && esPuente(q.s) && q.c === a.codigo ? [q.s] : []), ...ips.filter(privada).map(i => i + p), ...a.sitios])].slice(0, 6), x = [...n].sort().join() !== [...a.sitios].sort().join(); a.sitios = n; return x; }
  function ponAmigo(enlace, nombre, antes = '') {
    const m = leeEnlace(enlace); if (!m || !m.c) throw new Error('Ese enlace no parece de una mesa. Pide que te lo pasen entero.'); const c = m.c, sitio = m.s; nombre = corto(nombre);
    let a = ams.find(x => x.codigo === c); const v = antes && ams.find(x => x.codigo === antes); if (v && v !== a) { if (a) ams = ams.filter(x => x !== v); else { a = v; Object.assign(a, {codigo: c, sitios: [], estado: '', sitio: ''}); } }
    if (!a) { if (ams.length >= 40) throw new Error('Ya tienes 40 amigos guardados. Quita alguno antes.'); a = {codigo: c, nombre: '', sitios: []}; ams.push(a); } junta(a, sitio); if (nombre) a.nombre = nombre; pon('amigos', ams.map(sinEstado));
  }
  async function hola(sitio, codigo) { const r = await pide(`${base(sitio)}/api/hola`, '', JSON.stringify({codigo})); let j; try { j = JSON.parse(r.t); } catch { return {}; } return r.c === 403 && j?.cambio === true ? {cambio: true} : r.c === 200 && j?.mesa === true ? j : {}; }
  const primera = l => new Promise((ok, no) => { let n = l.length; l.forEach(p => p.then(ok, () => { if (!--n) no(); })); });
  async function miraUno(a, ya) {
    /* El puente tiene un cupo diario: mientras no haya prisa, se le pregunta como mucho cada medio minuto */
    const salta = !ya && Date.now() - (a.puenteT || 0) < 28000, l = a.sitios.filter(s => !salta || !esPuente(s)); if (l.length === a.sitios.length) a.puenteT = Date.now();
    let cambio = false; const ve = async s => { const m = await hola(s, a.codigo); if (m.cambio) cambio = true; if (!m.mesa) throw 0; return [s, m]; }, nada = Promise.reject(0); nada.catch(() => {});
    const dir = l.filter(s => !esPuente(s)).map(ve), pue = l.filter(esPuente).map(ve), d = dir.length ? primera(dir) : nada, p = pue.length ? primera(pue) : nada; d.catch(() => {}); p.catch(() => {});
    try {
      /* Si también se llega directamente, mejor que por el puente: se le da un momento para contestar */
      const [s, m] = await primera([d, p.then(async v => { const w = await Promise.race([d.catch(() => null), new Promise(r => setTimeout(r, 500))]); return w || v; })]), t = x => Array.isArray(x) ? x.map(String) : [];
      a.sitio = s; a.estado = m.jugando ? 'jugando' : 'abierta'; a.sillas = t(m.sillas).map(corto).slice(0, 10); a.plazas = m.plazas | 0 || 6; let x = junta(a, s, t(m.ips), String(m.puente || '')); if (!a.nombre && (a.nombre = corto(m.anfitrion))) x = true; return x;
    } catch { if (salta && l.length < a.sitios.length) return !a.sitio || esPuente(a.sitio) ? false : miraUno(a, true); a.sitio = ''; a.sillas = []; a.estado = cambio ? 'cambio' : 'nada'; return false; }
  }
  let mirando = null; const miraTodos = ya => mirando || (mirando = (async () => { try { if ((await Promise.all(ams.map(a => miraUno(a, ya)))).some(Boolean)) pon('amigos', ams.map(sinEstado)); return listaAmigos(); } finally { mirando = null; } })());
  async function entraEn(codigo, nombre, f) { const a = ams.find(x => x.codigo === codigo); if (!a) throw new Error('Ese amigo ya no está en tu lista.'); if (!a.sitio) await miraUno(a, true); if (!a.sitio) throw new Error(`La mesa de ${a.nombre || 'tu amigo'} no está abierta ahora.`); await une(enlaceDe(a.sitio, a.codigo), nombre, f, true); }

  // ---- Jugar ----
  async function une(enlace, nombre, f, amigo) {
    const m = leeEnlace(enlace); if (!m) throw new Error('Ese enlace no parece de una mesa. Pide que te lo pasen entero.'); if (!m.c) throw new Error('Al enlace le falta el código de la mesa. Pide que te lo pasen entero.');
    const d = mazo(f); if (!legal(d)) throw new Error(`El mazo «${d.name}» todavía no es legal. Ábrelo en Mazos para ver qué falta.`);
    const base_ = base(m.s), sitio = `${base_}|${m.c}|${nombre}`;
    const sienta = async ficha => { for (let i = 0; ; i++) try { await mesa(base_, 'accion', ficha, {tipo: 'mazo', mazo: d}); break; } catch (e) { if (e.message.includes('ya ha empezado')) break; if (!e.message.includes('leyendo') || i > 120) throw e; await new Promise(r => setTimeout(r, 500)); }
      /* El resto de mis mazos, para cambiar desde la propia mesa. Una mesa anterior no lo admite */ try { await mesa(base_, 'accion', ficha, {tipo: 'mazos', l: Object.values(todos()).filter(legal).slice(0, 60)}); } catch (e) { if (e.c === 401) throw e; } };
    // Si Android cerró la app a media partida, la ficha guardada devuelve el sitio al momento
    let ficha = cfg.sitio === sitio ? cfg.ficha : ''; if (ficha) try { await sienta(ficha); } catch (e) { if (e.c !== 401) throw e; ficha = ''; }
    if (!ficha) { ficha = (await mesa(base_, 'entrar', '', {codigo: m.c, nombre})).ficha; if (!ficha) throw new Error('En esa dirección no hay una mesa de Cuarta Silla.'); await sienta(ficha); await api('settings', {sitio, ficha}); }
    if (!amigo) { await api('settings', {lastHost: enlace.trim()}); try { const h = await hola(m.s, m.c); if (h.mesa) ponAmigo(enlace, ams.some(a => a.codigo === m.c) ? '' : h.anfitrion); } catch { /* si no se puede guardar, se juega igual */ } }
    enMia = false; Nativo.abreMesa(`${base_}/?t=${Date.now()}#f=${ficha}`);
  }
  // ---- Partida contra bots con el motor dentro del móvil ----
  const conMotor = () => { try { return Nativo.llevaMotor(); } catch { return false; } }, espera = ms => new Promise(r => setTimeout(r, ms)), LOCAL = 'http://127.0.0.1:36743'; let enMotor = false, mia = false, enMia = false; // mia: hay mesa mía abierta; enMia: la página de mesa abierta es esa
  const azar = n => [...crypto.getRandomValues(new Uint8Array(n))].map(x => 'ABCDEFGHJKMNPQRSTUVWXYZ23456789'[x % 31]).join('');
  async function solo(nombre, f, rivales, avisa) {
    const d = mazo(f); if (!legal(d)) throw new Error(`El mazo «${d.name}» todavía no es legal. Ábrelo en Mazos para ver qué falta.`); const codigo = azar(6);
    Nativo.arrancaMotor(codigo, azar(24), rivales); enMotor = true; await sentada({codigo, nombre}, d, avisa);
  }
  /** Espera a que el motor conteste, se sienta con el mazo y abre la mesa. */
  async function sentada(cuerpo, d, avisa, amigos) {
    let ficha = ''; const t0 = Date.now();
    while (!ficha) { const e = Nativo.estadoMotor(); if (e.startsWith('ERROR')) throw new Error('El motor no ha arrancado: ' + e.slice(6)); if (Date.now() - t0 > 240000) throw new Error('El motor tarda demasiado en este móvil.'); avisa(e || 'Preparando el motor'); try { ficha = (await mesa(LOCAL, 'entrar', '', cuerpo)).ficha; } catch { await espera(500); } }
    for (let i = 0; ; i++) try { await mesa(LOCAL, 'accion', ficha, {tipo: 'mazo', mazo: d}); break; } catch (e) { if (e.message.includes('ya ha empezado')) break; if (!e.message.includes('leyendo') || i > 480) throw e; avisa('Leyendo las cartas'); await espera(500); }
    if (amigos) await mesa(LOCAL, 'accion', ficha, {tipo: 'mazos', l: Object.values(todos()).filter(legal).slice(0, 60)}).catch(() => {});
    enMia = !!amigos; await api('settings', {sitio: '', ficha: ''}); Nativo.abreMesa(`${LOCAL}/?t=${Date.now()}#f=${ficha}`);
  }
  const motorCaido = () => { if (!enMotor && !mia) return; enMotor = mia = false; Nativo.dejaMesa(); aviso(Nativo.estadoMotor() === 'CERRADA' ? 'Mesa cerrada.' : 'El motor se ha cerrado. Seguramente al móvil le ha faltado memoria.'); setTimeout(() => { if (location.hash.startsWith('#jugar')) jugar(); }, 300); };
  async function prueba(q) {
    if (q === 'mesa') return Nativo.abreMotor('ABCDEFGH', 'jefe', azar(32), 'x'); if (q === 'cierra') return Nativo.cierraMotor(); if (q === 'motor') return Nativo.arrancaMotor('abcd', 'jefe', 3); const d = N.parse('Commander\n1 Goreclaw, Terror of Qal Sisma\n\nDeck\n1 Sol Ring\n1 Llanowar Elves\n1 Elvish Mystic\n1 Grizzly Bears\n1 Cultivate\n1 Beast Within\n93 Forest'); d.name = 'Prueba'; delete todos()['Prueba.dck'];
    const m = todos(); m['Prueba.dck'] = limpia(d); pon('mazos', m); location.hash = 'jugar/Prueba.dck'; await espera(1500); await solo('Prueba', 'Prueba.dck', 3, t => console.log(t));
  }
  // ---- Mi mesa: la partida corre en este móvil y los demás entran por el puente ----
  const cuerpoMio = () => ({codigo: cfg.codigo, clave: cfg.claveMesa}), miEnlace = () => `${NUBE.replace('//jugar.', '//mesa.')}/${cfg.codigo}/`;
  async function hospeda(nombre, f, avisa) {
    const d = mazo(f); if (!legal(d)) throw new Error(`El mazo «${d.name}» todavía no es legal. Ábrelo en Mazos para ver qué falta.`);
    if (!mia) {
      const s = lee('sesion', null); if (!s?.token) throw new Error('Para crear una mesa, entra antes con tu cuenta en Ajustes.'); if (enMotor) { enMotor = false; Nativo.dejaMesa(); Nativo.paraMotor(); await espera(900); }
      if (!cfg.codigo) { cfg.codigo = azar(8); cfg.llaveMesa = azar(32); } cfg.claveMesa = azar(24); pon('ajustes', cfg); Nativo.abreMotor(cfg.codigo, cfg.claveMesa, cfg.llaveMesa, s.token); mia = true; await espera(300);
    }
    await sentada({...cuerpoMio(), nombre}, d, avisa, true);
  }
  /** ¿Quedó mi mesa abierta de antes? El motor sigue vivo aunque se cierre la app. */
  async function sigueMia() { if (!conMotor() || !cfg.claveMesa) return; const h = await hola('127.0.0.1:36743', cfg.codigo); if (!h.mesa) return; mia = true; Nativo.sigueMotor(); if (location.hash.startsWith('#jugar')) jugar(); }
  const estadoMia = () => { const e = Nativo.estadoPuente(); return e === 'ok' ? 'Tu grupo la ve en Amigos y puede entrar desde cualquier sitio.' : e || 'Conectando con el puente…'; };
  let elegido = '';
  async function jugar(pre) {
    const l = lista(), hay = Nativo.hayMesa(); if (pre) elegido = pre; if (!l.some(d => d.file === elegido)) elegido = cfg.mazo && l.some(d => d.file === cfg.mazo) ? cfg.mazo : (l.find(d => d.legal) || l[0])?.file || '';
    vista.innerHTML = `<div class="page"><h1>Jugar</h1>${mia ? `<section class="hay"><h2>Tu mesa está abierta</h2><p id="mip">${esc(estadoMia())}</p><div class="row"><button class="main" id="mient">Entrar en mi mesa</button><button id="mienl">Compartir enlace</button><button id="micie">Cerrar la mesa</button></div><p class="soft small">La partida corre en este móvil: tenlo con batería y conexión hasta que acabéis.</p></section>` : ''}${hay && !(mia && enMia) ? `<section class="hay"><p>Tienes una partida abierta. La mesa te guarda el sitio.</p><div class="row"><button class="main" id="vol">Volver a la mesa</button><button id="dej">Quitarla</button></div></section>` : ''}
    <div class="deckpick"><div><label for="pn">Tu nombre en la mesa</label><input id="pn" maxlength="24" autocomplete="nickname" value="${esc(cfg.player || '')}" placeholder="Alex"></div>
    <div><label for="pd">Mazo</label><select id="pd">${l.length ? '' : '<option value="">No tienes mazos</option>'}${l.map(d => `<option value="${esc(d.file)}" ${d.file === elegido ? 'selected' : ''}>${esc(d.name)}${d.legal ? '' : ' (por revisar)'}</option>`).join('')}</select></div></div>
    ${conMotor() && !mia ? `<h2 style="margin-top:24px">Jugar con amigos</h2><p class="soft">Crea la mesa en este móvil y tu grupo la verá abierta en su lista. Puedes completar con rivales automáticos.</p><button class="${hay ? '' : 'main'} ancho" id="host">Crear mesa</button><p class="soft small" style="margin-top:8px">La partida corre aquí: gasta batería y, si el móvil se apaga, se corta para todos.</p>` : ''}
    ${Cuenta.invita()}<section id="amigos" class="zona"></section>
    ${conMotor() && !mia ? `<h2 style="margin-top:24px">Contra bots, en este móvil</h2><p class="soft">No necesita ordenador ni conexión. La primera vez tarda más en prepararse.</p><label for="riv">Rivales automáticos</label><select id="riv"><option>1</option><option>2</option><option selected>3</option></select><button class="ancho" id="solo">Jugar contra bots</button>` : ''}
    <h2 style="margin-top:28px">Unirse con un enlace</h2>
    <div style="margin-top:14px"><label for="ad">Enlace de la mesa</label><input id="ad" inputmode="url" autocapitalize="off" autocorrect="off" spellcheck="false" value="${esc(cfg.lastHost || '')}" placeholder="https://mesa.cuartasilla.workers.dev/AB12CD34/"></div>
    <button class="${hay || conMotor() ? '' : 'main'} ancho" id="join">Unirme a la mesa</button>
    <p class="soft" style="margin-top:18px">La mesa la crea alguien desde el ordenador o la app de Android y te pasa el enlace; después queda guardada en Amigos. Si se corta, vuelve a unirte con el mismo nombre y recuperas tu sitio.</p></div>`;
    $('#pd').onchange = e => { elegido = e.target.value; api('settings', {mazo: elegido}); }; $('#pn').onchange = e => api('settings', {player: e.target.value.trim()});
    if (mia) {
      $('#mient').onclick = run(async e => { if (Nativo.hayMesa() && enMia) return Nativo.vuelveMesa(); await conHost(e.target); }); $('#mienl').onclick = () => Nativo.comparte(miEnlace(), 'Mi mesa de Cuarta Silla');
      $('#micie').onclick = () => dialogo('<h2>¿Cerrar la mesa?</h2><p>Si hay una partida en marcha, se termina para todos.</p><div class="row end"><button data-d="cerrar">Cancelar</button><button class="main" data-d="ok">Cerrar la mesa</button></div>', {ok: d => { d.close(); Nativo.cierraMotor(); }});
      const p = $('#mip'), t = setInterval(() => { if (!p.isConnected) return clearInterval(t); p.textContent = estadoMia(); }, 1500);
    }
    if ($('#vol')) { $('#vol').onclick = () => Nativo.vuelveMesa(); $('#dej').onclick = () => { if (enMotor) { enMotor = false; Nativo.paraMotor(); } Nativo.dejaMesa(); setTimeout(() => jugar(), 150); }; }
    const conHost = async b => { const n = quien(), t = b.textContent; b.disabled = true; try { await api('settings', {player: n, mazo: elegido}); await hospeda(n, elegido, t => { b.textContent = t + '…'; }); } catch (x) { if (mia && Nativo.estadoMotor().startsWith('ERROR')) Nativo.cierraMotor(); if (mia) setTimeout(() => jugar(), 100); throw x; } finally { b.disabled = false; b.textContent = t; } };
    if ($('#host')) $('#host').onclick = run(async e => { if (!Cuenta.dentro) return dialogo('<h2>Falta tu cuenta</h2><p>Para que tus amigos puedan entrar en tu mesa desde fuera, entra antes con tu cuenta.</p><div class="row end"><button data-d="cerrar">Cancelar</button><button class="main" data-d="ok">Ir a mi cuenta</button></div>', {ok: d => { d.close(); location.hash = 'ajustes'; }}); await conHost(e.target); });
    if ($('#solo')) $('#solo').onclick = run(async e => {
      const n = $('#pn').value.trim() || 'Yo'; if (!elegido) throw new Error('Elige un mazo. Puedes importarlo desde Mazos.'); const b = e.target; b.disabled = true;
      try { await api('settings', {player: n, mazo: elegido}); await solo(n, elegido, +$('#riv').value, t => { b.textContent = t + '…'; }); } catch (x) { enMotor = false; Nativo.paraMotor(); throw x; } finally { b.disabled = false; b.textContent = 'Jugar contra bots'; }
    });
    const quien = () => { const n = $('#pn').value.trim(); if (!n) { $('#pn').focus(); throw new Error('Escribe tu nombre: sirve para recuperar tu sitio si te desconectas.'); } if (!elegido) throw new Error('Elige un mazo. Puedes importarlo desde Mazos.'); return n; };
    sentar = async (c, b) => { const n = quien(), t = b.textContent; b.disabled = true; b.textContent = 'Entrando…'; try { await api('settings', {player: n, mazo: elegido}); const g = amigos.find(a => a.grupo && a.codigo === c); if (g) await une(g.enlace, n, elegido, true); else await entraEn(c, n, elegido); } finally { b.disabled = false; b.textContent = t; } }; pintaAmigos(); miraAmigos();
    $('#join').onclick = run(async e => {
      const n = quien(); if (!$('#ad').value.trim()) { $('#ad').focus(); throw new Error('Pega el enlace de la mesa.'); }
      const b = e.target; b.disabled = true; b.textContent = 'Entrando en la mesa…'; try { await api('settings', {player: n, mazo: elegido}); await une($('#ad').value, n, elegido); } finally { b.disabled = false; b.textContent = 'Unirme a la mesa'; }
    });
  }
  function ajustes() {
    const f = N.reglas?.date; vista.innerHTML = `<div class="page">${novedad()}<h1>Ajustes</h1>${Cuenta.bloque()}
    ${WEB ? '' : `<section class="set"><h2>Actualizaciones</h2><div>${bloqueVersion()}</div></section>`}${WEB ? `<section class="set"><h2>Versión</h2><div><p>Estás usando la ${VERSION}. La web se actualiza sola.</p><button data-act="cambios">Historial de cambios</button></div></section>` : ''}
    <section class="set"><h2>Baneadas y Game Changers</h2><div><p>Listas del ${esc(f ? new Date(f + 'T12:00').toLocaleDateString('es', {day: 'numeric', month: 'long', year: 'numeric'}) : '—')}.<br><span class="soft small">${esc(N.reglas?.origin || '')}</span></p><p>En la partida cuenta la lista de quien crea la mesa.</p><button id="reg" ${cuantas ? '' : 'disabled'}>Actualizar desde Scryfall</button></div></section>
    <section class="set"><h2>Copia de tus mazos</h2><div><p>${Cuenta.dentro ? 'Tus mazos están en este aparato y en tu cuenta.' : WEB ? 'Los mazos se guardan en este navegador. Si borras sus datos, se pierden.' : 'Los mazos se guardan en este móvil. Si desinstalas la app, se pierden.'}</p><button id="cop" ${cuantas ? '' : 'disabled'}>Compartir todos los mazos</button></div></section>
    <p class="soft small" style="margin-top:20px">Cuarta Silla ${VERSION} ${WEB ? 'en la web' : 'para móvil'}, con ${cuantas.toLocaleString('es')} cartas. Proyecto personal sin relación con Wizards of the Coast. Imágenes: Scryfall. Cartas y motor de reglas: Forge (GPL-3.0).</p></div>`;
    $('#reg').onclick = run(async e => { e.target.disabled = true; try { await reglas(); ajustes(); aviso('Listas actualizadas.'); } finally { e.target.disabled = false; } });
    $('#cop').onclick = () => { const m = Object.values(todos()), L = o => Object.entries(o).map(([n, q]) => `${q} ${n}`).join('\n'); if (!m.length) return aviso('Todavía no tienes mazos.'); Nativo.comparte(m.map(d => `===== ${d.name} =====\nCommander\n${d.commander.map(c => '1 ' + c).join('\n')}\n\nDeck\n${L(d.main)}${Object.keys(d.side).length ? '\n\nSideboard\n' + L(d.side) : ''}`).join('\n\n\n'), 'Mazos de Cuarta Silla'); };
  }

  /** Texto que llega desde el menú Compartir de otra app: un enlace de mesa o una lista de cartas. */
  function mira() {
    if (!cuantas) return; const t = Nativo.compartido(); if (!t) return; if (t.startsWith('@prueba ')) return prueba(t.slice(8)).catch(e => aviso(e.message)); const e = t.match(/http:\/\/[A-Za-z0-9.-]+:\d{1,5}\/\?c=[A-Za-z0-9]+/) || t.match(/https:\/\/[A-Za-z0-9.-]+\.workers\.dev\/[A-Za-z0-9]{6,12}\/?(?=\s|$)/);
    if (e) { api('settings', {lastHost: e[0]}); if (location.hash === '#jugar') jugar(); else location.hash = 'jugar'; return; }
    const u = t.match(/https?:\/\/(?:www\.)?archidekt\.com\/\S+/); importar(); $('#it').value = u ? u[0] : t;
  }
  const listo = (async () => {
    try { const [c, r] = await Promise.all(['cartas.json', 'reglas.json'].map(f => fetch(f).then(x => x.json()))); propias = r; const g = lee('reglas', null); N.carga(c, g && g.fecha >= r.fecha ? g : r); cuantas = N.db.cartas.filter(x => x.b & 1).length; cargando = ''; setTimeout(N.calienta, 1500); }
    catch (e) { console.error(e); cargando = ''; fallo = WEB ? 'No he podido bajar las cartas. Recarga la página.' : 'No he podido leer las cartas. Vuelve a instalar la app.'; }
    if (document.readyState === 'loading') await new Promise(r => document.addEventListener('DOMContentLoaded', r, {once: true})); // el resto de la página puede no haberse leído aún
    await estado(); setTimeout(mira, 100); sigueMia().catch(() => {}); setTimeout(alArrancar, 3000); setInterval(alArrancar, 6 * 3600e3);
  })();
  return {api, vuelta, instala, nube: pide, ocupado: () => Nativo.enMesa(), motorCaido, jugar, ajustes, mira, copia: t => Nativo.copia(t), comparte: (t, n) => Nativo.comparte(t, n), vuelve: () => { if (location.hash.startsWith('#jugar') && cuantas) jugar(); }, sinMesa: () => aviso('No puedo abrir la mesa. Comprueba que siga abierta y tu conexión.'), listo};
})();
