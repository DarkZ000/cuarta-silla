'use strict';
const $ = (s, e = document) => e.querySelector(s), vista = $('#vista'), T = $('meta[name=token]').content;
/* En la app del móvil no hay launcher: Movil hace su trabajo dentro del teléfono */
const M = window.Movil, estrecho = () => matchMedia('(max-width:900px)').matches;
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[c]));
let st = {}, deck = null, an = null, dirty = false, timer, view = '', tab = 'buscar', mano = [], pubIp = '';
const GRP = {Creature: 'Criaturas', Planeswalker: 'Planeswalkers', Battle: 'Batallas', Instant: 'Instantáneos', Sorcery: 'Conjuros', Artifact: 'Artefactos', Enchantment: 'Encantamientos', Land: 'Tierras', Other: 'Otras'};
const COL = {W: 'Blanco', U: 'Azul', B: 'Negro', R: 'Rojo', G: 'Verde'};

async function api(op, body) { const r = await pregunta(op, body); if (body && (op === 'deck' || op === 'delete')) Cuenta.cambio(); return r; }
async function pregunta(op, body) {
  if (M) return M.api(op, body);
  const r = await fetch('/api/' + op, body === undefined ? {headers: {'X-Token': T}} : {method: 'POST', headers: {'X-Token': T, 'Content-Type': 'application/json'}, body: JSON.stringify(body)})
    .catch(() => { throw new Error('El launcher está cerrado. Vuelve a abrirlo y recarga esta página.'); });
  if (r.status === 403) throw new Error('El launcher se ha reiniciado. Recarga esta página.');
  const j = await r.json(); if (!r.ok) { const e = new Error(j.error || 'Algo ha fallado.'); e.ocupada = j.ocupada; throw e; } return j;
}
let avT; function aviso(t) { const a = $('#aviso'); a.textContent = t; a.classList.add('on'); clearTimeout(avT); avT = setTimeout(() => a.classList.remove('on'), Math.max(2600, t.length * 60)); }
const run = f => async e => { try { await f(e); } catch (x) { aviso(x.message); } };
const pips = s => `<span class="pips" aria-label="${s ? [...s].map(c => COL[c]).join(', ') : 'Incoloro'}">${(s ? [...s] : ['C']).map(c => `<i class="pip" style="background:var(--${c})"></i>`).join('')}</span>`;
function cost(c) {
  return '<span class="pips">' + c.split(' ').filter(Boolean).map(t => {
    if (t === '//') return '<span>/</span>'; const cs = [...t].filter(x => 'WUBRG'.includes(x));
    const bg = cs.length > 1 ? `linear-gradient(135deg,var(--${cs[0]}) 50%,var(--${cs[1]}) 50%)` : `var(--${cs[0] || 'C'})`;
    return `<i class="pip ${t.length > 1 ? 'half' : ''}" style="font-style:normal;background:${bg}">${esc(t.length === 2 && cs.length === 2 ? '' : t.length > 2 ? '' : t)}</i>`;
  }).join('') + '</span>';
}
const img = (c, back) => c.set ? `/img?t=${T}&set=${encodeURIComponent(c.set)}&num=${encodeURIComponent(c.num)}${back ? '&back=1' : ''}` : '';
/* Una imagen que falla se deja oculta (debajo está el texto) y se vuelve a pedir unas cuantas veces */
const mal = new Set(), veces = {}; document.addEventListener('error', e => { const i = e.target; if (i.tagName !== 'IMG') return; const s = i.getAttribute('src').replace(/&r=\d+$/, ''), n = veces[s] = (veces[s] || 0) + 1; i.style.visibility = 'hidden'; if (n > 12) { mal.add(s); i.remove(); return; } setTimeout(() => { if (i.isConnected) i.src = s + '&r=' + n; }, Math.min(8000, 700 * n)); }, true);
document.addEventListener('load', e => { if (e.target.tagName === 'IMG') { e.target.style.visibility = ''; delete veces[e.target.getAttribute('src').replace(/&r=\d+$/, '')]; } }, true);

function dialogo(html, on = {}) {
  const d = $('#dialogo'); d.innerHTML = html; d.onclick = run(async e => { const b = e.target.closest('[data-d]'); if (!b) return; if (b.dataset.d === 'cerrar') return d.close(); await on[b.dataset.d](d, b); }); d.showModal(); return d;
}
async function copiar(t, msg) { if (M) { M.copia(t); return aviso(msg); } try { await navigator.clipboard.writeText(t); } catch { const a = document.createElement('textarea'); a.value = t; ($('dialog[open]') || document.body).append(a); a.select(); document.execCommand('copy'); a.remove(); } aviso(msg); }

// ---------- estado general ----------
async function estado() {
  const foto = () => JSON.stringify([st.installed, st.cards, st.loading, st.error, st.actualiza?.lista, view === 'ajustes' && st.actualiza]), antes = foto();
  try { st = await api('status'); } catch (e) { $('#estado').textContent = e.message; return; }
  $('#estado').textContent = st.phase ? st.phase + (st.percent > 0 ? ` · ${st.percent} %` : '') : st.loading || (st.installed ? st.mesa ? 'Mesa abierta' : `Forge ${st.forgeVersion}` : 'Forge sin instalar');
  const p = $('progress'); if (p && st.percent >= 0) p.value = st.percent; const f = $('#fase'); if (f) f.textContent = st.phase;
  if (antes !== foto()) ruta(true);
  clearTimeout(timer); timer = setTimeout(estado, st.phase || st.loading ? 700 : 4000);
}
async function ruta(force) {
  const h = (location.hash || '#mazos').slice(1), [sec, ...r] = h.split('/'), arg = decodeURIComponent(r.join('/'));
  if (!force && view === h) return;
  if (dirty && view.startsWith('mazo/')) await guardar(true).catch(e => aviso(e.message));
  if (force && view === h && !$('.hero') && (sec === 'mazo' && deck || sec === 'jugar')) return;
  view = h; oculta(); document.querySelectorAll('nav a').forEach(a => a.toggleAttribute('aria-current', a.hash === '#' + (sec === 'mazo' ? 'mazos' : sec)));
  if (sec === 'ajustes') return M ? M.ajustes() : ajustes();
  if (!st.installed || !st.cards) return bienvenida();
  try { if (sec === 'mazo') await abrir(arg); else if (sec === 'jugar') await (M ? M.jugar(arg) : jugar()); else await mazos(); } catch (e) { vista.innerHTML = `<div class="page"><p class="err">${esc(e.message)}</p><a href="#mazos">Volver a los mazos</a></div>`; }
}
addEventListener('hashchange', () => ruta());
matchMedia('(max-width:900px)').addEventListener('change', e => { if (!e.matches && tab === 'lista' && $('#tool')) { tab = 'buscar'; herr(); } });
addEventListener('beforeunload', e => { if (dirty) { guardar(true); e.preventDefault(); } });

// ---------- versión nueva ----------
const novedad = () => { const u = st.actualiza; return u?.lista ? `<section class="nueva"><div><b>Versión ${esc(u.lista)} lista</b>${u.notas ? `<p>${esc(u.notas)}</p>` : ''}</div><button class="main" data-act="pon">${M ? 'Instalar' : 'Reiniciar y actualizar'}</button></section>` : ''; };
/* Historial de cambios, y un aviso con lo nuevo la primera vez que se abre cada versión */
const visto = {lee: () => { try { return localStorage.getItem('visto') || ''; } catch { return st.version; } }, pon: () => { try { localStorage.setItem('visto', st.version); } catch { } }};
const estrena = () => visto.lee() === st.version ? '' : `<section class="nueva"><div><b>Has actualizado a la ${esc(st.version)}</b></div><button data-act="cambios">Ver novedades</button><button class="plain" data-act="visto">Cerrar</button></section>`;
async function cambios() {
  const l = await (await fetch('cambios.json')).json(); visto.pon(); vista.querySelector('[data-act=visto]')?.closest('section').remove();
  dialogo(`<h2>Historial de cambios</h2><div class="cambios" tabindex="0" autofocus>${l.map(x => `<h3>${esc(x.v)} <span class="soft small">${new Date(x.fecha + 'T12:00').toLocaleDateString('es', {day: 'numeric', month: 'long', year: 'numeric'})}</span></h3><ul>${x.cambios.map(c => `<li>${esc(c)}</li>`).join('')}</ul>`).join('')}</div><div class="row end"><button class="main" data-d="cerrar">Cerrar</button></div>`, {});
}
const bloqueVersion = () => { const u = st.actualiza || {}; return `${u.lista ? '' : `<p>${u.estado ? esc(u.estado) + '…' : u.error ? `<span class="err">${esc(u.error)}</span>` : u.mirado ? `Tienes la última versión, la ${esc(st.version)}.` : `Versión ${esc(st.version)}.`}</p>`}<label class="chk"><input type="checkbox" data-act="auto" ${u.auto ? 'checked' : ''}><span>Buscar y descargar las versiones nuevas automáticamente</span></label><div class="row" style="margin-top:12px"><button data-act="busca" ${u.estado ? 'disabled' : ''}>Buscar ahora</button><button data-act="cambios">Historial de cambios</button></div>`; };
vista.addEventListener('click', run(async e => {
  const b = e.target.closest('[data-act]'); if (!b) return; const a = b.dataset.act;
  if (a === 'cambios') return cambios(); if (a === 'visto') { visto.pon(); b.closest('section').remove(); return; }
  if (a === 'auto') { st = await api('settings', {auto: b.checked}); return; }
  if (a === 'busca') { b.disabled = true; b.textContent = 'Buscando…'; st = await api('actualiza', {}); return ruta(true); }
  if (dirty) await guardar(true); b.disabled = true; if (M) return M.instala().finally(() => { b.disabled = false; });
  await api('reinicia', {}); clearTimeout(timer); b.textContent = 'Reiniciando…'; const v = 'CuartaSilla ' + st.version + ' ';
  for (let i = 0; i < 60; i++) { await new Promise(r => setTimeout(r, 700)); try { const t = await (await fetch('/hola')).text(); if (i > 3 && (!t.startsWith(v) || i > 30)) return location.reload(); } catch { } } aviso('No ha vuelto a arrancar. Abre Cuarta Silla otra vez.');
}));

function bienvenida() {
  if (M) { vista.innerHTML = `<div class="page hero"><h1>Cuarta Silla</h1><p class="${st.error ? 'err' : ''}">${esc(st.error || st.loading)}</p></div>`; return; }
  const working = st.phase || st.loading;
  vista.innerHTML = `<div class="page hero"><h1>Tu mesa de Commander, con las reglas puestas</h1>
  ${working ? `<p id="fase">${esc(st.phase || st.loading)}</p>${st.phase ? `<progress max="100" value="${Math.max(0, st.percent)}"></progress>` : ''}` :
  `<p>Las reglas las aplica Forge, un motor libre que trabaja por debajo. Se descarga una vez desde su GitHub oficial. Solo lo necesita quien crea las mesas.</p>
  ${st.error ? `<p class="err">${esc(st.error)}</p>` : ''}
  <div class="row"><button class="main" id="ins">Instalar Forge</button><button id="ya">Ya lo tengo instalado</button></div>`}</div>`;
  if (working) return;
  $('#ins').onclick = instalar;
  $('#ya').onclick = carpeta;
}
const instalar = run(async () => { const v = await api('latest');
  dialogo(`<h2>Descargar Forge ${esc(v.version)}</h2><p>${esc(v.file)}, ${Math.round(v.size / 1048576)} MB, desde github.com/Card-Forge/forge.</p><div class="row end"><button data-d="cerrar">Cancelar</button><button class="main" data-d="ok">Descargar e instalar</button></div>`, {ok: async d => { d.close(); st = await api('install', {}); if (!st.installed) bienvenida(); estado(); }}); });
const carpeta = () => dialogo(`<h2>Carpeta de Forge</h2><label for="fd">Ruta de la carpeta donde está instalado</label><input id="fd" value="${esc(st.forgeDir)}" placeholder="/home/alex/forge" autofocus><div class="row end"><button data-d="cerrar">Cancelar</button><button class="main" data-d="ok">Usar esta carpeta</button></div>`,
  {ok: async d => { await api('settings', {forgeDir: $('#fd').value}); d.close(); estado(); }});

// ---------- mazos ----------
async function mazos() {
  const l = await api('decks');
  if (!l.length && !visto.lee()) visto.pon();
  vista.innerHTML = `<div class="page">${novedad() || estrena()}<div class="row"><h1 class="grow">Mazos</h1><button id="nuevo">Mazo nuevo</button><button class="main" id="imp">Importar mazo</button></div>
  ${l.length ? `<ul class="shelf">${l.map(d => `<li><button data-f="${esc(d.file)}"><span class="art"><span class="ph"><span>${esc(d.commander.join(' y ') || 'Sin comandante')}</span>${pips(d.ci)}</span>${d.set ? `<img loading="lazy" alt="" src="${img(d)}">` : ''}</span><strong>${esc(d.name)}</strong><span class="small ${d.legal ? 'soft' : 'err'}">${d.legal ? `Listo para jugar, bracket aprox. ${d.bracket}` : `${d.total} cartas, por revisar`}</span></button>${d.legal ? `<a class="btn jg" href="#jugar/${encodeURIComponent(d.file)}" aria-label="Jugar con ${esc(d.name)}">Jugar</a>` : ''}</li>`).join('')}</ul>`
    : `<p class="soft" style="margin-top:24px;font-size:19px;max-width:34em">Todavía no hay mazos. Importa uno de Archidekt con su enlace, o pega la lista de Moxfield, TappedOut, MTGO o Arena.</p>`}</div>`;
  $('#imp').onclick = importar; $('#nuevo').onclick = () => { deck = {name: 'Mazo nuevo', file: '', source: '', commander: [], main: {}, side: {}, unknown: []}; dirty = false; location.hash = 'mazo/'; };
  vista.querySelectorAll('[data-f]').forEach(b => b.onclick = () => { deck = null; location.hash = 'mazo/' + encodeURIComponent(b.dataset.f); });
}
function importar() {
  return dialogo(`<h2>Importar mazo</h2><label for="it">Enlace de Archidekt o lista de cartas</label><textarea id="it" rows="12" autofocus placeholder="https://archidekt.com/decks/…&#10;&#10;o bien&#10;&#10;1 Atraxa, Praetors' Voice&#10;1 Sol Ring&#10;…"></textarea>
  <p class="soft small" style="margin-top:8px">En Moxfield: More, Export, copiar. Valen también nombres en español.</p>
  <div class="row"><input type="file" id="ifi" accept=".txt,.dek,.dck,.csv" hidden><button data-d="file">Abrir fichero</button><span class="grow"></span><button data-d="cerrar">Cancelar</button><button class="main" data-d="ok">Importar</button></div>`, {
    file: () => { const f = $('#ifi'); f.onchange = async () => { if (f.files[0]) $('#it').value = await f.files[0].text(); }; f.click(); },
    ok: async (d, b) => { b.disabled = true; try { const r = await api('import', {text: $('#it').value}); deck = {...r, file: ''}; d.close(); const s = await api('deck', deck); deck = {...deck, name: s.name, file: s.file}; dirty = false; location.hash = 'mazo/' + encodeURIComponent(s.file);
      const n = r.unknown.length; aviso(n ? `Importado. ${n === 1 ? 'Una línea no se ha reconocido' : n + ' líneas no se han reconocido'}.` : 'Mazo importado.'); } finally { b.disabled = false; } }
  });
}

// ---------- editor ----------
async function abrir(f) {
  if (!f) { if (!deck) { location.hash = 'mazos'; return; } }
  else if (!deck || deck.file !== f) { deck = await api('deck?file=' + encodeURIComponent(f)); }
  mano = []; an = await api('analyze', deck); if (estrecho()) tab = an.total ? 'lista' : 'buscar'; else if (tab === 'lista') tab = 'buscar'; pinta();
}
function pinta() {
  vista.innerHTML = `<div class="editor"><section class="list"><div class="title"><input id="nom" aria-label="Nombre del mazo" maxlength="80" value="${esc(deck.name)}"><button id="exp">Exportar</button><button class="main" id="jug">Jugar</button><button class="plain" id="del" ${deck.file ? '' : 'hidden'}>Borrar</button></div><div id="cuerpo"></div></section>
  <aside class="tools" aria-label="Herramientas del mazo"><div class="tabs" role="tablist"><button role="tab" class="solom" data-t="lista">Mazo</button><button role="tab" data-t="buscar">Añadir<span class="nom"> cartas</span></button><button role="tab" data-t="datos">Análisis</button><button role="tab" data-t="mano">Mano<span class="nom"> inicial</span></button></div><div id="tool" style="display:contents"></div></aside></div>`;
  $('#nom').onchange = e => { deck.name = e.target.value.trim() || 'Mazo sin nombre'; cambia(false); };
  $('#exp').onclick = exportar;
  $('#jug').onclick = run(async () => { await guardar(); location.hash = 'jugar/' + encodeURIComponent(deck.file); });
  $('#del').onclick = () => dialogo(`<h2>¿Borrar «${esc(deck.name)}»?</h2><p>${M ? 'No se puede deshacer.' : 'Desaparece también de Forge. Queda una copia en la papelera del launcher.'}</p><div class="row end"><button data-d="cerrar">Cancelar</button><button class="main" data-d="ok">Borrar mazo</button></div>`, {ok: async d => { await api('delete', {file: deck.file}); dirty = false; deck = null; d.close(); location.hash = 'mazos'; }});
  vista.querySelectorAll('[data-t]').forEach(b => b.onclick = () => { tab = b.dataset.t; herr(); });
  cuerpo(); herr();
}
const linea = (n, q, bad) => { const c = an.cards[n] || {name: n, cost: '', es: ''}; return `<div class="ln ${bad.has(n) ? 'bad' : ''}" data-c="${esc(n)}"><span class="q">${q}</span><button class="nm" data-ver title="${esc(c.es || n)}">${esc(n)}${c.gc ? ' <span class="gc" title="Game Changer">GC</span>' : ''}</button><span class="cost">${cost(c.cost)}</span><span class="act">${c.commander && deck.commander.length < 2 ? '<button data-a="cmd" title="Hacer comandante" aria-label="Hacer comandante">★</button>' : ''}<button data-a="-" aria-label="Quitar una copia de ${esc(n)}">−</button><button data-a="+" aria-label="Añadir una copia de ${esc(n)}">+</button></span></div>`; };
function cuerpo() {
  const bad = new Set(an.issues.filter(i => i.level === 'error').flatMap(i => i.cards)), g = {};
  for (const [n, q] of Object.entries(deck.main)) (g[an.cards[n]?.group || 'Other'] ||= []).push([n, q]);
  const side = Object.entries(deck.side);
  $('#cuerpo').innerHTML = `<div class="facts"><span><b>${an.total}</b> cartas</span><span>${pips(an.ci)}</span><span>${an.lands} tierras</span><span>Coste medio ${String(an.avg).replace('.', ',')}</span><span title="Orientativo: Game Changers y combos conocidos">Bracket aprox. ${an.bracket}</span><span class="${an.legal ? 'ok' : 'err'}">${an.legal ? 'Listo para jugar' : 'No es legal todavía'}</span><span class="soft small" id="gua">${dirty ? 'Guardando…' : deck.file ? 'Guardado' : ''}</span></div>
  ${deck.guessed ? `<p>La lista no decía quién es el comandante. He supuesto que es <b>${esc(deck.commander.join(' y '))}</b>.</p>` : ''}
  ${an.issues.length || deck.unknown.length ? `<ul class="issues">${an.issues.map(i => `<li><span class="${i.level === 'error' ? 'err' : 'soft'}">${esc(i.text)}${i.cards.length ? ':' : ''}</span> ${esc(i.cards.join(', '))}</li>`).join('')}${deck.unknown.map((u, i) => `<li><span class="err">No reconozco</span> «${esc(u.name)}». ${u.near ? `<button data-near="${i}">Usar ${esc(u.near)}</button>` : ''}<button data-ign="${i}">Descartar</button></li>`).join('')}</ul>` : ''}
  <div class="cols"><div class="grp"><h3>Comandante</h3>${deck.commander.map(n => { const c = an.cards[n] || {cost: ''}; return `<div class="ln" data-c="${esc(n)}"><button class="nm" data-ver>${esc(n)}</button><span class="cost">${cost(c.cost)}</span><span class="act"><button data-a="uncmd" aria-label="Pasar ${esc(n)} al mazo" title="Pasar al mazo">↓</button><button data-a="rmcmd" aria-label="Quitar ${esc(n)}">−</button></span></div>`; }).join('') || '<p class="soft small" style="margin:6px 4px">Búscalo en «Añadir cartas» y pulsa ★.</p>'}</div>
  ${Object.keys(GRP).filter(k => g[k]).map(k => `<div class="grp"><h3>${GRP[k]}<span>${g[k].reduce((a, x) => a + x[1], 0)}</span></h3>${g[k].sort((a, b) => (an.cards[a[0]]?.cmc || 0) - (an.cards[b[0]]?.cmc || 0) || a[0].localeCompare(b[0])).map(([n, q]) => linea(n, q, bad)).join('')}</div>`).join('')}
  ${side.length ? `<div class="grp"><h3>Fuera del mazo<span>${side.reduce((a, x) => a + x[1], 0)}</span></h3>${side.map(([n, q]) => `<div class="ln" data-c="${esc(n)}"><span class="q">${q}</span><button class="nm" data-ver>${esc(n)}</button><span class="act"><button data-a="in" title="Meter en el mazo" aria-label="Meter ${esc(n)} en el mazo">↑</button><button data-a="s-" aria-label="Quitar ${esc(n)}">−</button></span></div>`).join('')}</div>` : ''}</div>`;
}
const pon = (o, n, d) => { const v = (o[n] || 0) + d; if (v > 0) o[n] = v; else delete o[n]; };
function accion(a, n) {
  if (a === '+') pon(deck.main, n, 1); if (a === '-') pon(deck.main, n, -1); if (a === 's-') pon(deck.side, n, -1);
  if (a === 'in') { pon(deck.side, n, -1); pon(deck.main, n, 1); }
  if (a === 'cmd') { if (deck.commander.length >= 2 || deck.commander.includes(n)) return; if (deck.main[n]) pon(deck.main, n, -1); deck.commander.push(n); }
  if (a === 'uncmd' || a === 'rmcmd') { deck.commander = deck.commander.filter(x => x !== n); if (a === 'uncmd') pon(deck.main, n, 1); }
  deck.guessed = false; cambia();
}
vista.addEventListener('click', run(async e => {
  const b = e.target.closest('button'); if (!b || !deck) return;
  if (b.dataset.a) return accion(b.dataset.a, b.closest('[data-c]').dataset.c);
  if (b.dataset.near !== undefined) { const u = deck.unknown.splice(+b.dataset.near, 1)[0]; pon(deck.main, u.near, u.n); return cambia(); }
  if (b.dataset.ign !== undefined) { deck.unknown.splice(+b.dataset.ign, 1); return cuerpo(); }
  if (b.dataset.ver !== undefined) return ficha(b.closest('[data-c]').dataset.c);
}));
let seq = 0, gT;
async function cambia(re = true) {
  dirty = true; const s = ++seq; clearTimeout(gT);
  try { if (re) { const r = await api('analyze', deck); if (s !== seq || !deck) return; an = r; } if ($('#cuerpo')) { cuerpo(); if (tab === 'datos') herr(); else if (tab === 'buscar') marca(); } } catch (e) { aviso(e.message); }
  if (s === seq) gT = setTimeout(() => guardar().catch(e => aviso(e.message)), 700);
}
let saving = Promise.resolve();
function guardar(quiet) {
  clearTimeout(gT); const d = deck; if (!d || !dirty && d.file) return saving;
  dirty = false;
  return saving = saving.catch(() => {}).then(async () => {
    try { const r = await api('deck', d); d.file = r.file; if (d.name !== r.name) { d.name = r.name; if (deck === d && $('#nom')) $('#nom').value = r.name; } } catch (e) { dirty = true; throw e; }
    if (deck === d && !quiet && view.startsWith('mazo/')) { view = 'mazo/' + encodeURIComponent(d.file); history.replaceState(null, '', '#' + view); if ($('#del')) $('#del').hidden = false; const g = $('#gua'); if (g && !dirty) g.textContent = 'Guardado'; }
  });
}

// ---------- herramientas ----------
const F = {q: '', type: '', cmc: '', any: false};
function herr() {
  vista.querySelectorAll('[data-t]').forEach(b => b.setAttribute('aria-selected', b.dataset.t === tab)); const t = $('#tool'); $('.editor').classList.toggle('enlista', tab === 'lista');
  if (tab === 'lista') { t.innerHTML = ''; return; }
  if (tab === 'buscar') {
    const sinC = !deck.commander.length;
    t.innerHTML = `<div class="search"><input id="q" type="search" aria-label="Buscar carta" placeholder="Nombre o texto, en español o inglés" value="${esc(F.q)}"><div class="row"><select id="ty" aria-label="Tipo"><option value="">Cualquier tipo</option>${[['Creature', 'Criatura'], ['Instant', 'Instantáneo'], ['Sorcery', 'Conjuro'], ['Artifact', 'Artefacto'], ['Enchantment', 'Encantamiento'], ['Planeswalker', 'Planeswalker'], ['Land', 'Tierra'], ['Battle', 'Batalla']].map(([v, x]) => `<option value="${v}" ${F.type === v ? 'selected' : ''}>${x}</option>`).join('')}</select><select id="cm" aria-label="Coste"><option value="">Cualquier coste</option>${['0', '1', '2', '3', '4', '5', '6', '7+'].map(v => `<option ${F.cmc === v ? 'selected' : ''}>${v}</option>`).join('')}</select></div>
    <label class="chk"><input type="checkbox" id="an" ${F.any ? 'checked' : ''}><span>${sinC ? 'Ver también cartas que no pueden ser comandante' : 'Ver también cartas de otros colores'}</span></label></div><div id="res"></div>`;
    $('#q').oninput = e => { F.q = e.target.value; busca(180); }; $('#ty').onchange = e => { F.type = e.target.value; busca(); }; $('#cm').onchange = e => { F.cmc = e.target.value; busca(); }; $('#an').onchange = e => { F.any = e.target.checked; busca(); };
    lastKey = ''; busca();
  } else if (tab === 'datos') {
    const m = Math.max(1, ...an.curve);
    t.innerHTML = `<div class="stats"><h2>Curva de maná</h2><div class="curve">${an.curve.map((v, i) => `<div><i style="height:${v / m * 100}%"></i><b>${v}</b><span>${i === 7 ? '7+' : i}</span></div>`).join('')}</div>
    <h2>Colores</h2><table style="margin:6px 0 22px"><tr><th>Color</th><th>Símbolos en costes</th><th>Fuentes</th></tr>${[...(an.ci || '')].map(c => `<tr><td>${pips(c)} ${COL[c]}</td><td>${an.pips[c]}</td><td>${an.sources[c]}</td></tr>`).join('')}</table>
    <h2>Bracket ${an.bracket}</h2><p class="soft small">Orientativo: cuenta Game Changers y combos conocidos de dos cartas, no la intención del mazo.</p>
    <p>${an.gameChangers.length ? `<b>Game Changers (${an.gameChangers.length}):</b> ${esc(an.gameChangers.join(', '))}` : 'Sin Game Changers.'}</p>
    ${an.combos.length ? `<p><b>Combos de dos cartas (${an.combos.length}):</b></p><ul style="padding-left:20px;margin:0">${an.combos.slice(0, 20).map(c => `<li>${esc(c)}</li>`).join('')}</ul>` : '<p>Sin combos conocidos de dos cartas.</p>'}</div>`;
  } else {
    t.innerHTML = `<div class="stats"><div class="row"><button class="main" id="rob">${mano.length ? 'Otra mano' : 'Robar 7 cartas'}</button>${mano.length ? '<button id="una">Robar una más</button>' : ''}</div><div class="hand">${mano.map(n => `<div class="face" data-c="${esc(n)}"><div class="tx" style="padding:8px;font-size:12px"><b style="font-size:14px">${esc(n)}</b></div>${an.cards[n]?.set ? `<img alt="" src="${img(an.cards[n])}">` : ''}</div>`).join('')}</div></div>`;
    $('#rob').onclick = () => { const l = Object.entries(deck.main).flatMap(([n, q]) => Array(q).fill(n)); for (let i = l.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1)); [l[i], l[j]] = [l[j], l[i]]; } mano = l.slice(0, 7); mano.resto = l.slice(7); herr(); };
    if ($('#una')) $('#una').onclick = () => { const r = mano.resto; if (r.length) { mano.push(r.shift()); } herr(); };
  }
}
let bT, bS = 0, lastKey = '';
function busca(ms = 0) {
  clearTimeout(bT); bT = setTimeout(run(async () => {
    const p = new URLSearchParams({q: F.q, type: F.type, cmc: F.cmc}); const sinC = !deck.commander.length;
    if (sinC && !F.any) p.set('commander', '1'); if (!sinC && !F.any) p.set('ci', an.ci);
    const s = ++bS, l = await api('search?' + p); if (s !== bS || !$('#res')) return; lastKey = deck.commander.join();
    $('#res').innerHTML = l.map(c => `<div class="ln" data-c="${esc(c.name)}"><button class="nm" data-ver>${esc(c.name)}${c.gc ? ' <span class="gc" title="Game Changer">GC</span>' : ''}<small>${esc(c.es && c.es !== c.name ? c.es : c.type)}</small></button><span class="cost">${cost(c.cost)}</span><span class="act">${c.commander && deck.commander.length < 2 ? `<button data-a="cmd" title="Hacer comandante" aria-label="Hacer comandante a ${esc(c.name)}">★</button>` : ''}<button data-a="+" aria-label="Añadir ${esc(c.name)}">+</button></span></div>`).join('') + (l.length === 80 ? '<p class="soft small" style="padding:8px">Hay más resultados. Afina la búsqueda.</p>' : '') || '<p class="soft" style="padding:8px">Ninguna carta coincide.</p>'; marca();
  }), ms);
}
function marca() { if (lastKey !== deck.commander.join() && $('#res')) return herr(); $('#res')?.querySelectorAll('[data-c]').forEach(l => { const n = l.dataset.c, has = deck.main[n] || deck.commander.includes(n); l.querySelector('.nm').style.color = has ? 'var(--brass)' : ''; }); }

// ---------- carta ----------
const memo = {}; let cT; const oculta = () => { clearTimeout(cT); $('#carta').hidden = true; };
const carta = async n => memo[n] ||= await api('card?name=' + encodeURIComponent(n));
const cara = (c, back) => `<div class="face"><div class="tx"><b>${esc(c.es || c.name)}</b>${c.es && c.es !== c.name ? esc(c.name) : ''}<em>${esc(c.typeEs || c.type)}${c.pt ? ', ' + esc(c.pt) : ''}</em>${esc(c.textEs || c.text)}</div>${c.set ? `<img alt="${esc(c.name)}" src="${img(c, back)}">` : ''}</div>`;
if (matchMedia('(hover:hover)').matches) vista.addEventListener('mouseover', e => {
  const l = e.target.closest('[data-c]'); if (!l) return oculta(); if (l === $('#carta').de) return; clearTimeout(cT);
  cT = setTimeout(async () => { try { const c = await carta(l.dataset.c); if (!l.isConnected || !l.matches(':hover')) return; const k = $('#carta'), r = l.getBoundingClientRect(); k.innerHTML = cara(c); k.hidden = false; k.style.top = Math.max(8, Math.min(innerHeight - 400, r.top - 120)) + 'px'; k.style.left = (r.right + 292 < innerWidth ? r.right + 10 : Math.max(8, r.left - 292)) + 'px'; } catch { } }, 220);
});
vista.addEventListener('mouseleave', oculta); vista.addEventListener('scroll', oculta, true);
async function ficha(n) {
  oculta(); const c = await carta(n);
  dialogo(`<div class="fichag"><div>${cara(c)}${c.double ? `<div style="margin-top:10px">${cara(c, true)}</div>` : ''}</div><div><h2>${esc(c.name)}</h2><p class="soft">${esc(c.es)}</p><p>${cost(c.cost)} ${esc(c.type)}${c.pt ? ', ' + esc(c.pt) : ''}</p><p style="white-space:pre-wrap">${esc(c.text)}</p>${c.gc ? '<p class="gc">Game Changer</p>' : ''}${c.banned ? '<p class="err">Baneada en Commander</p>' : ''}<p class="soft small">${esc(c.setName)}</p></div></div><div class="row end"><button data-d="cerrar">Cerrar</button></div>`);
}

// ---------- exportar ----------
function exportar() {
  const L = o => Object.entries(o).map(([n, q]) => `${q} ${n}`), C = deck.commander.map(n => `1 ${n}`), mt = s => s.replaceAll(' // ', '/'), side = L(deck.side);
  const f = {
    mox: ['Moxfield, Archidekt y otras webs', [...C, ...L(deck.main), ...(side.length ? ['', 'SIDEBOARD:', ...side] : [])].join('\n')],
    arena: ['Arena', ['Commander', ...C, '', 'Deck', ...L(deck.main), ...(side.length ? ['', 'Sideboard', ...side] : [])].join('\n')],
    mtgo: ['MTGO', [...L(deck.main).map(mt), '', ...C.map(mt)].join('\n')]};
  dialogo(`<h2>Exportar mazo</h2><label for="fo">Formato</label><select id="fo">${Object.entries(f).map(([k, v]) => `<option value="${k}">${v[0]}</option>`).join('')}</select><textarea id="ex" rows="13" readonly aria-label="Lista" style="margin-top:12px"></textarea><p class="soft small" id="ayu" style="margin-top:8px"></p><div class="row end"><button data-d="cerrar">Cerrar</button><button data-d="txt">${M ? 'Compartir' : 'Descargar .txt'}</button><button class="main" data-d="cop">Copiar</button></div>`, {
    cop: () => copiar($('#ex').value, 'Lista copiada.'),
    txt: () => { if (M) return M.comparte($('#ex').value, deck.name); const a = document.createElement('a'); a.href = URL.createObjectURL(new Blob([$('#ex').value], {type: 'text/plain'})); a.download = deck.name + '.txt'; a.click(); URL.revokeObjectURL(a.href); }});
  const p = () => { const k = $('#fo').value; $('#ex').value = f[k][1]; $('#ayu').textContent = k === 'mtgo' ? 'El comandante va en el banquillo, como pide MTGO.' : k === 'mox' ? 'El comandante es la primera línea. Si la web no lo detecta, márcalo allí.' : ''; }; $('#fo').onchange = p; p();
}

// ---------- amigos ----------
/* Cada uno tiene un enlace fijo. Con él guardado, aquí se ve si su mesa está abierta y se entra con un botón */
let amigos = [], amT, sentar = null;
const estadoAmigo = a => a.estado === 'abierta' ? a.sillas.length >= a.plazas ? 'Mesa llena' : 'Mesa abierta' : a.estado === 'jugando' ? 'Partida en marcha' : a.estado === 'cambio' ? 'Ha cambiado su enlace. Pídeselo otra vez' : a.estado === 'nada' ? 'Sin mesa abierta' : 'Mirando…';
function pintaAmigos() {
  const c = amigos.filter(a => a.estado === 'abierta' && a.sillas.length < a.plazas).length, n = $('nav a[href="#jugar"]'); n.toggleAttribute('data-hay', c > 0); n.title = c ? 'Hay mesas abiertas' : '';
  const s = $('#amigos'); if (!s || s.querySelector('button.espera')) return; const yo = ($('#pn')?.value || '').trim().toLowerCase();
  const orden = {abierta: 0, jugando: 1}, h = `<h2>Amigos</h2>${amigos.length ? `<ul class="amigos">${[...amigos].sort((a, b) => (orden[a.estado] ?? 2) - (orden[b.estado] ?? 2) || a.nombre.localeCompare(b.nombre, 'es')).map(a => {
    const dentro = yo && a.sillas.some(x => x.toLowerCase() === yo), puede = a.estado === 'abierta' && a.sillas.length < a.plazas || dentro;
    return `<li class="${a.estado}"><div class="grow"><b>${esc(a.nombre)}</b><div class="soft small">${estadoAmigo(a)}${a.sillas.length ? ` · ${a.sillas.map(esc).join(', ')}` : ''}</div></div>${puede ? `<button class="main" data-entra="${esc(a.codigo)}">${dentro ? 'Volver' : 'Entrar'}</button>` : ''}${a.grupo ? '' : `<button data-edita="${esc(a.codigo)}" aria-label="Editar a ${esc(a.nombre)}">Editar</button>`}</li>`; }).join('')}</ul>` : Cuenta.dentro ? `<p class="soft">Todavía no hay nadie más en el grupo.${Cuenta.admin ? ' Crea una invitación en Ajustes y pásala.' : ''}</p>` : `<p class="soft">Guarda a quien crea las mesas y no hará falta que os paséis el enlace cada vez. Se guarda solo al unirte a su mesa, o puedes añadirlo con su enlace.</p>`}<div class="row"><button data-nuevo>Añadir amigo</button>${st.miCodigo ? '<button data-mio>Copiar mi enlace</button>' : ''}</div>`;
  if (s.dataset.h === h) return; const f = document.activeElement, k = s.contains(f) && [...f.attributes].find(x => x.name.startsWith('data-')); s.innerHTML = h; s.dataset.h = h; if (k) s.querySelector(`[${k.name}="${CSS.escape(k.value)}"]`)?.focus();
  s.onclick = run(async e => {
    const b = e.target.closest('button'); if (!b) return; const d = b.dataset; if ('nuevo' in d) return editaAmigo(); if (d.edita) return editaAmigo(amigos.find(a => a.codigo === d.edita)); if ('mio' in d) return miEnlace();
    if (d.entra) { b.classList.add('espera'); try { await sentar(d.entra, b); } finally { b.classList.remove('espera'); miraAmigos(); } }
  });
}
function editaAmigo(a) {
  dialogo(`<h2>${a ? 'Editar amigo' : 'Añadir amigo'}</h2><label for="an">Nombre</label><input id="an" maxlength="24" autocomplete="off" value="${esc(a?.nombre || '')}" placeholder="Marta"><label for="ae" style="margin-top:12px">Su enlace</label><input id="ae" inputmode="url" autocapitalize="off" autocomplete="off" spellcheck="false" value="${esc(a?.enlace || '')}" placeholder="https://mesa.cuartasilla.workers.dev/AB12CD34/"><p class="soft small" style="margin-top:8px">Lo encuentra en su ordenador, en Jugar, con «Copiar mi enlace». Es siempre el mismo.</p><div class="row end">${a ? '<button data-d="quita">Quitar</button>' : ''}<button data-d="cerrar">Cancelar</button><button class="main" data-d="ok">Guardar</button></div>`, {
    ok: async (d, b) => { if (!$('#ae').value.trim()) { $('#ae').focus(); throw new Error('Pega su enlace.'); } if (!$('#an').value.trim()) { $('#an').focus(); throw new Error('Escribe su nombre.'); } b.disabled = true; try { amigos = await api('amigo', {nombre: $('#an').value, enlace: $('#ae').value, codigo: a?.codigo || ''}); } finally { b.disabled = false; } d.close(); pintaAmigos(); aviso(a ? 'Guardado.' : 'Amigo guardado.'); },
    quita: async d => { amigos = await api('quitaamigo', {codigo: a.codigo}); d.close(); pintaAmigos(); }});
}
async function miEnlace() {
  if (st.puente?.enlace) return copiar(st.puente.enlace, 'Enlace copiado. Pásalo una vez: es siempre el mismo y funciona desde cualquier sitio.');
  const n = await api('net'), l = n.addresses.map(a => ({...a, u: `http://${a.ip}:${n.port}/?c=${st.miCodigo}`})), t = 'Enlace copiado. Pásalo una vez: es siempre el mismo.';
  if (!l.length) throw new Error('Este ordenador no está conectado a ninguna red.'); if (l[0].kind === 'vpn' || l.length === 1 && l[0].kind !== 'vpn') { await copiar(l[0].u, l[0].kind === 'vpn' ? t : 'Enlace copiado. Sin Tailscale solo sirve en tu misma wifi.'); return; }
  dialogo(`<h2>Mi enlace</h2><p>Tu ordenador está en varias redes y ninguna es de Tailscale. Copia el de la red que compartís.</p><ul class="addr">${l.map(a => `<li><div class="grow"><code>${esc(a.ip)}</code></div><button data-d="c" data-u="${esc(a.u)}">Copiar</button></li>`).join('')}</ul><div class="row end"><button data-d="cerrar">Cerrar</button></div>`, {c: async (d, b) => { await copiar(b.dataset.u, t); d.close(); }});
}
/* Los del grupo salen solos. Si alguno también está guardado a mano, cuenta una vez, y mejor por donde se llegue directamente */
function junta(l, g) { const clave = a => a.nombre.toLowerCase(), viva = a => a.estado === 'abierta' || a.estado === 'jugando', mano = new Map(l.map(a => [a.codigo, a])), r = g.map(a => { const m = a.codigo && mano.get(a.codigo); if (m) mano.delete(a.codigo); return m && viva(m) ? {...m, nombre: a.nombre, grupo: false} : {...a, codigo: a.codigo || '@' + a.nombre}; }), hay = new Set(g.map(clave)); return [...r, ...[...mano.values()].filter(a => viva(a) || !hay.has(clave(a)))]; }
async function miraAmigos() {
  clearTimeout(amT); amT = setTimeout(miraAmigos, 60000); const aqui = () => view.startsWith('jugar');
  if (st.cards && !document.hidden && !M?.ocupado()) try {
    const antes = Object.fromEntries(amigos.map(a => [a.codigo, a.estado])), l = junta(await api('amigos?mira=1'), await Cuenta.gente()), abren = l.filter(a => a.estado === 'abierta' && antes[a.codigo] !== 'abierta'); amigos = l; pintaAmigos();
    if (abren.length && !aqui()) aviso(abren.length > 1 ? `${abren.map(a => a.nombre).join(' y ')} tienen la mesa abierta. Están en Jugar.` : `${abren[0].nombre} tiene la mesa abierta. Está en Jugar.`);
  } catch { /* sin launcher ya avisa el estado */ }
  clearTimeout(amT); amT = setTimeout(miraAmigos, aqui() ? 7000 : 25000);
}
document.addEventListener('visibilitychange', () => { if (!document.hidden) miraAmigos(); });

const estadoPuente = () => st.puente.conectado ? 'Funciona desde cualquier sitio, sin instalar nada' : st.puente.error || 'Conectando con el puente…';
// ---------- jugar ----------
async function jugar() {
  const pre = decodeURIComponent(view.split('/').slice(1).join('/')), l = (await api('decks')), n = await api('net'); st = await api('status');
  const LAN = {vpn: 'Red privada (Tailscale, ZeroTier…)', lan: 'Misma casa o wifi'}, link = ip => `http://${ip}:${n.port}/?c=${st.codigo}`;
  vista.innerHTML = `<div class="page"><h1>Jugar</h1><div class="deckpick"><div><label for="pn">Tu nombre en la mesa</label><input id="pn" maxlength="24" value="${esc(st.player)}" placeholder="Alex"></div><div><label for="pd">Mazo</label><select id="pd">${l.length ? '' : '<option value="">No tienes mazos</option>'}${l.map(d => `<option value="${esc(d.file)}" ${d.file === (pre || elegido) ? 'selected' : ''}>${esc(d.name)}${d.legal ? '' : ' (por revisar)'}</option>`).join('')}</select></div></div>
  ${l.length ? '' : '<p class="nota">Para jugar necesitas un mazo. <button class="main" id="impj">Importar mazo</button></p>'}
  <div class="table4"><section><h2>${st.practicaMovil ? 'Mesa de práctica para el móvil' : st.mesa ? 'Tu mesa está abierta' : 'Jugar con amigos'}</h2>
  ${st.mesa ? `${st.practicaMovil ? '<p>Abre este enlace en el móvil, o pégalo en la app. Al entrar con tu mazo, la partida empieza sola.</p>' : '<p>Si cerraste la pestaña a medias, pulsa «Entrar en mi mesa» y sigues donde estabas.</p><p class="soft">Quien ya te tenga guardado en Amigos la ve abierta y entra con un botón. A los demás pásales el enlace que os sirva: es siempre el mismo y también vale en el navegador.</p>'}${st.puente?.enlace && !st.practicaMovil ? `<ul class="addr"><li><div class="grow"><code>${esc(st.puente.enlace.replace(/^https?:\/\//, ''))}</code><div class="soft small" id="pue">${estadoPuente()}</div></div><button class="main" id="cpue">Copiar enlace</button></li></ul><details class="unir"><summary>Otros enlaces, por si el puente falla</summary>` : ''}<ul class="addr">${n.addresses.map(a => `<li><div class="grow"><code>${esc(a.ip)}</code><div class="soft small">${LAN[a.kind]}</div></div><button data-ip="${esc(a.ip)}">Copiar enlace</button></li>`).join('')}<li><div class="grow"><code id="pub">${pubIp ? esc(pubIp) : 'Internet'}</code><div class="soft small">Tienes que abrir el puerto ${n.port} en el router</div></div><button id="bpub">${pubIp ? 'Copiar enlace' : 'Ver mi IP pública'}</button></li></ul>${st.puente?.enlace && !st.practicaMovil ? '</details>' : ''}
  ${st.puente?.enlace && !st.practicaMovil || n.addresses.some(a => a.kind === 'vpn') ? '' : '<p class="small">Para jugar desde casas distintas sin tocar el router, podéis entrar con vuestra cuenta en <a href="#ajustes">Ajustes</a> o instalar todos <a href="https://tailscale.com/download" target="_blank" rel="noopener">Tailscale</a> y uniros a la misma red.</p>'}
  <div class="row">${st.practicaMovil ? '' : '<button class="main" id="host">Entrar en mi mesa</button>'}<button id="cerr">Cerrar la mesa</button></div>`
  : `<p class="soft">La partida corre en tu ordenador y tus amigos la ven abierta en su lista. De dos a seis jugadores, y puedes completar con rivales automáticos.</p><button class="main grande" id="host">Crear mesa</button><p class="soft small" style="margin-top:12px">Déjalo encendido y con el launcher abierto mientras jugáis. Necesita unos 3 GB de memoria.</p>`}
  ${Cuenta.invita()}<div id="amigos" class="zona"></div>
  <details class="unir" ${amigos.length || st.mesa ? '' : 'open'}><summary>Unirse con un enlace</summary><p class="soft">Pega el que te han pasado. Su mesa queda guardada en Amigos.</p><label for="ad">Enlace</label><input id="ad" value="${esc(st.lastHost)}" placeholder="https://mesa.cuartasilla.workers.dev/AB12CD34/"><div class="row" style="margin-top:12px"><button id="join">Unirme</button></div></details></section>
  <section>${st.mesa ? '<h2>Mientras tanto</h2><p class="soft">Podéis entrar cuando queráis: la partida no empieza hasta que todos estéis listos y pulses «Empezar».</p>' : `<h2>Practicar contra bots</h2><p class="soft">Empieza sola y no necesita conexión. Sin internet solo faltan las imágenes de cartas que no se hayan bajado antes.</p><label for="riv">Rivales automáticos</label><select id="riv"><option>1</option><option>2</option><option selected>3</option></select><div class="row" style="margin-top:12px"><button id="pra">Jugar aquí</button><button id="pram">Jugar desde el móvil</button></div>`}</section></div></div>`;
  if ($('#impj')) $('#impj').onclick = importar; if (pre) elige(pre);
  vista.querySelectorAll('[data-ip]').forEach(b => b.onclick = () => copiar(link(b.dataset.ip), 'Enlace copiado.'));
  if ($('#pue') && !st.puente.conectado) { const el = $('#pue'), mira = async () => { if (!el.isConnected) return; try { st.puente = (await api('status')).puente; el.textContent = estadoPuente(); } catch { } if (!st.puente.conectado) setTimeout(mira, 2500); }; setTimeout(mira, 1200); }
  if ($('#cpue')) $('#cpue').onclick = () => copiar(st.puente.enlace, 'Enlace copiado.');
  if ($('#bpub')) $('#bpub').onclick = run(async () => { if (pubIp) return copiar(link(pubIp), 'Enlace copiado.'); pubIp = (await api('publicip')).ip; $('#pub').textContent = pubIp; $('#bpub').textContent = 'Copiar enlace'; });
  $('#pd').onchange = e => elige(e.target.value); $('#pn').onchange = run(async e => { await api('settings', {player: e.target.value}); });
  const hayOtra = f => dialogo('<h2>Hay otra mesa abierta de antes</h2><p>La dejó en marcha otro launcher. Si la cierras, la partida que hubiera en ella se pierde.</p><div class="row end"><button data-d="cerrar">Dejarla abierta</button><button class="main" data-d="ok">Cerrarla y crear una nueva</button></div>', {ok: async d => { d.close(); await f(); }});
  const entra = (op, x) => run(async e => {
    if (!$('#pn').value.trim()) { $('#pn').focus(); throw new Error('Escribe tu nombre: sirve para recuperar tu sitio si te desconectas.'); } if (!$('#pd').value) throw new Error('Elige un mazo. Puedes importarlo desde Mazos.');
    const b = e.target, t = b.textContent, w = window.open('about:blank', '_blank'); b.disabled = true; b.textContent = 'Abriendo la mesa…';
    try { await api('settings', {player: $('#pn').value}); const r = await api(op, {file: $('#pd').value, ...x()}); if (w) w.location = r.url; else location = r.url; await jugar(); } catch (err) { w?.close(); b.disabled = false; b.textContent = t; if (!err.ocupada) throw err;
      hayOtra(() => entra(op, () => ({...x(), forzar: true}))({target: b})); }
  });
  if ($('#pra')) { $('#pra').onclick = entra('practica', () => ({rivales: +$('#riv').value})); const m = forzar => run(async () => { const b = $('#pram'); b.disabled = true; try { await api('practica', {movil: true, rivales: +$('#riv').value, forzar}); await jugar(); } catch (e) { b.disabled = false; if (!e.ocupada) throw e; hayOtra(() => m(true)()); } }); $('#pram').onclick = m(false); }
  if ($('#host')) $('#host').onclick = entra('mesa', () => ({})); $('#join').onclick = entra('unirse', () => ({enlace: $('#ad').value}));
  sentar = (c, b) => { const g = amigos.find(a => a.grupo && a.codigo === c); return entra('unirse', () => g ? {enlace: g.enlace, grupo: true} : {amigo: c})({target: b}); }; pintaAmigos(); miraAmigos();
  if ($('#cerr')) $('#cerr').onclick = () => dialogo('<h2>¿Cerrar la mesa?</h2><p>Si hay una partida en marcha, se termina para todos.</p><div class="row end"><button data-d="cerrar">Cancelar</button><button class="main" data-d="ok">Cerrar la mesa</button></div>', {ok: async d => { await api('cerrarmesa', {}); d.close(); await jugar(); }});
}
let elegido = (() => { try { return localStorage.getItem('mazo') || ''; } catch { return ''; } })(); const elige = f => { elegido = f; try { localStorage.setItem('mazo', f); } catch { } };

// ---------- ajustes ----------
function ajustes() {
  vista.innerHTML = `<div class="page">${novedad()}<h1>Ajustes</h1>${Cuenta.bloque()}
  <section class="set"><h2>Actualizaciones</h2><div>${bloqueVersion()}</div></section>
  <section class="set"><h2>Forge</h2><div><p>${st.installed ? `Versión ${esc(st.forgeVersion)}, con ${Number(st.cards).toLocaleString('es')} cartas.<br><span class="soft small">${esc(st.forgeDir)}</span>` : 'No está instalado.'}</p>${st.error ? `<p class="err">${esc(st.error)}</p>` : ''}${st.installed && st.forgeVersion !== st.probada ? `<p class="err">Las mesas necesitan la versión ${esc(st.probada)}.</p>` : ''}<div class="row">${st.forgeVersion === st.probada ? '' : `<button id="upd">Instalar Forge ${esc(st.probada)}</button>`}<button id="dir">Cambiar carpeta</button></div></div></section>
  <section class="set"><h2>Baneadas y Game Changers</h2><div><p>Listas del ${esc(st.rulesDate ? new Date(st.rulesDate + 'T12:00').toLocaleDateString('es', {day: 'numeric', month: 'long', year: 'numeric'}) : '—')}.<br><span class="soft small">${esc(st.rulesOrigin || '')}</span></p><p>En la partida cuenta la lista de quien crea la mesa.</p><button id="reg" ${st.cards ? '' : 'disabled'}>Actualizar desde Scryfall</button></div></section>
  <section class="set"><h2>Tu enlace</h2><div><p>Es el que abre tus mesas y no cambia nunca. Si lo cambias, quien lo tenga guardado dejará de verlas hasta que le pases el nuevo.</p><button id="ncod">Cambiar mi enlace</button></div></section>
  <section class="set"><h2>Tus mesas en internet</h2><div>${st.puente.enlace ? `<p>Tus amigos entran con tu enlace desde cualquier sitio, sin instalar nada. Pasa por <b>${esc(st.puente.url.replace(/^https?:\/\//, ''))}</b>; la partida sigue en este ordenador.</p><button id="pue0">Dejar de usarlo</button>` : st.puente.apagado ? '<p>Tus mesas solo se ven en tu red o por Tailscale.</p><button id="pueS">Abrirlas también en internet</button>' : '<p>Entra con tu cuenta y tus amigos podrán unirse a tus mesas desde cualquier sitio, sin Tailscale ni abrir puertos.</p>'}
  <details class="unir"><summary>Usar otro puente</summary><p class="soft">Solo si tu grupo ha montado el suyo.</p><label for="pud">Dirección</label><input id="pud" autocomplete="off" autocapitalize="off" spellcheck="false" placeholder="https://mesa.algo.workers.dev"><div class="row" style="margin-top:12px"><button id="pue1">Conectar</button><button id="pcl">Copiar mi clave</button></div></details></div></section>
  <section class="set"><h2>Cerrar</h2><div><p>El launcher sigue funcionando aunque cierres esta pestaña.</p><button id="fin">Cerrar Cuarta Silla</button></div></section>
  <p class="soft small" style="margin-top:20px">Cuarta Silla ${esc(st.version)}. Proyecto personal sin relación con Wizards of the Coast. Imágenes de cartas: Scryfall. Motor de reglas: Forge (GPL-3.0).</p></div>`;
  $('#dir').onclick = carpeta;
  if ($('#pue1')) { $('#pue1').onclick = run(async e => { if (!$('#pud').value.trim()) { $('#pud').focus(); throw new Error('Pega la dirección del puente.'); } const b = e.target; b.disabled = true; try { st = await api('puente', {direccion: $('#pud').value}); } finally { b.disabled = false; } ajustes(); aviso('Puente conectado. Tu enlace nuevo está en Jugar.'); }); $('#pcl').onclick = run(async () => copiar((await api('clavepuente', {})).clave, 'Clave copiada. Va en el secreto PUENTE de ese puente.')); }
  if ($('#pue0')) $('#pue0').onclick = run(async () => { st = await api('puente', {direccion: ''}); ajustes(); aviso('Tus mesas ya no se abren en internet.'); }); if ($('#pueS')) $('#pueS').onclick = run(async () => { st = await api('puente', {usar: true}); ajustes(); aviso('Tus mesas vuelven a estar en internet.'); });
  $('#ncod').onclick = () => dialogo('<h2>¿Cambiar tu enlace?</h2><p>Tus amigos tendrán que guardar el nuevo.</p><div class="row end"><button data-d="cerrar">Cancelar</button><button class="main" data-d="ok">Cambiarlo</button></div>', {ok: async d => { d.close(); st = await api('nuevocodigo', {}); aviso('Enlace cambiado. Cópialo en Jugar y pásalo de nuevo.'); }});
  if ($('#upd')) $('#upd').onclick = instalar;
  $('#reg').onclick = run(async e => { e.target.disabled = true; try { st = await api('rules', {}); ajustes(); aviso('Listas actualizadas.'); } finally { e.target.disabled = false; } });
  $('#fin').onclick = run(async () => { await api('quit', {}); clearTimeout(timer); document.body.innerHTML = '<p style="padding:40px;font-size:20px">Cuarta Silla se ha cerrado. Ya puedes cerrar esta pestaña.</p>'; });
}
estado().then(() => { if (!view) ruta(true); setTimeout(miraAmigos, 2500); });

/** Botón Atrás de Android: true si había algo que cerrar o a dónde volver. */
function atras() { const d = $('#dialogo'); if (d.open) { d.close(); return true; } if (view && view !== 'mazos') { location.hash = 'mazos'; return true; } return false; }
Cuenta.arranca();
