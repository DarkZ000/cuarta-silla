/*
 * Cuentas de Cuarta Silla y su versión web (Cloudflare Workers, plan gratuito).
 * Guarda lo mínimo: nombre, contraseña irreconocible, mazos y qué mesa tiene abierta cada uno. La contraseña no llega
 * aquí: cada aparato la convierte antes en una llave (PBKDF2, 600.000 vueltas) y de esa llave solo se guarda un resumen.
 * Va en una dirección distinta de las mesas a propósito: una mesa la sirve el ordenador de otra persona y no debe poder leer esto.
 */
import {DurableObject} from 'cloudflare:workers';

const REPO = 'DarkZ000/cuarta-silla', DIA = 86400e3, MAX = 1_500_000, MAZOS = 300;
const BASE = {'X-Content-Type-Options': 'nosniff', 'Referrer-Policy': 'no-referrer', 'Cache-Control': 'no-store', 'X-Robots-Tag': 'noindex'};
// Sin cookies: cada petición lleva su llave, así que no hay peligro en que la hagan el launcher o la app
const CORS = {'Access-Control-Allow-Origin': '*', 'Access-Control-Allow-Headers': 'Content-Type, X-Ficha', 'Access-Control-Max-Age': '86400'};
const json = (c, o) => new Response(JSON.stringify(o), {status: c, headers: {...BASE, ...CORS, 'Content-Type': 'application/json; charset=utf-8'}});
class No extends Error { constructor(c, m) { super(m); this.c = c; } }
const hex = b => [...new Uint8Array(b)].map(x => x.toString(16).padStart(2, '0')).join('');
const resume = async t => hex(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(t)));
const azar = n => { let r = ''; while (r.length < n) for (const x of crypto.getRandomValues(new Uint8Array(n * 2))) if (x < 248 && r.length < n) r += 'ABCDEFGHJKMNPQRSTUVWXYZ23456789'[x % 31]; return r; };
const clave = n => n.normalize('NFC').toLowerCase();

// ---------- versión web: los mismos ficheros de la última versión publicada en GitHub ----------
const PROPIOS = new Set(['nucleo.js', 'movil.js', 'web.js']), COMUNES = /^(app\.js|cuenta\.js|estilo\.css|icono\.svg|reglas\.json|cambios\.json|alegreya-[a-z0-9-]+\.woff2)$/;
const TIPO = {js: 'text/javascript; charset=utf-8', css: 'text/css; charset=utf-8', svg: 'image/svg+xml', json: 'application/json; charset=utf-8', woff2: 'font/woff2'};
let ult = {v: '', t: 0};
const trae = (u, ttl) => fetch(u, {cf: {cacheTtl: ttl, cacheEverything: true}, headers: {'User-Agent': 'CuartaSilla'}});
async function version(env) {
  if (env.VERSION) return env.VERSION; if (Date.now() - ult.t < 300e3) return ult.v;
  const r = await trae(`https://github.com/${REPO}/releases/latest/download/version.json`, 300); if (r.ok) { const v = String((await r.json()).version || ''); if (/^\d+\.\d+\.\d+$/.test(v)) ult = {v, t: Date.now()}; } return ult.v;
}
const origen = (env, v, p) => env.FUENTE ? `${env.FUENTE}/${p}` : p === 'cartas.json.gz' ? `https://github.com/${REPO}/releases/download/v${v}/${p}` : `https://raw.githubusercontent.com/${REPO}/v${v}/${p}`;
async function web(u, env) {
  const v = await version(env), mesa = u.origin.replace('//jugar.', '//mesa.'); let m;
  if (u.pathname === '/') {
    const r = v && await trae(origen(env, v, 'movil/web/index.html'), 3600), t = r?.ok ? await r.text() : ''; if (!t.includes('cuenta.js')) return new Response('Cuarta Silla: la versión web todavía no está lista. Vuelve en unos minutos.', {status: 503, headers: {...BASE, 'Content-Type': 'text/plain; charset=utf-8', 'Retry-After': '120'}});
    const h = t.replace(/<meta http-equiv="Content-Security-Policy"[^>]*>/, '').replace('<script src="nucleo.js">', '<script src="web.js"></script><script src="nucleo.js">').replace(/(src|href)="([\w.-]+\.(?:js|css|svg))"/g, `$1="/v${v}/$2"`);
    return new Response(h, {headers: {...BASE, 'Content-Type': 'text/html; charset=utf-8', 'Content-Security-Policy': `default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: https://api.scryfall.com https://cards.scryfall.io; connect-src 'self' https://api.scryfall.com ${mesa}; base-uri 'none'; form-action 'none'; frame-ancestors 'none'`}});
  }
  if (u.pathname === '/img') {
    const s = u.searchParams.get('set') || '', n = u.searchParams.get('num') || ''; if (!/^[a-z0-9_]{2,8}$/.test(s) || !/^[A-Za-z0-9★†-]{1,12}$/.test(n)) return new Response(null, {status: 404});
    return new Response(null, {status: 302, headers: {Location: `https://api.scryfall.com/cards/${s}/${encodeURIComponent(n.toLowerCase())}?format=image&version=normal${u.searchParams.get('back') ? '&face=back' : ''}`, 'Cache-Control': 'public, max-age=604800'}});
  }
  if (/^\/(cartas|reglas|cambios)\.json$/.test(u.pathname)) return new Response(null, {status: 302, headers: {Location: `/v${v}${u.pathname}`, 'Cache-Control': 'max-age=300'}});
  if (!(m = /^\/v(\d+\.\d+\.\d+)\/([\w.-]+)$/.exec(u.pathname))) return new Response('No existe', {status: 404, headers: BASE});
  const f = m[2], fijo = {...BASE, 'Cache-Control': 'public, max-age=31536000, immutable', 'Content-Type': TIPO[f.split('.').pop()] || 'text/plain'};
  if (f === 'cartas.json') { const r = await trae(origen(env, m[1], 'cartas.json.gz'), 31536000); return r.ok ? new Response(r.body, {headers: {...fijo, 'Content-Encoding': 'gzip'}, encodeBody: 'manual'}) : new Response(null, {status: 503}); }
  if (!PROPIOS.has(f) && !COMUNES.test(f)) return new Response('No existe', {status: 404, headers: BASE});
  const r = await trae(origen(env, m[1], (PROPIOS.has(f) ? 'movil/web/' : 'web/') + f), 31536000); if (!r.ok) return new Response(null, {status: r.status === 404 ? 404 : 503});
  return new Response(f === 'movil.js' ? (await r.text()).replaceAll('%VERSION%', m[1]) : r.body, {headers: fijo});
}

export default {
  async fetch(r, env) {
    const u = new URL(r.url), api = /^\/api\/([a-z]+)$/.exec(u.pathname);
    try {
      if (!api) return r.method === 'GET' || r.method === 'HEAD' ? await web(u, env) : new Response(null, {status: 405});
      if (r.method === 'OPTIONS') return new Response(null, {status: 204, headers: CORS});
      if (api[1] === 'archidekt') { // su web no deja que la lean otras páginas
        const i = u.searchParams.get('id') || ''; if (!/^\d{1,12}$/.test(i)) return json(400, {error: 'Falta el mazo.'}); const a = await fetch(`https://archidekt.com/api/decks/${i}/`, {headers: {'User-Agent': 'CuartaSilla', Accept: 'application/json'}}); return new Response(a.body, {status: a.status, headers: {...BASE, 'Content-Type': 'application/json'}});
      }
      if (r.method !== 'POST') return json(405, {error: 'Solo POST'}); const t = await r.text(); if (t.length > MAX) return json(413, {error: 'Demasiado grande.'}); let b; try { b = JSON.parse(t || '{}'); } catch { return json(400, {error: 'Petición ilegible.'}); }
      // La clave del puente solo sirve para crear la primera cuenta, la de quien lo puso en marcha
      if (api[1] === 'registro' && b.puente) { const p = await env.MESA.fetch('https://mesa/_puente', {headers: {'X-Clave': String(b.puente)}}); b.dueno = p.status === 200; } else delete b.dueno;
      const x = await env.GRUPO.get(env.GRUPO.idFromName('grupo')).pide(api[1], b, (r.headers.get('X-Ficha') || '').slice(0, 100), r.headers.get('CF-Connecting-IP') || '?'); return json(x.c, x.j);
    } catch (e) { console.error(e); return json(500, {error: 'El servicio de cuentas ha fallado. Prueba en un momento.'}); }
  }
};

export class Grupo extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env); this.q = (s, ...p) => ctx.storage.sql.exec(s, ...p).toArray(); this.fallos = new Map();
    ctx.storage.sql.exec(`CREATE TABLE IF NOT EXISTS usuarios (id INTEGER PRIMARY KEY, clave TEXT UNIQUE NOT NULL, nombre TEXT NOT NULL, sal TEXT NOT NULL, hash TEXT NOT NULL, admin INTEGER NOT NULL DEFAULT 0, creado INTEGER NOT NULL, rev INTEGER NOT NULL DEFAULT 0, codigo TEXT NOT NULL DEFAULT '', mesa TEXT NOT NULL DEFAULT '', visto INTEGER NOT NULL DEFAULT 0);
      CREATE TABLE IF NOT EXISTS sesiones (hash TEXT PRIMARY KEY, usuario INTEGER NOT NULL, vista INTEGER NOT NULL);
      CREATE TABLE IF NOT EXISTS invitaciones (hash TEXT PRIMARY KEY, usuario INTEGER NOT NULL DEFAULT 0, usos INTEGER NOT NULL, caduca INTEGER NOT NULL);
      CREATE TABLE IF NOT EXISTS mazos (usuario INTEGER NOT NULL, n TEXT NOT NULL, r INTEGER NOT NULL, m TEXT, PRIMARY KEY (usuario, n));`);
  }
  async pide(op, b, ficha, ip) {
    try {
      const f = Object.hasOwn(Grupo.OPS, op) ? Grupo.OPS[op] : null; if (!f) throw new No(404, 'No existe'); let yo = null;
      if (f.con !== false) {
        const h = ficha && await resume(ficha), s = h && this.q('SELECT s.usuario, s.vista, u.* FROM sesiones s JOIN usuarios u ON u.id = s.usuario WHERE s.hash = ?', h)[0]; if (!s || Date.now() - s.vista > 200 * DIA) throw new No(401, 'Tu sesión ha caducado. Vuelve a entrar.');
        if (Date.now() - s.vista > DIA) this.q('UPDATE sesiones SET vista = ? WHERE hash = ?', Date.now(), h); yo = {...s, sesion: h};
      }
      return {c: 200, j: await f.call(this, b, yo, ip)};
    } catch (e) { if (e instanceof No) return {c: e.c, j: {error: e.message}}; throw e; }
  }
  // ---- intentos fallidos ----
  frena(k, max) { const f = this.fallos.get(k), t = Date.now(); if (f && t - f.t < 600e3 && f.n >= max) throw new No(429, 'Demasiados intentos. Espera diez minutos.'); }
  falla(...ks) { const t = Date.now(); if (this.fallos.size > 2000) this.fallos.clear(); for (const k of ks) { const f = this.fallos.get(k); if (f && t - f.t < 600e3) f.n++; else this.fallos.set(k, {n: 1, t}); } }
  async sesion(id) {
    const t = azar(40); this.q('INSERT INTO sesiones VALUES (?, ?, ?)', await resume(t), id, Date.now()); this.q('DELETE FROM sesiones WHERE usuario = ? AND hash NOT IN (SELECT hash FROM sesiones WHERE usuario = ? ORDER BY vista DESC LIMIT 20)', id, id);
    const u = this.q('SELECT nombre, admin FROM usuarios WHERE id = ?', id)[0]; return {token: t, usuario: u.nombre, admin: !!u.admin};
  }
  llave(b) { if (!/^[0-9a-f]{64}$/.test(b.llave || '')) throw new No(400, 'Falta la contraseña.'); return b.llave; }
  async invitacion(c, usuario) { const h = await resume(String(c || '').trim().toUpperCase()), i = this.q('SELECT * FROM invitaciones WHERE hash = ?', h)[0]; return i && i.usos > 0 && i.caduca > Date.now() && !!i.usuario === !!usuario && (!usuario || i.usuario === usuario) ? i : null; }

  static OPS = {
    async registro(b, _, ip) {
      this.frena('ip ' + ip, 15); const n = String(b.nombre || '').normalize('NFC').replace(/\s+/g, ' ').trim(), l = this.llave(b);
      if (!/^[\p{L}\p{N}][\p{L}\p{N} ._-]{1,23}$/u.test(n)) throw new No(400, 'El nombre debe tener entre 2 y 24 letras o números.');
      const primera = !this.q('SELECT 1 FROM usuarios LIMIT 1').length, i = b.dueno && primera ? null : await this.invitacion(b.invitacion, 0);
      if (!i && !(b.dueno && primera)) { this.falla('ip ' + ip); throw new No(403, primera ? 'La primera cuenta la crea quien puso en marcha el puente, desde su launcher.' : 'Esa invitación no vale o ha caducado. Pide otra.'); }
      if (this.q('SELECT 1 FROM usuarios WHERE clave = ?', clave(n)).length) throw new No(409, 'Ya hay alguien con ese nombre. Elige otro.'); if (this.q('SELECT count(*) c FROM usuarios')[0].c >= 60) throw new No(403, 'El grupo está lleno.');
      const sal = azar(20), hash = await resume(sal + l);
      // Sin esperas entre comprobar y guardar, para que dos altas a la vez no se pisen
      if (this.q('SELECT 1 FROM usuarios WHERE clave = ?', clave(n)).length) throw new No(409, 'Ya hay alguien con ese nombre. Elige otro.'); if (i && !this.q('UPDATE invitaciones SET usos = usos - 1 WHERE hash = ? AND usos > 0 RETURNING hash', i.hash).length) throw new No(403, 'Esa invitación ya se ha gastado.');
      const id = this.q('INSERT INTO usuarios (clave, nombre, sal, hash, admin, creado) VALUES (?, ?, ?, ?, ?, ?) RETURNING id', clave(n), n, sal, hash, i ? 0 : 1, Date.now())[0].id; return this.sesion(id);
    },
    async entra(b, _, ip) {
      const c = clave(String(b.nombre || '').replace(/\s+/g, ' ').trim()), l = this.llave(b); this.frena('ip ' + ip, 25); this.frena('u ' + c, 10); const u = this.q('SELECT * FROM usuarios WHERE clave = ?', c)[0];
      if (await resume((u?.sal || 'x') + l) !== (u?.hash || '')) { this.falla('ip ' + ip, 'u ' + c); throw new No(403, 'El nombre o la contraseña no son correctos.'); } this.fallos.delete('u ' + c); return this.sesion(u.id);
    },
    async restablece(b, _, ip) {
      this.frena('ip ' + ip, 15); const u = this.q('SELECT * FROM usuarios WHERE clave = ?', clave(String(b.nombre || '').trim()))[0], l = this.llave(b), i = u && await this.invitacion(b.codigo, u.id); if (!i) { this.falla('ip ' + ip); throw new No(403, 'Ese enlace no vale o ha caducado. Pide otro.'); }
      const sal = azar(20), hash = await resume(sal + l); this.q('DELETE FROM invitaciones WHERE usuario = ?', u.id); this.q('UPDATE usuarios SET sal = ?, hash = ? WHERE id = ?', sal, hash, u.id); this.q('DELETE FROM sesiones WHERE usuario = ?', u.id); this.fallos.delete('u ' + u.clave); return this.sesion(u.id);
    },
    async cambiaclave(b, yo) {
      this.frena('u ' + yo.clave, 10); if (await resume(yo.sal + String(b.vieja || '')) !== yo.hash) { this.falla('u ' + yo.clave); throw new No(403, 'La contraseña actual no es correcta.'); }
      const sal = azar(20), hash = await resume(sal + this.llave(b)); this.q('UPDATE usuarios SET sal = ?, hash = ? WHERE id = ?', sal, hash, yo.id); this.q('DELETE FROM sesiones WHERE usuario = ? AND hash <> ?', yo.id, yo.sesion); return {ok: 1};
    },
    yo(b, yo) { return {usuario: yo.nombre, admin: !!yo.admin}; },
    sale(b, yo) { this.q('DELETE FROM sesiones WHERE hash = ?', yo.sesion); return {ok: 1}; },
    async borracuenta(b, yo) {
      if (await resume(yo.sal + this.llave(b)) !== yo.hash) throw new No(403, 'La contraseña no es correcta.'); if (yo.admin && this.q('SELECT count(*) c FROM usuarios')[0].c > 1) throw new No(409, 'Eres quien administra el grupo. Mientras haya más gente, tu cuenta no se puede borrar.');
      for (const t of ['sesiones', 'mazos', 'invitaciones']) this.q(`DELETE FROM ${t} WHERE usuario = ?`, yo.id); this.q('DELETE FROM usuarios WHERE id = ?', yo.id); return {ok: 1};
    },
    // ---- quien administra ----
    async invita(b, yo) {
      if (!yo.admin) throw new No(403, 'Las invitaciones las crea quien administra el grupo.'); this.q('DELETE FROM invitaciones WHERE caduca < ?', Date.now()); let u = 0;
      if (b.nombre) { u = this.q('SELECT id FROM usuarios WHERE clave = ?', clave(String(b.nombre)))[0]?.id; if (!u) throw new No(404, 'No hay nadie con ese nombre.'); this.q('DELETE FROM invitaciones WHERE usuario = ?', u); }
      const c = azar(12), d = u ? 2 : 14; this.q('INSERT INTO invitaciones VALUES (?, ?, ?, ?)', await resume(c), u, u ? 1 : 10, Date.now() + d * DIA); return {codigo: c, dias: d, usos: u ? 1 : 10};
    },
    // ---- mazos ----
    /** Devuelve lo que ha cambiado desde «desde» y guarda los cambios que no pisen los de otro aparato. */
    sinc(b, yo) {
      const l = this.q('SELECT n, r, m FROM mazos WHERE usuario = ? AND r > ? ORDER BY r LIMIT 400', yo.id, b.desde | 0).map(x => ({n: x.n, r: x.r, m: x.m === null ? null : JSON.parse(x.m)})), ok = {}, no = [], rev0 = yo.rev; let rev = yo.rev;
      for (const c of Array.isArray(b.cambios) ? b.cambios.slice(0, 60) : []) {
        const n = String(c?.n || '').slice(0, 100), v = n && this.q('SELECT r, m FROM mazos WHERE usuario = ? AND n = ?', yo.id, n)[0]; if (!n || v && v.m !== null && v.r !== (c.b | 0)) { no.push(n); continue; }
        let m = null; if (c.m) { m = JSON.stringify(c.m); if (typeof c.m !== 'object' || m.length > 60_000) throw new No(400, `El mazo «${n}» es demasiado grande.`); if (!v && this.q('SELECT count(*) c FROM mazos WHERE usuario = ? AND m IS NOT NULL', yo.id)[0].c >= MAZOS) throw new No(409, `Tu cuenta admite ${MAZOS} mazos.`); } else if (!v || v.m === null) { ok[n] = v?.r || 0; continue; }
        this.q('INSERT INTO mazos VALUES (?, ?, ?, ?) ON CONFLICT (usuario, n) DO UPDATE SET r = excluded.r, m = excluded.m', yo.id, n, ++rev, m); ok[n] = rev;
      }
      if (rev !== rev0) this.q('UPDATE usuarios SET rev = ? WHERE id = ?', rev, yo.id); return {rev: rev0, l, ok, no};
    },
    // ---- el grupo y sus mesas ----
    grupo(b, yo) {
      const t = Date.now(); return {l: this.q('SELECT nombre, codigo, mesa, visto FROM usuarios WHERE id <> ? ORDER BY clave', yo.id).map(u => { const m = u.mesa && t - u.visto < 150e3 ? JSON.parse(u.mesa) : null; return {nombre: u.nombre, codigo: m ? u.codigo : '', estado: m ? m.jugando ? 'jugando' : 'abierta' : 'nada', sillas: m?.sillas || [], plazas: m?.plazas || 6}; })};
    },
    presencia(b, yo) {
      const c = String(b.codigo || ''); if (c && !/^[A-Z0-9]{6,12}$/.test(c)) throw new No(400, 'Código raro.');
      this.q('UPDATE usuarios SET codigo = ?, mesa = ?, visto = ? WHERE id = ?', c, c ? JSON.stringify({jugando: !!b.jugando, plazas: Math.min(10, b.plazas | 0 || 6), sillas: (Array.isArray(b.sillas) ? b.sillas : []).slice(0, 10).map(x => String(x).slice(0, 24))}) : '', Date.now(), yo.id); return {ok: 1};
    }
  };
}
for (const k of ['registro', 'entra', 'restablece']) Grupo.OPS[k].con = false;
