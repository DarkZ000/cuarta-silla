'use strict';
/* Cartas, listas de mazos y reglas de construcción. Es el mismo comportamiento que CardDb, Deck y Rules del launcher
   (movil/pruebas/paridad.js comprueba que coinciden). */
const Nucleo = (() => {
  const B = {paper: 1, cmd: 2, partner: 4, background: 8, elige: 16, doctor: 32, companion: 64, sinMax: 128, extra: 256}, WUBRG = 'WUBRG';
  let db = null, reglas = null;
  const key = s => { s = s.replace(/Æ/g, 'Ae').replace(/æ/g, 'ae').replace(/ø/g, 'o').replace(/Ø/g, 'O').replace(/ß/g, 'ss').toLowerCase(); return /^[\x00-\x7f]*$/.test(s) ? s.replace(/[^a-z0-9]/g, '') : s.normalize('NFD').replace(/[^\p{L}\p{Nd}]/gu, ''); };
  const plain = s => s.normalize('NFD').replace(/\p{M}+/gu, '').toLowerCase().replace(/’/g, "'");
  const letters = m => [...WUBRG].filter((_, i) => m & 1 << i).join(''), mask = s => [...s].reduce((m, c) => { const i = WUBRG.indexOf(c); return i < 0 ? m : m | 1 << i; }, 0);
  const cara = c => ' ' + c.type.split(' // ')[0] + ' ', frontIs = (c, t) => cara(c).includes(' ' + t + ' '), is = (c, t) => (' ' + c.type.replace(/\/\//g, ' ') + ' ').includes(' ' + t + ' ');
  const group = c => ['Land', 'Creature', 'Planeswalker', 'Battle', 'Instant', 'Sorcery', 'Artifact', 'Enchantment'].find(t => frontIs(c, t)) || 'Other';
  const pajar = c => c.pajar ??= plain([c.name, c.es, c.type, c.typeEs, c.text, c.textEs].join('\n'));

  function carga(j, listas) {
    const cartas = j.cartas.map(m => ({name: m.n, front: m.f || m.n, cost: m.c || '', type: m.t || '', pt: m.p || '', text: m.x || '', es: m.ne || '', typeEs: m.te || '', textEs: m.xe || '', set: m.s || '', num: m.u || '', setName: j.ediciones[m.e] || '', cmc: m.m || 0, colors: m.k || 0, ci: m.i || 0, limit: m.l || 1, double: !!m.d, b: m.b || 0, partnerWith: m.pw || '', partnerType: m.pt || '', exempt: m.ex || [], k: key(m.n), ke: m.ne ? key(m.ne) : ''}));
    const ix = new Map(); for (const c of cartas) ix.set(c.k, c); for (const c of cartas) if (c.ke && !ix.has(c.ke)) ix.set(c.ke, c); for (const k in j.otros) ix.set(k, cartas[j.otros[k]]);
    db = {cartas, ix, combos: j.combos, baneadas: j.baneadas}; ponReglas(listas);
  }
  function ponReglas(j) {
    let n = j.baneadas || []; if (!n.length) { const un = new Set((j.desbaneadas || []).map(key)); n = db.baneadas.filter(x => !un.has(key(x))); }
    reglas = {date: j.fecha || '', origin: j.origen || '', banned: new Set(n.map(key)), gc: new Set((j.gameChangers || []).map(x => key(x.split(' // ')[0]))), fast: new Set((j.manaRapido || []).map(key))};
  }
  const find = n => db.ix.get(key(n)) || (n.includes('/') ? db.ix.get(key(n.split('/')[0])) : null) || null;
  function dist(a, b, max) { let p = [...Array(b.length + 1).keys()], q = Array(b.length + 1); for (let i = 1; i <= a.length; i++) { q[0] = i; let low = i; for (let j = 1; j <= b.length; j++) { q[j] = Math.min(Math.min(q[j - 1], p[j]) + 1, p[j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1)); low = Math.min(low, q[j]); } if (low >= max) return max; [p, q] = [q, p]; } return p[b.length]; }
  function near(n) { const k = key(n); if (k.length < 4) return null; let best = Math.max(1, Math.floor(k.length / 6)) + 1, r = null; for (const c of db.cartas) for (const o of [c.k, c.ke]) { if (!o || Math.abs(o.length - k.length) >= best) continue; const d = dist(k, o, best); if (d < best) { best = d; r = c; } } return r; }

  const cmp = (a, b) => a < b ? -1 : a > b ? 1 : 0;
  function search(q, max = 80) {
    const t = (q.q || '').trim(), tk = key(t), w = plain(t).split(/\s+/), type = q.type || '', cmc = q.cmc || '', cmd = q.commander === '1', m = q.ci == null ? 31 : mask(q.ci), r = [];
    for (const c of db.cartas) {
      if (!(c.b & B.paper) || reglas.banned.has(c.k) || c.ci & ~m || cmd && !(c.b & B.cmd) || type && !is(c, type)) continue;
      if (cmc && (cmc.endsWith('+') ? c.cmc < parseInt(cmc) : c.cmc !== parseInt(cmc))) continue;
      let s = 0; if (t) { if (c.k === tk || c.ke === tk) s = 5; else if (tk && (c.k.startsWith(tk) || c.ke.startsWith(tk))) s = 4; else if (tk && (c.k.includes(tk) || c.ke.includes(tk))) s = 3; else if (w.every(x => pajar(c).includes(x))) s = 1; if (!s) continue; }
      r.push([s, c]);
    }
    return r.sort((a, b) => b[0] - a[0] || cmp(a[1].name, b[1].name)).slice(0, max).map(x => x[1]);
  }
  function json(c, todo) {
    const m = {name: c.name, es: c.es, cost: c.cost, type: c.type, pt: c.pt, cmc: c.cmc, ci: letters(c.ci), colors: letters(c.colors), group: group(c), commander: !!(c.b & B.cmd), set: c.set, num: c.num, limit: c.limit, basic: frontIs(c, 'Basic') && frontIs(c, 'Land')};
    if (todo) Object.assign(m, {text: c.text, textEs: c.textEs, typeEs: c.typeEs, setName: c.setName, double: c.double}); return m;
  }
  const esGc = c => reglas.gc.has(key(c.front));

  // ---- Mazos ----
  function cleanName(s) { s = String(s ?? '').replace(/[\\/:*?"<>|;=\x00-\x1f\x7f]/g, ' ').replace(/\s+/g, ' ').trim().replace(/^\.+|\.+$/g, '').trim(); if (s.length > 80) s = s.slice(0, 80).trim(); if (/^(con|prn|aux|nul|com\d|lpt\d)$/i.test(s)) s = 'Mazo ' + s; return s || 'Mazo sin nombre'; }
  const LINE = /^(?:SB:\s*)?(\d+)\s*[xX]?\s+(.+)$/, SEC = {};
  'commander|commanders|comandante|comandantes|command zone'.split('|').forEach(x => SEC[x] = 'c'); 'sideboard|side|banquillo'.split('|').forEach(x => SEC[x] = 's');
  'deck|main|mainboard|main deck|maindeck|mazo|principal|creatures|creature|instants|instant|sorceries|sorcery|artifacts|artifact|enchantments|enchantment|planeswalkers|planeswalker|lands|land|battles|battle|criaturas|tierras|instantáneos|conjuros|artefactos|encantamientos'.split('|').forEach(x => SEC[x] = 'm');
  'maybeboard|considering|maybe|tokens|token|metadata|about|stickers|attractions|planes|schemes|avatar'.split('|').forEach(x => SEC[x] = 'x');
  const section = l => { const s = l.trim().replace(/^(\/\/|#+|\[)\s*/, '').replace(/[\]:]+\s*$/, '').replace(/\s*\(\d+\)\s*$/, '').replace(/:$/, '').trim().toLowerCase(); return Object.hasOwn(SEC, s) ? SEC[s] : null; };
  const strip = s => { const b = s.indexOf('|'); if (b > 0) s = s.slice(0, b); return s.replace(/\^[^^]*\^/g, ' ').replace(/\*[A-Za-z]+\*/g, ' ').replace(/\s#!?\S.*$/g, ' ').replace(/\s\[[^\]]*\]/g, ' ').replace(/\s<[^>]*>/g, ' ').replace(/\s+\([A-Za-z0-9_]{2,7}\)(\s+\S+)?\s*$/, ' ').trim(); };
  const lookup = r => find(r.trim()) || find(strip(r)), suma = (o, k, n) => { o[k] = (o[k] || 0) + n; };
  const vacio = () => ({name: 'Mazo sin nombre', source: '', commander: [], main: {}, side: {}, unknown: [], guessed: false});
  const falta = (d, n, name) => { const c = near(name); d.unknown.push({n, name, near: c ? c.name : null}); };
  function valida(c) {
    if (!c.length) return 'Falta elegir comandante.'; if (c.some(x => !x)) return 'No reconozco ese comandante.'; if (c.length > 2) return 'Un mazo puede tener como mucho dos comandantes.';
    for (const x of c) if (!(x.b & B.cmd)) return x.name + ' no puede ser comandante.';
    const [a, b] = c, f = (x, k) => !!(x.b & B[k]); if (!b) return f(a, 'background') ? a.name + ' es un Trasfondo: necesita un comandante que lo permita.' : null;
    const ok = f(a, 'partner') && f(b, 'partner') || a.name === b.partnerWith && b.name === a.partnerWith || a.partnerType && a.partnerType === b.partnerType || f(a, 'elige') && f(b, 'background') || f(b, 'elige') && f(a, 'background') || f(a, 'doctor') && f(b, 'companion') || f(b, 'doctor') && f(a, 'companion');
    return ok ? null : `${a.name} y ${b.name} no pueden ser comandantes a la vez.`;
  }
  function guess(d, blocks) {
    if (d.commander.length) return; const take = t => { for (const n of t) { d.commander.push(n); delete d.main[n]; delete d.side[n]; } d.guessed = true; }, tries = [];
    if (Object.keys(d.side).length) tries.push(Object.keys(d.side)); const full = blocks.filter(b => b.length); if (full.length > 1) tries.push(full.at(-1), full[0]);
    for (const t of tries) if (t.length <= 2 && valida(t.map(find)) === null) return take([...new Set(t)]);
    const f = Object.keys(d.main)[0]; if (f) { const c = find(f), n = Object.values(d.main).reduce((a, b) => a + b, 0); if (c && c.b & B.cmd && !(c.b & B.background) && n >= 95) take([f]); }
  }
  function parse(text) {
    const d = vacio(); text = text.replace(/\uFEFF/g, '').replace(/\r\n?/g, '\n').replace(/\u00a0/g, ' ');
    if (text.includes('<Cards ')) {
      const at = (e, a) => { const m = e.match(new RegExp(`\\b${a}="([^"]*)"`)); return m ? m[1].replace(/&apos;|&#39;/g, "'").replace(/&quot;/g, '"').replace(/&amp;/g, '&') : ''; };
      for (const [e] of text.matchAll(/<Cards\b[^>]*>/g)) { const n = parseInt(at(e, 'Quantity').replace(/\D/g, '') || '1'), nom = at(e, 'Name'), c = lookup(nom); if (!c) { falta(d, n, nom); continue; } suma(at(e, 'Sideboard').toLowerCase() === 'true' ? d.side : d.main, c.name, n); }
      guess(d, []); return d;
    }
    let sec = 'm', exp = false; const bl = [[]], corta = () => { if (bl.at(-1).length) bl.push([]); };
    for (const raw of text.split('\n')) {
      let l = raw.trim(); if (!l) { corta(); continue; }
      const nm = l.match(/^Name(?:=|\s+)(.+)$/); if (sec === 'x' && nm) { d.name = cleanName(nm[1]); continue; }
      const s = LINE.test(l) ? null : section(l); if (s) { sec = s; if (s === 'c') exp = true; corta(); continue; }
      if (l.startsWith('//') || l.startsWith('#') || sec === 'x') continue;
      let cm = false, donde = sec; if (/^CMDR:/i.test(l)) { cm = true; l = l.slice(5).trim(); } if (l.startsWith('SB:')) donde = 's';
      let n = 1, nom = l; const m = l.match(LINE); if (m) { n = m[1].length > 3 ? 999 : parseInt(m[1]); nom = m[2]; }
      if (/\*CMDR\*|\[Commander[^\]]*\]|#!?Commander\b/i.test(nom)) cm = true; if (/\[(Maybeboard|Considering)[^\]]*\]/i.test(nom)) continue; if (/\[Sideboard[^\]]*\]/i.test(nom)) donde = 's';
      const c = lookup(nom); if (!c) { falta(d, n, strip(nom)); continue; } if (cm) exp = true;
      if (cm || donde === 'c') { if (!d.commander.includes(c.name)) d.commander.push(c.name); } else { suma(donde === 's' ? d.side : d.main, c.name, n); bl.at(-1).push(c.name); }
    }
    if (!exp || !d.commander.length) guess(d, bl); for (const c of d.commander) if (d.main[c]) { if (d.main[c] > 1) d.main[c]--; else delete d.main[c]; } return d;
  }
  function archidekt(j) {
    if (!j.cards) throw new Error('Archidekt ha cambiado su formato. Usa Export en su web y pega aquí el texto.');
    const out = new Set(['Maybeboard']); for (const c of j.categories || []) if (c.includedInDeck === false) out.add(c.name); let cmd = 'Commander\n', main = 'Deck\n', side = 'Sideboard\n';
    for (const c of j.cards) { const cats = c.categories || [], cat = cats[0] || '', l = `${c.quantity ?? 1} ${c.card?.oracleCard?.name ?? ''}\n`; if (cats.includes('Commander')) cmd += l; else if (cat === 'Sideboard') side += l; else if (!out.has(cat)) main += l; }
    const d = parse((cmd.length > 10 ? cmd : '') + main + side); d.name = cleanName(j.name || ''); return d;
  }
  const matches = (c, f) => f.split('.').every(p => p === 'Permanent' ? !frontIs(c, 'Instant') && !frontIs(c, 'Sorcery') : p.startsWith('cmcGE') ? c.cmc >= +p.slice(5) : p.startsWith('powerGE') ? (/^[+-]?\d+$/.test(c.pt.split('/')[0]) ? +c.pt.split('/')[0] : -1) >= +p.slice(7) : frontIs(c, p));
  const BASICA = {W: 'Plains', U: 'Island', B: 'Swamp', R: 'Mountain', G: 'Forest'};
  const produces = (c, x) => /[Aa]dd[^.\n]*(any color|any one color|any type|chosen color|any combination of colors)/.test(c.text) || new RegExp(`[Aa]dd[^.\\n]*\\{${x}\\}`).test(c.text) || frontIs(c, 'Land') && frontIs(c, BASICA[x]);
  function analyze(d) {
    const issues = [], cards = {}, iss = (level, text, l) => { if (l.length || /[.!]$/.test(text)) issues.push({level, text, cards: l}); }, cmd = d.commander.map(find), cp = valida(cmd); if (cp) iss('error', cp, []);
    let ci = 0, sinMax = false, extra = false; const ex = new Set(); for (const c of cmd) if (c) { ci |= c.ci; c.exempt.forEach(e => ex.add(e)); sinMax ||= !!(c.b & B.sinMax); extra ||= !!(c.b & B.extra); }
    const total = d.commander.length + Object.values(d.main).reduce((a, b) => a + b, 0); if (total < 100) iss('error', (total === 99 ? 'Falta 1 carta' : `Faltan ${100 - total} cartas`) + ' para llegar a 100.', []); else if (total > 100 && !sinMax) iss('error', (total === 101 ? 'Sobra 1 carta' : `Sobran ${total - 100} cartas`) + `: el mazo tiene ${total}.`, []);
    const dup = [], off = [], ban = [], digital = [], missing = [], gc = [], fast = [], all = {}; for (const c of d.commander) suma(all, c, 1); for (const k in d.main) suma(all, k, d.main[k]);
    let lands = 0, spells = 0, suma2 = 0; const curve = Array(8).fill(0), pips = {W: 0, U: 0, B: 0, R: 0, G: 0}, sources = {W: 0, U: 0, B: 0, R: 0, G: 0}, groups = {};
    for (const k in all) {
      const c = find(k), n = all[k]; if (!c) { missing.push(k); continue; } const fk = key(c.front), g = reglas.gc.has(fk); cards[c.name] = {...json(c), gc: g}; if (n > c.limit) dup.push(c.name);
      if (!cp && c.ci & ~ci && ![...ex].some(f => matches(c, f)) && !(extra && (frontIs(c, 'Instant') || frontIs(c, 'Sorcery')))) off.push(c.name);
      if (reglas.banned.has(c.k) || reglas.banned.has(fk)) ban.push(c.name); else if (!(c.b & B.paper)) digital.push(c.name); if (g) { gc.push(c.name); if (reglas.fast.has(fk)) fast.push(c.name); }
      suma(groups, group(c), n); if (frontIs(c, 'Land')) lands += n; else { spells += n; suma2 += c.cmc * n; curve[Math.min(7, c.cmc)] += n; } for (const x of c.cost) if (x in pips) pips[x] += n; for (const x of WUBRG) if (produces(c, x)) sources[x] += n;
    }
    for (const n in d.side) { const c = find(n); if (c) cards[c.name] ??= json(c); }
    iss('error', 'Baneadas en Commander', ban); iss('error', 'Fuera de la identidad de color', off); iss('error', 'Más copias de las permitidas', dup); iss('error', 'No están en esta versión de Forge', missing); iss('warn', 'Solo digitales, de playtest o de broma: acordadlo en la mesa', digital);
    const combos = [...new Set(db.combos.filter(p => p[0] in all && p[1] in all).map(p => p[0] + ' + ' + p[1]))];
    return {legal: !issues.some(i => i.level === 'error'), issues, cards, total, ci: letters(ci), lands, avg: spells ? Math.round(suma2 * 100 / spells) / 100 : 0, curve, pips, sources, groups, gameChangers: gc, fastMana: fast, combos, bracket: !combos.length && !gc.length ? '1–2' : !combos.length && gc.length <= 3 && !fast.length ? '3' : gc.length <= 6 && fast.length <= 3 ? '4' : '5'};
  }
  /** Prepara poco a poco el texto en el que se busca, para que la primera búsqueda no tarde. */
  function calienta(i = 0) { const f = Math.min(i + 400, db.cartas.length); for (; i < f; i++) pajar(db.cartas[i]); if (i < db.cartas.length) setTimeout(calienta, 12, i); }
  return {carga, ponReglas, find, near, search, json, esGc, parse, analyze, archidekt, cleanName, calienta, vacio, key, get db() { return db; }, get reglas() { return reglas; }};
})();
if (typeof module !== 'undefined') module.exports = Nucleo;
