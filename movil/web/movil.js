'use strict';
/* Hace en el teléfono lo que en el ordenador hace el launcher: guarda los mazos, busca cartas y se sienta a la mesa de otro. */
window.Movil = (() => {
  const VERSION = '%VERSION%', N = Nucleo, lee = (k, d) => { try { return JSON.parse(localStorage.getItem(k)) ?? d; } catch { return d; } };
  const pon = (k, v) => { try { localStorage.setItem(k, JSON.stringify(v)); } catch { throw new Error('El móvil no tiene espacio para guardar.'); } };
  const cfg = lee('ajustes', {}); let cargando = 'Leyendo las cartas…', fallo = '', cuantas = 0, propias = null;

  // ---- Red: la hace Android, porque una página no puede llamar a otra dirección ----
  let sig = 0; const esperan = {};
  const pide = (url, ficha = '', cuerpo = '') => new Promise(ok => { const id = ++sig; esperan[id] = ok; Nativo.pide(id, url, ficha, cuerpo); });
  const vuelta = (id, c, t) => { const f = esperan[id]; delete esperan[id]; f?.({c, t}); };
  async function baja(url, quien) { const r = await pide(url); if (!r.c) throw new Error('No hay conexión. Comprueba tu conexión a internet.'); if (r.c !== 200) throw new Error(`${quien} ha respondido ${r.c}.`); try { return JSON.parse(r.t); } catch { throw new Error(`No entiendo la respuesta de ${quien}.`); } }
  async function mesa(base, op, ficha, cuerpo) {
    const r = await pide(`${base}/api/${op}`, ficha, JSON.stringify(cuerpo)); if (!r.c) throw new Error('La mesa no responde. Comprueba que siga abierta y que tengas activada la misma red privada (Tailscale o la wifi).');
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

  const estadoDe = () => ({version: VERSION, installed: true, cards: cuantas, loading: cargando, error: fallo, phase: '', percent: -1, forgeVersion: '', player: cfg.player || '', lastHost: cfg.lastHost || '', rulesDate: N.reglas?.date, rulesOrigin: N.reglas?.origin, actualiza: {auto: cfg.auto !== false, ...act, mirado: cfg.mirado || 0}});
  // ---- Versiones nuevas: Android comprueba la firma y descarga; instalar siempre lo confirma la persona ----
  const act = {estado: '', nueva: '', notas: '', error: '', lista: ''};
  async function busca() {
    if (act.estado) return; act.error = ''; act.estado = 'Buscando actualizaciones'; const r = await new Promise(ok => { const id = ++sig; esperan[id] = ok; Nativo.actualiza(id); }); act.estado = '';
    if (r.c !== 200) { act.error = r.t || 'No he podido buscar actualizaciones.'; return; } const j = JSON.parse(r.t); cfg.mirado = Date.now(); pon('ajustes', cfg); act.lista = act.nueva = j.version || ''; act.notas = j.notas || '';
  }
  async function instala() { const r = await new Promise(ok => { const id = ++sig; esperan[id] = ok; Nativo.instala(id); }); if (r.c !== 200) throw new Error(r.t || 'No se ha podido instalar.'); }
  const alArrancar = () => { if (cfg.auto !== false) busca().catch(() => {}); };
  async function api(op, b) {
    const [k, q] = op.split('?'), p = Object.fromEntries(new URLSearchParams(q || '')); if (k !== 'status' && !cuantas) throw new Error('Aún estoy leyendo las cartas. Prueba en unos segundos.');
    switch (k) {
      case 'status': return estadoDe();
      case 'decks': return lista();
      case 'deck': return b ? guarda(b) : mazo(p.file);
      case 'delete': { const m = todos(); delete m[b.file]; pon('mazos', m); return lista(); }
      case 'analyze': return N.analyze({commander: b.commander, main: b.main, side: b.side});
      case 'search': return N.search(p).map(c => ({...N.json(c), gc: N.esGc(c)}));
      case 'card': { const c = N.find(p.name || ''); if (!c) throw new Error('No conozco esa carta.'); return {...N.json(c, true), gc: N.esGc(c), banned: N.reglas.banned.has(c.k)}; }
      case 'import': return importa(b.text);
      case 'settings': Object.assign(cfg, b); pon('ajustes', cfg); if (b.auto) alArrancar(); return estadoDe();
      case 'actualiza': await busca(); return estadoDe();
      default: throw new Error('Eso solo se puede hacer desde el ordenador.');
    }
  }

  // ---- Jugar ----
  async function une(enlace, nombre, f) {
    const m = enlace.trim().match(/^(?:https?:\/\/)?([A-Za-z0-9.-]+)(?::(\d{1,5}))?\/?(?:\?c=([A-Za-z0-9]+))?.*$/); if (!m) throw new Error('Ese enlace no parece de una mesa. Debe ser como http://100.80.12.3:36743/?c=AB12CD'); if (!m[3]) throw new Error('Al enlace le falta el código de la mesa. Pide que te lo pasen entero.');
    const d = mazo(f); if (!legal(d)) throw new Error(`El mazo «${d.name}» todavía no es legal. Ábrelo en Mazos para ver qué falta.`);
    const base = `http://${m[1]}:${m[2] || 36743}`, sitio = `${base}|${m[3]}|${nombre}`;
    const sienta = async ficha => { for (let i = 0; ; i++) try { await mesa(base, 'accion', ficha, {tipo: 'mazo', mazo: d}); return; } catch (e) { if (e.message.includes('ya ha empezado')) return; if (!e.message.includes('leyendo') || i > 120) throw e; await new Promise(r => setTimeout(r, 500)); } };
    // Si Android cerró la app a media partida, la ficha guardada devuelve el sitio al momento
    let ficha = cfg.sitio === sitio ? cfg.ficha : ''; if (ficha) try { await sienta(ficha); } catch (e) { if (e.c !== 401) throw e; ficha = ''; }
    if (!ficha) { ficha = (await mesa(base, 'entrar', '', {codigo: m[3], nombre})).ficha; if (!ficha) throw new Error('En esa dirección no hay una mesa de Cuarta Silla.'); await sienta(ficha); await api('settings', {sitio, ficha}); }
    await api('settings', {lastHost: enlace.trim()}); Nativo.abreMesa(`${base}/?t=${Date.now()}#f=${ficha}`);
  }
  // ---- Partida contra bots con el motor dentro del móvil ----
  const conMotor = () => { try { return Nativo.llevaMotor(); } catch { return false; } }, espera = ms => new Promise(r => setTimeout(r, ms)), LOCAL = 'http://127.0.0.1:36743'; let enMotor = false;
  const azar = n => [...crypto.getRandomValues(new Uint8Array(n))].map(x => 'ABCDEFGHJKMNPQRSTUVWXYZ23456789'[x % 31]).join('');
  async function solo(nombre, f, rivales, avisa) {
    const d = mazo(f); if (!legal(d)) throw new Error(`El mazo «${d.name}» todavía no es legal. Ábrelo en Mazos para ver qué falta.`); const codigo = azar(6);
    Nativo.arrancaMotor(codigo, azar(24), rivales); enMotor = true; let ficha = ''; const t0 = Date.now();
    while (!ficha) { const e = Nativo.estadoMotor(); if (e.startsWith('ERROR')) throw new Error('El motor no ha arrancado: ' + e.slice(6)); if (Date.now() - t0 > 240000) throw new Error('El motor tarda demasiado en este móvil.'); avisa(e || 'Preparando el motor'); try { ficha = (await mesa(LOCAL, 'entrar', '', {codigo, nombre})).ficha; } catch { await espera(500); } }
    for (let i = 0; ; i++) try { await mesa(LOCAL, 'accion', ficha, {tipo: 'mazo', mazo: d}); break; } catch (e) { if (e.message.includes('ya ha empezado')) break; if (!e.message.includes('leyendo') || i > 480) throw e; avisa('Leyendo las cartas'); await espera(500); }
    await api('settings', {sitio: '', ficha: ''}); Nativo.abreMesa(`${LOCAL}/?t=${Date.now()}#f=${ficha}`);
  }
  const motorCaido = () => { if (!enMotor) return; enMotor = false; Nativo.dejaMesa(); aviso('El motor se ha cerrado. Seguramente al móvil le ha faltado memoria.'); };
  async function prueba(q) {
    if (q === 'motor') return Nativo.arrancaMotor('abcd', 'jefe', 3); const d = N.parse('Commander\n1 Goreclaw, Terror of Qal Sisma\n\nDeck\n1 Sol Ring\n1 Llanowar Elves\n1 Elvish Mystic\n1 Grizzly Bears\n1 Cultivate\n1 Beast Within\n93 Forest'); d.name = 'Prueba'; delete todos()['Prueba.dck'];
    const m = todos(); m['Prueba.dck'] = limpia(d); pon('mazos', m); location.hash = 'jugar/Prueba.dck'; await espera(1500); await solo('Prueba', 'Prueba.dck', 3, t => console.log(t));
  }
  let elegido = '';
  async function jugar(pre) {
    const l = lista(), hay = Nativo.hayMesa(); if (pre) elegido = pre; if (!l.some(d => d.file === elegido)) elegido = cfg.mazo && l.some(d => d.file === cfg.mazo) ? cfg.mazo : (l.find(d => d.legal) || l[0])?.file || '';
    vista.innerHTML = `<div class="page"><h1>Jugar</h1>${hay ? `<section class="hay"><p>Tienes una partida abierta. La mesa te guarda el sitio.</p><div class="row"><button class="main" id="vol">Volver a la mesa</button><button id="dej">Quitarla</button></div></section>` : ''}
    <div class="deckpick"><div><label for="pn">Tu nombre en la mesa</label><input id="pn" maxlength="24" autocomplete="nickname" value="${esc(cfg.player || '')}" placeholder="Alex"></div>
    <div><label for="pd">Mazo</label><select id="pd">${l.length ? '' : '<option value="">No tienes mazos</option>'}${l.map(d => `<option value="${esc(d.file)}" ${d.file === elegido ? 'selected' : ''}>${esc(d.name)}${d.legal ? '' : ' (por revisar)'}</option>`).join('')}</select></div></div>
    ${conMotor() ? `<h2 style="margin-top:24px">Contra bots, en este móvil</h2><p class="soft">No necesita ordenador ni conexión. La primera vez tarda más en prepararse.</p><label for="riv">Rivales automáticos</label><select id="riv"><option>1</option><option>2</option><option selected>3</option></select><button class="${hay ? '' : 'main'} ancho" id="solo">Jugar contra bots</button><h2 style="margin-top:28px">En una mesa</h2>` : ''}
    <div style="margin-top:14px"><label for="ad">Enlace de la mesa</label><input id="ad" inputmode="url" autocapitalize="off" autocorrect="off" spellcheck="false" value="${esc(cfg.lastHost || '')}" placeholder="http://100.80.12.3:36743/?c=AB12CD"></div>
    <button class="${hay || conMotor() ? '' : 'main'} ancho" id="join">Unirme a la mesa</button>
    <p class="soft" style="margin-top:18px">La mesa la crea alguien desde el ordenador y te pasa el enlace. Si no estáis en la misma wifi, activa Tailscale en el móvil antes de unirte. Si se corta, vuelve a unirte con el mismo nombre y recuperas tu sitio.</p></div>`;
    $('#pd').onchange = e => { elegido = e.target.value; api('settings', {mazo: elegido}); }; $('#pn').onchange = e => api('settings', {player: e.target.value.trim()});
    if (hay) { $('#vol').onclick = () => Nativo.vuelveMesa(); $('#dej').onclick = () => { if (enMotor) { enMotor = false; Nativo.paraMotor(); } Nativo.dejaMesa(); setTimeout(() => jugar(), 150); }; }
    if ($('#solo')) $('#solo').onclick = run(async e => {
      const n = $('#pn').value.trim() || 'Yo'; if (!elegido) throw new Error('Elige un mazo. Puedes importarlo desde Mazos.'); const b = e.target; b.disabled = true;
      try { await api('settings', {player: n, mazo: elegido}); await solo(n, elegido, +$('#riv').value, t => { b.textContent = t + '…'; }); } catch (x) { enMotor = false; Nativo.paraMotor(); throw x; } finally { b.disabled = false; b.textContent = 'Jugar contra bots'; }
    });
    $('#join').onclick = run(async e => {
      const n = $('#pn').value.trim(); if (!n) { $('#pn').focus(); throw new Error('Escribe tu nombre: sirve para recuperar tu sitio si te desconectas.'); } if (!elegido) throw new Error('Elige un mazo. Puedes importarlo desde Mazos.'); if (!$('#ad').value.trim()) { $('#ad').focus(); throw new Error('Pega el enlace de la mesa.'); }
      const b = e.target; b.disabled = true; b.textContent = 'Entrando en la mesa…'; try { await api('settings', {player: n, mazo: elegido}); await une($('#ad').value, n, elegido); } finally { b.disabled = false; b.textContent = 'Unirme a la mesa'; }
    });
  }
  function ajustes() {
    const f = N.reglas?.date; vista.innerHTML = `<div class="page">${novedad()}<h1>Ajustes</h1>
    <section class="set"><h2>Actualizaciones</h2><div>${bloqueVersion()}</div></section>
    <section class="set"><h2>Baneadas y Game Changers</h2><div><p>Listas del ${esc(f ? new Date(f + 'T12:00').toLocaleDateString('es', {day: 'numeric', month: 'long', year: 'numeric'}) : '—')}.<br><span class="soft small">${esc(N.reglas?.origin || '')}</span></p><p>En la partida cuenta la lista de quien crea la mesa.</p><button id="reg" ${cuantas ? '' : 'disabled'}>Actualizar desde Scryfall</button></div></section>
    <section class="set"><h2>Copia de tus mazos</h2><div><p>Los mazos se guardan en este móvil. Si desinstalas la app, se pierden.</p><button id="cop" ${cuantas ? '' : 'disabled'}>Compartir todos los mazos</button></div></section>
    <p class="soft small" style="margin-top:20px">Cuarta Silla ${VERSION} para móvil, con ${cuantas.toLocaleString('es')} cartas. Proyecto personal sin relación con Wizards of the Coast. Imágenes: Scryfall. Cartas y motor de reglas: Forge (GPL-3.0).</p></div>`;
    $('#reg').onclick = run(async e => { e.target.disabled = true; try { await reglas(); ajustes(); aviso('Listas actualizadas.'); } finally { e.target.disabled = false; } });
    $('#cop').onclick = () => { const m = Object.values(todos()), L = o => Object.entries(o).map(([n, q]) => `${q} ${n}`).join('\n'); if (!m.length) return aviso('Todavía no tienes mazos.'); Nativo.comparte(m.map(d => `===== ${d.name} =====\nCommander\n${d.commander.map(c => '1 ' + c).join('\n')}\n\nDeck\n${L(d.main)}${Object.keys(d.side).length ? '\n\nSideboard\n' + L(d.side) : ''}`).join('\n\n\n'), 'Mazos de Cuarta Silla'); };
  }

  /** Texto que llega desde el menú Compartir de otra app: un enlace de mesa o una lista de cartas. */
  function mira() {
    if (!cuantas) return; const t = Nativo.compartido(); if (!t) return; if (t.startsWith('@prueba ')) return prueba(t.slice(8)).catch(e => aviso(e.message)); const e = t.match(/http:\/\/[A-Za-z0-9.-]+:\d{1,5}\/\?c=[A-Za-z0-9]+/);
    if (e) { api('settings', {lastHost: e[0]}); if (location.hash === '#jugar') jugar(); else location.hash = 'jugar'; return; }
    const u = t.match(/https?:\/\/(?:www\.)?archidekt\.com\/\S+/); importar(); $('#it').value = u ? u[0] : t;
  }
  const listo = (async () => {
    try { const [c, r] = await Promise.all(['cartas.json', 'reglas.json'].map(f => fetch(f).then(x => x.json()))); propias = r; const g = lee('reglas', null); N.carga(c, g && g.fecha >= r.fecha ? g : r); cuantas = N.db.cartas.filter(x => x.b & 1).length; cargando = ''; setTimeout(N.calienta, 1500); }
    catch (e) { console.error(e); cargando = ''; fallo = 'No he podido leer las cartas. Vuelve a instalar la app.'; }
    await estado(); setTimeout(mira, 100); setTimeout(alArrancar, 3000); setInterval(alArrancar, 6 * 3600e3);
  })();
  return {api, vuelta, instala, motorCaido, jugar, ajustes, mira, copia: t => Nativo.copia(t), comparte: (t, n) => Nativo.comparte(t, n), vuelve: () => { if (location.hash.startsWith('#jugar') && cuantas) jugar(); }, sinMesa: () => aviso('No puedo abrir la mesa. Comprueba que siga abierta y tu conexión.'), listo};
})();
