'use strict';
const $ = (s, e = document) => e.querySelector(s), raiz = $('#raiz');
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[c]));
const COL = {W: 'Blanco', U: 'Azul', B: 'Negro', R: 'Rojo', G: 'Verde', C: 'Incoloro'};
const FASES = [['UPKEEP', 'Manten.'], ['DRAW', 'Robar'], ['MAIN1', 'Principal'], ['COMBAT_BEGIN', 'Combate'], ['COMBAT_DECLARE_ATTACKERS', 'Ataque'], ['COMBAT_DECLARE_BLOCKERS', 'Bloqueo'], ['COMBAT_DAMAGE', 'Daño'], ['COMBAT_END', 'Fin comb.'], ['MAIN2', 'Principal 2'], ['END_OF_TURN', 'Final']];
const LARGO = {UPKEEP: 'Mantenimiento', DRAW: 'Robar', MAIN1: 'Principal, antes del combate', COMBAT_BEGIN: 'Inicio del combate', COMBAT_DECLARE_ATTACKERS: 'Después de atacar', COMBAT_DECLARE_BLOCKERS: 'Después de bloquear', COMBAT_DAMAGE: 'Daño de combate', COMBAT_END: 'Fin del combate', MAIN2: 'Principal, tras el combate', END_OF_TURN: 'Paso final'};
const guarda = {get: k => { try { return sessionStorage.getItem(k) || localStorage.getItem(k) || ''; } catch { return ''; } }, set: (k, v) => { try { sessionStorage.setItem(k, v); localStorage.setItem(k, v); } catch { } }};
/* Pantalla de teléfono: se ve un rival cada vez y el registro va aparte */
const chico = () => matchMedia('(max-width:900px),(max-height:500px)').matches, tactil = !matchMedia('(hover:hover)').matches;
let rsel = 0, deAnt = 0;
let F = '', S = null, P = null, modo = '', pregId = '', eleccion = [], minim = false, vistos = 0, avisos = [], ver = 0, zona = null;
const h = new URLSearchParams(location.hash.slice(1)), q = new URLSearchParams(location.search);
if (h.get('f')) { guarda.set('ficha', h.get('f')); history.replaceState(null, '', location.pathname + location.search); } F = guarda.get('ficha');

async function api(op, body) {
  const r = await fetch('/api/' + op, body === undefined ? {headers: {'X-Ficha': F}} : {method: 'POST', headers: {'X-Ficha': F, 'Content-Type': 'application/json'}, body: JSON.stringify(body)});
  const j = await r.json(); if (!r.ok) { const e = new Error(j.error || 'Algo ha fallado.'); e.c = r.status; throw e; } return j;
}
let avT; function aviso(t) { const a = $('#aviso'); a.textContent = t; a.classList.add('on'); clearTimeout(avT); avT = setTimeout(() => a.classList.remove('on'), Math.max(2400, t.length * 60)); }
const hacer = (tipo, x = {}) => api('accion', {tipo, ...x}).catch(e => aviso(e.message));
/** Texto del motor: quita los números internos de carta y dibuja los símbolos de maná. */
const limpio = s => String(s ?? '').replace(/<br\s*\/?>/gi, '\n').replace(/<(?!\/?span\b)\/?[a-z][^>]*>/gi, '').replace(/&nbsp;/g, ' ').replace(/ \(\d+\)/g, '').replace(/^(.+)'s Commander$/m, 'Comandante de $1').replace(/^Lanzado desde la zona de comandante 1 veces$/m, 'Lanzado 1 vez desde la zona de mando').replace(/^Lanzado desde la zona de comandante (\d+) veces$/m, 'Lanzado $1 veces desde la zona de mando');
/* Forge atenúa con <span> las habilidades que ahora no están activas */
const txt = s => esc(limpio(s)).replace(/&lt;span\b.*?&gt;/g, '<span class="inac">').replace(/&lt;\/span&gt;/g, '</span>').replace(/\{([WUBRGCXSTQ0-9/P]{1,4})\}/g, (_, t) => cost(t.replace('/', '')));
const plano = s => limpio(s).replace(/<[^>]*>/g, '');
const pips = s => `<span class="pips">${(s ? [...s] : ['C']).map(c => `<i class="pip" title="${COL[c]}" style="background:var(--${c})"></i>`).join('')}</span>`;
const cost = c => '<span class="pips">' + String(c || '').split(' ').filter(Boolean).map(t => { if (t === '//') return '<span>/</span>'; const cs = [...t].filter(x => 'WUBRG'.includes(x)); return `<i class="pip" style="font-style:normal;background:${cs.length > 1 ? `linear-gradient(135deg,var(--${cs[0]}) 50%,var(--${cs[1]}) 50%)` : `var(--${cs[0] || 'C'})`}">${esc(cs.length > 1 ? '' : t)}</i>`; }).join('') + '</span>';
const img = c => c.set ? `/img?f=${F}&set=${encodeURIComponent(c.set)}&num=${encodeURIComponent(c.num)}${c.back ? '&back=1' : ''}` : '';
/* Una imagen que falla se deja oculta (debajo está el texto) y se vuelve a pedir unas cuantas veces */
const mal = new Set(), veces = {}; document.addEventListener('error', e => { const i = e.target; if (i.tagName !== 'IMG') return; const s = i.getAttribute('src').replace(/&r=\d+$/, ''), n = veces[s] = (veces[s] || 0) + 1; i.style.visibility = 'hidden'; if (n > 7) { mal.add(s); i.remove(); return; } setTimeout(() => { if (i.isConnected) i.src = s + '&r=' + n; }, Math.min(15000, 1500 * n)); }, true);
document.addEventListener('load', e => { if (e.target.tagName === 'IMG') { e.target.style.visibility = ''; delete veces[e.target.getAttribute('src').replace(/&r=\d+$/, '')]; } }, true);
function dialogo(html, on = {}) { const d = $('#dialogo'); d.innerHTML = html; d.onclick = async e => { const b = e.target.closest('[data-d]'); if (!b) return; if (b.dataset.d === 'cerrar') return d.close(); try { await on[b.dataset.d](d, b); } catch (x) { aviso(x.message); } }; d.onclose = () => { zona = null; }; if (!d.open) d.showModal(); return d; }

// ---------- conexión ----------
async function bucle() {
  let falla = 0;
  while (F) {
    try {
      const s = await api('estado?v=' + ver); if (falla) { aviso('Conexión recuperada.'); falla = 0; } ver = s.v; if (s.igual) continue; S = s; P = s.partida || null; pinta();
    } catch (e) {
      if (e.c === 401) { F = ''; guarda.set('ficha', ''); break; }
      if (++falla === 2) aviso('Sin conexión con la mesa. Reintentando…'); ver = 0; await new Promise(r => setTimeout(r, Math.min(4000, 500 * falla)));
    }
  } entrada();
}
function entrada() {
  modo = 'entrada'; raiz.innerHTML = `<div class="sala"><h1>Mesa de Commander</h1><p class="soft" style="font-size:19px;max-width:32em">Las reglas las lleva el ordenador. Tú solo necesitas este navegador y un mazo.</p>
  <form><div><label for="en">Tu nombre</label><input id="en" required maxlength="24" autocomplete="nickname" value="${esc(guarda.get('nombre'))}"></div><div><label for="ec">Código de la mesa</label><input id="ec" required autocomplete="off" value="${esc(q.get('c') || '')}"></div><button class="main">Sentarme a la mesa</button><p class="soft small">Si se te ha cortado, entra con el mismo nombre y recuperas tu sitio.</p></form></div>`;
  $('form').onsubmit = async e => { e.preventDefault(); try { const r = await api('entrar', {nombre: $('#en').value, codigo: $('#ec').value}); guarda.set('nombre', $('#en').value); F = r.ficha; guarda.set('ficha', F); ver = 0; bucle(); } catch (x) { aviso(x.message); } };
}
function pinta() { if (S.enPartida && P) tablero(); else sala(); }

// ---------- sala ----------
let abierta = false;
function sala() {
  if ($('.preg')) $('.preg').remove(); if ($('.avisos')) $('.avisos').remove(); vistos = 0; avisos = [];
  const yo = S.sillas.find(s => s.id === S.yo), txt = $('#lm')?.value, foco = document.activeElement?.id; if (modo !== 'sala') { modo = 'sala'; abierta = !yo.mazo; }
  const listos = S.sillas.length > 1 && S.sillas.every(s => s.listo);
  raiz.innerHTML = `<div class="sala"><h1>Sala de espera</h1><p class="soft">Código de la mesa: <b style="color:var(--ink);font-size:20px;letter-spacing:.06em">${esc(S.codigo)}</b></p>
  ${S.averia ? `<p class="err">${esc(S.averia)}</p>` : ''}${S.motor ? `<p>${esc(S.motor)}. Tarda alrededor de medio minuto.</p>` : ''}
  <ul class="sillas">${S.sillas.map(s => `<li><span class="mini">${s.set && !mal.has(img(s)) ? `<img alt="" src="${img(s)}">` : ''}</span><div><b>${esc(s.n)}</b>${s.anfitrion ? ' <span class="soft small">crea la mesa</span>' : ''}<div class="soft">${s.cmd ? `${esc(s.cmd.join(' y ') || 'Sin comandante')} ${pips(s.ci)} <span class="small">Bracket aprox. ${esc(s.bracket)}</span>` : 'Eligiendo mazo'}</div></div><span class="${s.listo ? 'ok' : 'soft'}">${!s.aqui ? 'Desconectado' : s.listo ? 'Listo' : 'Preparándose'}</span>${S.anfitrion && s.id !== S.yo ? `<button class="plain" data-echar="${s.id}">Quitar</button>` : '<span></span>'}</li>`).join('')}</ul>
  <div class="row">${yo.mazo ? `<button class="${yo.listo ? '' : 'main'}" id="li" ${yo.legal ? '' : 'disabled'}>${yo.listo ? 'No estoy listo' : 'Estoy listo'}</button>` : ''}${S.anfitrion ? `<button id="ia" ${S.motor || S.sillas.length > 5 ? 'disabled' : ''}>Añadir rival automático</button><button class="${listos ? 'main' : ''}" id="em" ${listos && !S.motor ? '' : 'disabled'}>Empezar partida</button>` : `<span class="soft">${listos ? 'Todos listos. Falta que empiece quien ha creado la mesa.' : ''}</span>`}</div>
  <div class="dos"><section><h2>Tu mazo</h2>${yo.mazo ? `<p>${esc(yo.mazo)}</p>${(yo.pegas || []).map(i => `<p class="${i.level === 'error' ? 'err' : 'soft'}">${esc(i.text)}${i.cards.length ? ': ' + esc(i.cards.join(', ')) : ''}</p>`).join('')}${(yo.sin || []).map(u => `<p class="err">No reconozco «${esc(u.name)}».</p>`).join('')}` : ''}
  ${abierta ? `<label for="lm">Pega aquí la lista</label><textarea id="lm" rows="9" placeholder="Commander&#10;1 Atraxa, Praetors' Voice&#10;&#10;Deck&#10;1 Sol Ring&#10;…"></textarea><p class="soft small">Sirve lo que copias con Export en Moxfield, Archidekt, TappedOut, MTGO o Arena.</p><button id="us">Usar este mazo</button>` : '<button id="ca">Cambiar de mazo</button>'}</section>
  <section><h2>Charla</h2><div class="log" id="ch" style="height:190px;padding:8px 0">${S.charla.map(m => `<p><b>${esc(m.n)}:</b> ${esc(m.t)}</p>`).join('')}</div><form id="fc" class="row" style="margin:0;display:flex;flex-wrap:nowrap;max-width:none"><input id="ct" maxlength="300" aria-label="Mensaje" autocomplete="off"><button>Enviar</button></form></section></div></div>`;
  if ($('#lm') && txt) $('#lm').value = txt; if (foco && $('#' + foco)) $('#' + foco).focus(); $('#ch').scrollTop = 1e6;
  if ($('#li')) $('#li').onclick = () => hacer('listo', {on: !yo.listo}); if ($('#ia')) $('#ia').onclick = () => hacer('ia'); if ($('#em')) $('#em').onclick = () => hacer('empezar');
  if ($('#ca')) $('#ca').onclick = () => { abierta = true; sala(); }; if ($('#us')) $('#us').onclick = async () => { try { await api('accion', {tipo: 'mazo', lista: $('#lm').value}); $('#lm').value = ''; abierta = false; if (S) sala(); } catch (e) { aviso(e.message); } };
  raiz.querySelectorAll('[data-echar]').forEach(b => b.onclick = () => hacer('echar', {id: +b.dataset.echar})); charlar();
}
let borrador = ''; function charlar() { const f = $('#fc'), i = $('#ct'); i.value = borrador; i.oninput = () => { borrador = i.value; }; f.onsubmit = e => { e.preventDefault(); if (i.value.trim()) hacer('charla', {t: i.value}); borrador = i.value = ''; }; }

// ---------- tablero ----------
const fondo = {W: '#d9cb95', U: '#5a94bf', B: '#5d5263', R: '#b85a41', G: '#5a8a5f'};
function cartaHtml(c, x = {}) {
  const cl = ['c']; if (c.oculta) cl.push('dorso'); if (c.tap && !x.quieta) cl.push('tap'); if (c.sick) cl.push('sick'); if (c.fase) cl.push('fase'); const id = String(c.id), s = P?.s;
  if (s && !x.quieta) { if (s.act.includes(String(c.id))) cl.push('act'); if (s.ok.includes(String(c.id))) cl.push('ok'); if (s.obj.includes(String(c.id))) cl.push('obj'); if (s.sel.includes(String(c.id))) cl.push('sel'); }
  const src = img(c), b = c.col ? c.col.length > 1 ? '#b8973f' : fondo[c.col] : '#8d8679', nom = c.es || c.n || 'Carta oculta', at = P?.combate.find(k => k.a === c.id), bl = !at && P?.combate.find(k => k.b.includes(c.id));
  const cnt = c.cnt ? Object.entries(c.cnt).map(([k, v]) => k === 'P1P1' || k === '+1/+1' ? `+${v}/+${v}` : k === 'M1M1' || k === '-1/-1' ? `-${v}/-${v}` : `${v} ${k.toLowerCase()}`).join(', ') : '';
  return `<button class="${cl.join(' ')}" data-id="${id}" ${x.quieta ? 'tabindex="-1"' : ''} aria-label="${esc(nom)}${c.tap ? ', girada' : ''}${c.pt ? ', ' + esc(c.pt) : ''}"><span class="in">${c.oculta ? '' : `<span class="tx" style="--b:${b}"><span>${esc(nom)}</span><i>${esc(c.tok ? 'Ficha' : '')}</i></span>${src && !mal.has(src) ? `<img alt="" loading="lazy" draggable="false" src="${src}">` : ''}`}</span>${c.pt && x.mesa ? `<span class="pt ${c.dmg ? 'her' : ''}">${esc(c.pt)}${c.dmg ? ` (−${c.dmg})` : ''}</span>` : c.loy && x.mesa ? `<span class="pt">${esc(c.loy)}</span>` : ''}${cnt || c.nota ? `<span class="cnt">${esc([cnt, c.nota].filter(Boolean).join(' · '))}</span>` : ''}${x.n > 1 ? `<span class="n">×${x.n}</span>` : ''}${at ? `<span class="rol">Ataca a ${esc(at.dn)}</span>` : bl ? `<span class="rol bl">Bloquea</span>` : x.cm ? '<span class="rol cm">Mando</span>' : ''}</button>`;
}
function filas(j) {
  const anex = {}, sueltas = [], ids = new Set(j.mesa.map(c => String(c.id)));
  for (const c of j.mesa) if (c.en && ids.has(c.en)) (anex[c.en] ||= []).push(c); else sueltas.push(c);
  const f = {c: [], o: [], t: []}, pilas = {};
  for (const c of sueltas) {
    const solo = anex[c.id] || c.cnt || c.oculta || c.en || P.combate.some(k => k.a === c.id || k.b.includes(c.id)), k = solo ? 'x' + c.id : [c.n, c.tap, c.sick, c.pt, c.dmg, c.tok, P.s.act.includes(String(c.id)), P.s.ok.includes(String(c.id)), P.s.obj.includes(String(c.id)), P.s.sel.includes(String(c.id))].join('|');
    if (pilas[k]) { pilas[k].n++; continue; } pilas[k] = {c, n: 1}; f[c.g || 'o'].push(pilas[k]);
  }
  const pinta = l => l.map(({c, n}) => anex[c.id] ? `<div class="grupo">${anex[c.id].map(x => cartaHtml(x, {mesa: 1})).join('')}${cartaHtml(c, {mesa: 1})}</div>` : cartaHtml(c, {mesa: 1, n})).join('');
  return f.c.length + f.o.length + f.t.length ? [f.c, f.o, f.t].map(l => pinta(l)) : ['', '', ''];
}
const deZona = {cem: 'Cementerio', exi: 'Exilio', bib: 'Biblioteca'};
function cabecera(j) {
  const id = 'p' + j.id, s = P.s, luz = z => j[z].some(c => s.act.includes(String(c.id)) || s.ok.includes(String(c.id)) || s.obj.includes(String(c.id))), v = vidas[j.id], cam = v !== undefined && v !== j.vida ? (j.vida > v ? 'sube' : 'quita') : '';
  const pen = [...Object.entries(j.cnt).map(([k, n]) => `${n} ${k.toLowerCase() === 'poison' ? 'veneno' : k.toLowerCase()}`), ...j.dcmd.map(d => `${d.d}/21 de ${d.n.split(',')[0]}`)].join(', ');
  return `<div class="cab"><button class="quien ${s.obj.includes(id) ? 'obj' : ''} ${s.sel.includes(id) ? 'sel' : ''}" data-jug="${j.id}" ${s.obj.includes(id) || /defensor|atac|retrato/i.test(P.msg) ? '' : 'tabindex="-1"'}><b class="vida ${j.vida <= 10 ? 'baja' : ''} ${cam}">${j.vida}</b><span>${esc(j.n)}</span></button>${j.piensa ? '<i class="prio" title="La mesa espera su decisión"></i>' : ''}${j.ausente ? '<span class="err small">Desconectado</span>' : ''}${pen ? `<span class="pen">${esc(pen)}</span>` : ''}
  <span class="zon">${j.id === P.yo ? '' : `<button data-zona="mano" data-de="${j.id}" ${j.manoVista.length ? '' : 'tabindex="-1"'}>Mano <b>${j.mano}</b></button>`}<button data-zona="cima" data-de="${j.id}" ${j.cima.length ? 'class="luz"' : 'tabindex="-1"'}>Bibl. <b>${j.bib}</b></button><button data-zona="cem" data-de="${j.id}" class="${luz('cem') ? 'luz' : ''}">Cement. <b>${j.cem.length}</b></button><button data-zona="exi" data-de="${j.id}" class="${luz('exi') ? 'luz' : ''}">Exilio <b>${j.exi.length}</b></button></span></div>`;
}
const vidas = {}; let logN = '', pulsado = '';
function pon(sel, html) { const e = $(sel); if (e && e._h !== html) { e._h = html; e.innerHTML = html; return true; } return false; }
function tablero() {
  if (modo !== 'tablero') { modo = 'tablero'; vistos = 0; avisos = []; for (const k in vidas) delete vidas[k]; $('#dialogo').close(); raiz.innerHTML = `<div class="tab"><nav class="rtabs" aria-label="Elegir rival"></nav><section class="rivales" aria-label="Rivales"></section><section class="jug mio" aria-label="Tu mesa"></section><section class="mano" aria-label="Tu mano"><div class="mando"></div><div class="cartas"></div></section><aside class="lat"><div class="fases"></div><div class="pila"></div><div class="extra"><button class="plain cierra" id="men">Cerrar</button><div class="log" id="ch"></div><form id="fc" class="row" style="flex-wrap:nowrap;padding:6px 10px"><input id="ct" maxlength="300" placeholder="Escribe a la mesa" aria-label="Mensaje" autocomplete="off"></form><div class="pie"><label class="chk"><input type="checkbox" id="au"><span>Pasar si no puedo hacer nada</span></label><span class="grow"></span><button class="plain" id="op" aria-label="Opciones">Opciones</button></div></div><div class="orden"><div class="hd"><span class="faseh"></span><button class="plain" id="mas">Registro y opciones</button></div><div class="mana"></div><p class="msg" aria-live="polite"></p><div class="bot"></div></div></aside></div>`; charlar(); $('#au').onchange = e => hacer('auto', {on: e.target.checked}); $('#op').onclick = opciones; $('#mas').onclick = () => { $('.tab').classList.add('abierto'); $('#ch').scrollTop = 1e6; }; $('#men').onclick = () => $('.tab').classList.remove('abierto'); if (tactil && !guarda.get('pista')) { guarda.set('pista', '1'); aviso('Mantén pulsada una carta para verla en grande.'); } }
  const yo = P.jug.find(j => j.id === P.yo), i = P.jug.indexOf(yo), riv = [...P.jug.slice(i + 1), ...P.jug.slice(0, i)];
  const riva = $('.rivales'); if (riva.children.length !== riv.length) riva.innerHTML = riv.map(() => '<section class="jug"></section>').join('');
  riv.forEach((j, n) => panel(riva.children[n], j, false)); eligeRival(riv, riva); panel($('.mio'), yo, true);
  pon('.mando', yo.mando.map(c => cartaHtml(c)).join('')); pon('.cartas', yo.manoVista.map(c => cartaHtml(c)).join('')); solapa();
  pon('.fases', FASES.map(([k, t]) => `<button class="${P.fase === k || k === 'COMBAT_DAMAGE' && P.fase === 'COMBAT_FIRST_STRIKE_DAMAGE' ? 'on' : ''}" title="${esc(LARGO[k])}">${t}</button>`).join(''));
  pon('.pila', P.pila.length ? `<h3>Pila</h3>${P.pila.map(x => `<button class="it ${P.s.obj.includes('s' + x.id) ? 'obj' : ''}" data-pila="${x.id}">${x.c ? cartaHtml(x.c, {quieta: 1}).replace('<button', '<span').replace('</button>', '</span>') : '<span></span>'}<span><b>${esc(x.de)}</b><br>${txt(x.txt)}</span></button>`).join('')}` : '');
  const ln = [...P.log.map(l => `<p class="${l[0]}">${txt(l[1])}</p>`)], ch = S.charla.map(m => `<p><b>${esc(m.n)}:</b> ${esc(m.t)}</p>`), todo = ln.join('') + (ch.length ? '<p class="TURN">Charla</p>' + ch.slice(-12).join('') : ''); if (todo !== logN) { logN = todo; const l = $('#ch'), abajo = l.scrollHeight - l.scrollTop - l.clientHeight < 60 || !l.innerHTML; l.innerHTML = todo; if (abajo) l.scrollTop = 1e6; }
  const dt = P.jug.find(j => j.id === P.de), fh = `${!dt ? 'Antes de empezar' : P.de === P.yo ? 'Tu turno' : 'Turno de ' + dt.n} · ${(FASES.find(([k]) => k === P.fase) || ['', P.fase === 'COMBAT_FIRST_STRIKE_DAMAGE' ? 'Daño' : ''])[1]}`; pon('.faseh', esc(fh.replace(/ · $/, '')));
  $('#au').checked = P.auto; pon('.mana', Object.entries(yo.mana).map(([c, n]) => `<button data-mana="${c}" style="background:var(--${c})" title="Usar maná ${COL[c].toLowerCase()}">${n} ${COL[c].toLowerCase()}</button>`).join(''));
  const de = P.jug.find(j => j.id === P.de), pr = P.jug.find(j => j.prio && j.id !== P.yo), prop = P.msg.startsWith('Prioridad:');
  const pien = P.jug.filter(j => j.piensa && j.id !== P.yo).map(j => j.n), espera = `Esperando a ${pien.length ? pien.join(' y ') : pr ? pr.n : de && de.id !== P.yo ? de.n : 'la mesa'}…`;
  const m = P.fin ? '' : P.preg ? 'Contesta a la pregunta.' : yo.fuera ? 'Has perdido. Puedes seguir viendo la partida.' : prop ? `${P.pila.length ? 'Puedes responder a lo que hay en la pila.' : de?.id === P.yo ? 'Tu turno. Juega cartas o sigue adelante.' : `Turno de ${de?.n}. Puedes actuar.`}` : !P.msg || /^Esperando/.test(P.msg) ? espera : P.msg.replace(/Esperando a .*$/s, espera);
  pon('.orden .msg', txt(m));
  const nom = (b, k) => k === 0 && prop ? (P.pila.length ? 'Dejar que resuelva' : 'Continuar') : b === 'OK' ? 'Aceptar' : b; pon('.bot', P.b.map(([t, on], k) => `<button class="${k ? '' : 'main'}" data-b="${k}" ${on ? '' : 'disabled'}>${esc(nom(t, k) || ' ')}</button>`).join(''));
  pregunta(); anuncios(); if (zona) pintaZona(); if (P.fin) final(); else $('.finp')?.remove();
  document.title = (P.b[0][1] || P.preg ? '● Te toca · ' : '') + 'Mesa de Commander';
}
function eligeRival(riv, riva) {
  if (P.de !== deAnt) { deAnt = P.de; if (P.de !== P.yo) rsel = P.de; } if (!riv.some(j => j.id === rsel)) rsel = riv[0]?.id;
  const s = P.s, luz = j => s.obj.includes('p' + j.id) || [...j.mesa, ...j.mando, ...j.cem, ...j.exi, ...j.manoVista].some(c => s.ok.includes(String(c.id)) || s.obj.includes(String(c.id)));
  riv.forEach((j, n) => riva.children[n].classList.toggle('ver', j.id === rsel)); $('.rtabs').hidden = riv.length < 2;
  pon('.rtabs', riv.map(j => `<button data-riv="${j.id}" aria-pressed="${j.id === rsel}" class="${j.id === P.de ? 'turno' : ''} ${luz(j) ? 'luz' : ''} ${j.fuera ? 'fuera' : ''}"><b class="${j.vida <= 10 ? 'baja' : ''}">${j.vida}</b><span>${esc(j.n)}</span>${j.piensa ? '<i class="prio"></i>' : ''}</button>`).join(''));
}
function panel(el, j, mio) {
  el.classList.toggle('turno', j.id === P.de); el.classList.toggle('fuera', !!j.fuera); if (!el.children.length) el.innerHTML = '<div class="k"></div><div class="campo"><div class="fila"></div><div class="fila"></div><div class="fila"></div></div>';
  const k = cabecera(j), K = el.children[0]; if (K._h !== k) { K._h = k; K.innerHTML = k; } vidas[j.id] = j.vida; const f = filas(j), orden = mio ? f : [f[2], f[1], f[0]], c = el.children[1]; if (!mio && j.mando.length) orden[0] = j.mando.map(x => cartaHtml(x, {cm: 1})).join('') + orden[0]; let camb = false;
  orden.forEach((h2, n) => { const e = c.children[n]; if (e._h !== h2) { e._h = h2; e.innerHTML = h2; camb = true; } }); if (camb) ajusta(c);
}
function ajusta(c) { c.style.removeProperty('--w'); if (chico()) return; let w = parseFloat(getComputedStyle(c).getPropertyValue('--w')); while (w > 44 && c.scrollHeight > c.clientHeight + 2) { w -= 4; c.style.setProperty('--w', w + 'px'); } }
function solapa() { const c = $('.cartas'), n = c.children.length; if (!n || chico()) return; const w = c.children[0].offsetWidth, l = c.clientWidth; c.style.setProperty('--sol', n > 1 ? Math.min(6, (l - w) / (n - 1) - w) + 'px' : '0'); }
addEventListener('resize', () => { if (modo === 'tablero') { document.querySelectorAll('.campo').forEach(ajusta); solapa(); } });

raiz.addEventListener('click', e => {
  const t = e.target.closest('button'); if (!t || modo !== 'tablero') return; const d = t.dataset;
  if (d.b !== undefined) { const k = P.e + d.b; if (pulsado !== k) { pulsado = k; setTimeout(() => { pulsado = ''; }, 700); hacer(d.b === '0' ? 'ok' : 'no', {e: P.e}); } } else if (d.riv) { const id = +d.riv; if (id === rsel && P.s.obj.includes('p' + id)) hacer('jugador', {id}); else { rsel = id; tablero(); } } else if (d.mana) hacer('mana', {c: d.mana}); else if (d.jug) hacer('jugador', {id: +d.jug}); else if (d.zona) { if (d.zona === 'mano' || d.zona === 'cima') { const j = P.jug.find(x => x.id == d.de); if (!(d.zona === 'mano' ? j.manoVista : j.cima).length) return; } zona = {z: d.zona, de: +d.de}; pintaZona(); }
  else if (d.pila) { if (P.s.obj.includes('s' + d.pila)) hacer('pila', {id: +d.pila}); } else if (d.id) toca(+d.id);
});
function toca(id) { oculta(); hacer('carta', {id}); }
function pintaZona() {
  const j = P.jug.find(x => x.id === zona.de), l = zona.z === 'mano' ? j.manoVista : j[zona.z], z = zona, y = $('.zonas')?.scrollTop || 0, html = `<h2>${zona.z === 'mano' ? 'Mano' : zona.z === 'cima' ? 'Biblioteca' : deZona[zona.z]} de ${esc(j.n)}</h2><div class="zonas">${[...l].reverse().map(c => cartaHtml(c)).join('') || '<p class="soft">No hay cartas.</p>'}</div><div class="row end"><button data-d="cerrar">Cerrar</button></div>`;
  const D = $('#dialogo'); if (D.open && D._z === html) return; dialogo(html); D._z = html; zona = z; $('.zonas').scrollTop = y;
  $('.zonas').onclick = e => { const b = e.target.closest('[data-id]'); if (b) { D.close(); toca(+b.dataset.id); } };
}
function opciones() {
  const fila = ([k]) => `<tr><td>${LARGO[k]}</td><td><input type="checkbox" data-mia="1" data-f="${k}" ${P.pm.includes(k) ? 'checked' : ''} aria-label="${LARGO[k]}, mi turno" style="width:20px;min-height:20px"></td><td><input type="checkbox" data-f="${k}" ${P.pr.includes(k) ? 'checked' : ''} aria-label="${LARGO[k]}, turno rival" style="width:20px;min-height:20px"></td></tr>`;
  const d = dialogo(`<h2>Opciones</h2><p class="soft">Elige en qué momentos quieres que la partida se pare para que puedas actuar. Si hay algo en la pila, se para siempre.</p><table><tr><th></th><th>Mi turno</th><th>Turno rival</th></tr>${FASES.map(fila).join('')}</table><p class="soft small" style="margin-top:12px">${tactil ? 'Mantén pulsada una carta para verla en grande.' : 'Barra espaciadora: botón principal. Clic derecho en una carta: verla en grande.'}</p><div class="row end"><button data-d="ren">Rendirme</button>${S.anfitrion ? '<button data-d="sala">Terminar partida</button>' : ''}<button class="main" data-d="cerrar">Hecho</button></div>`, {
    ren: () => dialogo('<h2>¿Rendirte?</h2><p>Sales de esta partida. Los demás pueden seguir.</p><div class="row end"><button data-d="cerrar">Cancelar</button><button class="main" data-d="si">Rendirme</button></div>', {si: async x => { await api('accion', {tipo: 'rendirse'}); x.close(); }}),
    sala: () => dialogo('<h2>¿Terminar la partida para todos?</h2><p>Volvéis a la sala de espera y se pierde lo jugado.</p><div class="row end"><button data-d="cerrar">Cancelar</button><button class="main" data-d="si">Terminar partida</button></div>', {si: async x => { await api('accion', {tipo: 'otra'}); x.close(); }})});
  d.onchange = e => { if (e.target.dataset.f) hacer('parada', {fase: e.target.dataset.f, mia: !!e.target.dataset.mia}); };
}

// ---------- preguntas del motor ----------
function pregunta() {
  const p = P.preg; let el = $('.preg'); if (!p) { el?.remove(); pregId = ''; return; } if (p.id === pregId && el) return;
  el?.remove(); pregId = p.id; minim = false; el = document.createElement('section'); el.className = 'preg'; el.setAttribute('role', 'dialog'); el.setAttribute('aria-label', plano(p.titulo)); document.body.append(el);
  eleccion = p.tipo === 'reparto' ? p.opciones.map(o => o.ini) : [...(Array.isArray(p.sel) ? p.sel : [])]; dibuja(el, p); (el.querySelector('.main') || el.querySelector('button'))?.focus({preventScroll: true});
}
function envia(p, v) { $('.preg')?.remove(); pregId = p.id; const id = p.id; hacer('respuesta', {id, valor: v}).then(() => { if (pregId === id) pregId = ''; }); P.preg = null; oculta(); }
function dibuja(el, p) {
  const uno = p.max === 1 && p.tipo === 'lista', n = eleccion.length, y = el.querySelector('.ops')?.scrollTop || 0; let cuerpo = '', pie = '';
  if (p.tipo === 'lista' || p.tipo === 'orden') {
    const con = p.opciones.some(o => o.c), regla = p.min === p.max ? (p.tipo === 'orden' && p.min === p.opciones.length ? 'Toca las cartas en el orden que quieras.' : `Elige ${p.min}.`) : p.min ? `Elige entre ${p.min} y ${p.max}.` : p.max >= p.opciones.length ? 'Elige las que quieras.' : `Elige hasta ${p.max}.`;
    cuerpo = `<p class="soft" style="margin:6px 0 0">${txt(p.extra ? p.extra + '. ' : '')}${regla}</p><div class="ops">${p.opciones.map((o, i) => { const k = eleccion.indexOf(i), pr = `aria-pressed="${k >= 0}" data-o="${i}"`; return o.c && !(o.c.oculta) ? `<button class="op" ${pr}>${p.tipo === 'orden' && k >= 0 ? `<span class="num">${k + 1}</span>` : ''}${cartaHtml(o.c, {quieta: 1, mesa: o.c.g}).replace('<button', '<span').replace('</button>', '</span>')}</button>` : `<button class="op txt" ${pr}>${p.tipo === 'orden' && k >= 0 ? k + 1 + '. ' : ''}${txt(o.t)}</button>`; }).join('')}</div>${p.ver?.length ? `<details class="resto"><summary>Ver las demás cartas (${p.ver.length})</summary><div class="ops">${p.ver.map(c => cartaHtml(c, {quieta: 1})).join('')}</div></details>` : ''}`;
    pie = `${p.min === 0 ? `<button data-r="nada">${/^¿Qué quieres hacer/.test(p.titulo) ? 'Cancelar' : 'Ninguna'}</button>` : ''}${uno ? '' : `<button class="main" data-r="ok" ${n >= p.min && n <= p.max && !(uno && !n) ? '' : 'disabled'}>Aceptar${n && !uno ? ` (${n})` : ''}</button>`}`;
  } else if (p.tipo === 'botones') pie = p.botones.map((b, i) => `<button class="${i === p.sel ? 'main' : ''}" data-bt="${i}">${txt(b)}</button>`).join('');
  else if (p.tipo === 'texto') { cuerpo = `<input id="tx" style="margin:14px 0" ${p.numero ? 'inputmode="numeric"' : ''} value="${esc(p.valor)}">`; pie = '<button class="main" data-r="texto">Aceptar</button>'; }
  else { const s = eleccion.reduce((a, b) => a + b, 0); cuerpo = `<p class="soft" style="margin:6px 0">Repartido: ${s} de ${p.total}.</p><div class="ops">${p.opciones.map((o, i) => `<div class="rep"><span>${txt(o.c?.es || o.t)}${o.letal !== undefined ? ` <span class="soft small">letal con ${o.letal}</span>` : ''}</span><button data-m="${i}" aria-label="Quitar uno" ${eleccion[i] > p.min ? '' : 'disabled'}>−</button><output>${eleccion[i]}</output><button data-s="${i}" aria-label="Poner uno" ${eleccion[i] < o.max && s < p.total ? '' : 'disabled'}>+</button></div>`).join('')}</div>`; pie = `<button class="main" data-r="rep" ${s === p.total ? '' : 'disabled'}>Aceptar</button>`; }
  el.innerHTML = `<div class="tit">${p.carta && !p.carta.oculta && p.tipo === 'botones' ? cartaHtml(p.carta, {quieta: 1}) : ''}<h2>${txt(p.titulo)}</h2><button class="plain" data-min>${minim ? 'Volver a la pregunta' : 'Ver la mesa'}</button></div>${cuerpo}<div class="row end">${pie}</div>`; el.classList.toggle('min', minim); if (el.querySelector('.ops')) el.querySelector('.ops').scrollTop = y;
  el.onclick = e => { const b = e.target.closest('button'); if (!b) return; const d = b.dataset;
    if (d.min !== undefined) { minim = !minim; return dibuja(el, p); } if (d.bt) return envia(p, +d.bt); if (d.r === 'nada') return envia(p, []); if (d.r === 'ok' || d.r === 'rep') return envia(p, eleccion); if (d.r === 'texto') return envia(p, $('#tx').value);
    if (d.m) { eleccion[+d.m]--; return dibuja(el, p); } if (d.s) { eleccion[+d.s]++; return dibuja(el, p); }
    if (d.o) { const i = +d.o, k = eleccion.indexOf(i); if (uno) return envia(p, [i]); if (p.tipo === 'orden' && p.min === p.opciones.length && n === p.opciones.length) eleccion = [i]; else if (k >= 0) eleccion.splice(k, 1); else if (uno) eleccion = [i]; else if (n < p.max) eleccion.push(i); dibuja(el, p); } };
}
function anuncios() {
  for (const a of P.av) if (a.n > vistos) { if (vistos || P.turno > 0 || a.c.length) { avisos.push(a); setTimeout(() => { avisos = avisos.filter(x => x !== a); pintaAv(); }, a.c.length ? 16000 : 5500); } vistos = a.n; } avisos = avisos.slice(-3); pintaAv();
}
function pintaAv() { let e = $('.avisos'); if (!e) { e = document.createElement('div'); e.className = 'avisos'; document.body.append(e); } const t = avisos.map(a => `<div class="a"><button class="x" data-x="${a.n}" aria-label="Cerrar">✕</button>${txt(a.t)}${a.c.length ? `<div class="g">${a.c.map(o => o.c ? cartaHtml(o.c, {quieta: 1}) : `<span>${txt(o.t)}</span>`).join('')}</div>` : ''}</div>`).join(''); if (e._h !== t) { e._h = t; e.innerHTML = t; } e.onclick = x => { const b = x.target.closest('[data-x]'); if (b) { avisos = avisos.filter(a => a.n != b.dataset.x); pintaAv(); } }; }
function final() { if ($('.finp')) return; const e = document.createElement('section'); e.className = 'preg finp'; const yo = P.jug.find(j => j.id === P.yo); e.innerHTML = `<h2>${P.gana ? P.gana === yo?.n ? 'Has ganado' : `Ha ganado ${esc(P.gana)}` : 'Empate'}</h2><p class="soft">Turno ${P.turno}</p><div class="row" style="justify-content:center"><button id="vm">Ver la mesa</button>${S.anfitrion ? '<button class="main" id="ot">Volver a la sala</button>' : '<span class="soft">Esperando a que quien creó la mesa vuelva a la sala.</span>'}</div>`; document.body.append(e); $('#vm').onclick = () => { e.style.display = 'none'; }; if ($('#ot')) $('#ot').onclick = () => { e.remove(); hacer('otra'); }; }

// ---------- carta en grande ----------
let cT, sob = null; const oculta = () => { clearTimeout(cT); sob = null; $('#carta').hidden = true; };
const cara = c => `<div class="face"><div class="tx"><b>${esc(c.es || c.n)}</b>${c.es && c.es !== c.n ? esc(c.n) : ''}<em>${esc(c.tEs || c.t)}${c.pt ? ', ' + esc(c.pt) : ''}</em>${txt(c.txtEs || c.txt || c.vivo)}</div>${img(c) && !mal.has(img(c)) ? `<img alt="" src="${img(c)}">` : ''}</div>`;
if (!tactil) document.addEventListener('mouseover', e => { const l = e.target.closest('.c[data-id]'); if (!l) return oculta(); if (l === sob) return; oculta(); sob = l; const id = l.dataset.id, nom = l.getAttribute('aria-label').split(',')[0]; cT = setTimeout(async () => { try { const c = await api('carta?' + (id === '-1' ? 'n=' + encodeURIComponent(nom) : 'id=' + id)); if (sob !== l || !c.n) return; const k = $('#carta'), r = (l.isConnected ? l : document.body).getBoundingClientRect(); k.innerHTML = cara(c) + (c.vivo && c.set && !mal.has(img(c)) ? `<div style="background:var(--ink);color:#221c14;border-radius:6px;padding:8px 11px;margin-top:6px;font-size:14px;line-height:1.25;white-space:pre-wrap;max-height:max(190px,calc(100vh - 420px));overflow:hidden">${txt(c.vivo)}</div>` : ''); ($('#dialogo').open ? $('#dialogo') : document.body).append(k); k.hidden = false; const al = k.offsetHeight; k.style.left = (r.right + 292 < innerWidth ? r.right + 12 : Math.max(8, r.left - 292)) + 'px'; k.style.top = Math.max(8, Math.min(innerHeight - al - 8, r.top - 60)) + 'px'; } catch { } }, 300); });
async function grande(l) { oculta(); const id = l.dataset.id; try { const c = await api('carta?' + (id === '-1' ? 'n=' + encodeURIComponent(l.getAttribute('aria-label').split(',')[0]) : 'id=' + id)); if (!c.n) return; const vol = zona; dialogo(`<div class="fichag"><div>${cara(c)}</div><div><h2>${esc(c.es || c.n)}</h2><p>${cost(c.k)} ${esc(c.tEs || c.t)}${c.pt ? ', ' + esc(c.pt) : ''}</p><p style="white-space:pre-wrap">${txt(c.txtEs || c.txt || c.vivo)}</p>${c.vivo ? `<h3>Ahora mismo</h3><p class="soft small" style="white-space:pre-wrap">${txt(c.vivo)}</p>` : ''}</div></div><div class="row end"><button class="main" data-d="cerrar">Cerrar</button></div>`); $('#dialogo')._z = ''; $('#dialogo').scrollTop = 0; zona = null; if (vol) $('#dialogo').onclose = () => { zona = vol; if (P) setTimeout(pintaZona); }; } catch (x) { aviso(x.message); } }
/* Con el dedo: mantener pulsado enseña la carta y no cuenta como toque */
let dedo = null; const sueltaDedo = () => { clearTimeout(dedo?.t); dedo = null; };
document.addEventListener('touchstart', e => { sueltaDedo(); const l = e.target.closest('.c[data-id]'); if (!l || e.touches.length > 1) return; const p = e.touches[0], d = dedo = {x: p.clientX, y: p.clientY}; d.t = setTimeout(() => { d.ya = true; grande(l); }, 420); }, {passive: true});
document.addEventListener('touchmove', e => { const p = e.touches[0]; if (dedo && !dedo.ya && Math.hypot(p.clientX - dedo.x, p.clientY - dedo.y) > 10) sueltaDedo(); }, {passive: true});
document.addEventListener('touchend', e => { if (dedo?.ya && e.cancelable) e.preventDefault(); sueltaDedo(); }, {passive: false}); document.addEventListener('touchcancel', sueltaDedo);
document.addEventListener('contextmenu', e => { const l = e.target.closest('.c[data-id]'); if (!l) return; e.preventDefault(); if (!tactil && !dedo) grande(l); });
/** Botón Atrás de la app: true si había algo que cerrar. */
function atras() { const d = $('#dialogo'); if (d.open) { d.close(); return true; } const t = $('.tab.abierto'); if (t) { t.classList.remove('abierto'); return true; } return false; }
addEventListener('keydown', e => { if (e.code !== 'Space' || modo !== 'tablero' || /INPUT|TEXTAREA|SELECT/.test(e.target.tagName) || $('#dialogo').open) return; e.preventDefault(); if (e.repeat) return; const b = $('.preg') ? $('.preg:not(.min) .main') : $('.bot .main'); if (b && !b.disabled) b.click(); });
addEventListener('keyup', e => { if (e.code === 'Space' && modo === 'tablero' && !/INPUT|TEXTAREA|SELECT/.test(e.target.tagName) && !$('#dialogo').open) e.preventDefault(); });
if (F) bucle(); else entrada();
