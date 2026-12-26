/*
 * Puente de Cuarta Silla (Cloudflare Workers, plan gratuito).
 * La partida sigue en el ordenador de quien crea la mesa. Su launcher se conecta aquí y los demás entran por la misma
 * dirección, sin abrir puertos ni instalar nada. El puente solo pasa mensajes: no entiende la partida ni guarda nada de ella.
 *
 *   /CODIGO/         la mesa, servida por el ordenador de quien la crea
 *   /CODIGO/_ws      conexión de cada jugador       /CODIGO/_mesa   conexión del ordenador que lleva la mesa
 *   /_puente         comprobar la clave
 */
import {DurableObject} from 'cloudflare:workers';

const RUTA = /^\/([A-Za-z0-9]{6,12})(\/.*)?$/, MAX = 1_000_000, JUGADORES = 14;
const CABECERAS = {'X-Content-Type-Options': 'nosniff', 'Referrer-Policy': 'no-referrer', 'Cache-Control': 'no-store', 'X-Robots-Tag': 'noindex'};
const json = (c, o) => new Response(JSON.stringify(o), {status: c, headers: {...CABECERAS, 'Content-Type': 'application/json; charset=utf-8'}});
const pagina = (c, t, h, extra = '') => new Response(`<!doctype html><html lang="es"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">${extra}<title>${t}</title><style>body{margin:0;min-height:100vh;display:grid;place-content:center;padding:24px;box-sizing:border-box;background:#12352c;color:#f2ead9;font:19px/1.45 system-ui,sans-serif}main{max-width:30em}h1{font-size:32px;margin:0 0 8px}p{color:#b9cbc2;margin:8px 0}input,button{font:inherit;padding:10px 14px;border-radius:6px;border:1px solid #578574;background:#0c2620;color:inherit}button{background:#e9ad48;border-color:#e9ad48;color:#24190a;font-weight:700}form{display:flex;gap:8px;flex-wrap:wrap;margin-top:16px}</style></head><body><main>${h}</main></body></html>`, {status: c, headers: {...CABECERAS, 'Content-Type': 'text/html; charset=utf-8', 'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'"}});

const resume = async t => new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(t)));
const hex = b => [...b].map(x => x.toString(16).padStart(2, '0')).join('');
async function igual(a, b) { const [x, y] = await Promise.all([resume(a), resume(b)]); return crypto.subtle.timingSafeEqual(x, y); }
const claveBuena = async (r, env) => (env.PUENTE || '').length >= 12 && igual(r.headers.get('X-Clave') || '', env.PUENTE);
/* Puede abrir mesas quien tenga cuenta en el grupo o la clave del puente */
const cuentaBuena = async (r, env) => { const f = r.headers.get('X-Cuenta'); if (!f || !env.CUENTAS) return false; try { return (await env.CUENTAS.fetch('https://cuentas/api/yo', {method: 'POST', headers: {'X-Ficha': f}, body: '{}'})).status === 200; } catch { return false; } };
/* La versión web se sirve desde otra dirección y necesita permiso para sentarse a una mesa */
const abreA = (r, u, x) => { const o = u.origin.replace('//mesa.', '//jugar.'); if (r.headers.get('Origin') !== o || o === u.origin) return x; const n = new Response(x.body, x); n.headers.set('Access-Control-Allow-Origin', o); n.headers.set('Access-Control-Allow-Headers', 'Content-Type, X-Ficha'); n.headers.set('Access-Control-Max-Age', '86400'); return n; };

export default {
  async fetch(r, env) {
    const u = new URL(r.url), p = u.pathname;
    if (p === '/') {
      const c = (u.searchParams.get('codigo') || '').trim().toUpperCase(); if (/^[A-Z0-9]{6,12}$/.test(c)) return Response.redirect(`${u.origin}/${c}/`, 302);
      return pagina(200, 'Cuarta Silla', '<h1>Cuarta Silla</h1><p>Para entrar en una mesa, abre el enlace que te hayan pasado o escribe su código.</p><form><input name="codigo" aria-label="Código de la mesa" placeholder="Código" autocomplete="off" autocapitalize="characters" required><button>Entrar</button></form>');
    }
    if (p === '/_puente') return await claveBuena(r, env) ? json(200, {puente: 1}) : json(403, {error: 'La clave del puente no es correcta.'});
    const m = RUTA.exec(p); if (!m) return new Response('No existe', {status: 404, headers: CABECERAS});
    const cod = m[1].toUpperCase(); if (!m[2] || m[1] !== cod) return Response.redirect(`${u.origin}/${cod}${m[2] || '/'}${u.search}`, 302);
    if (m[2] === '/_mesa' && !await claveBuena(r, env) && !await cuentaBuena(r, env)) return json(403, {error: 'Entra con tu cuenta para abrir mesas.'});
    const api = m[2].startsWith('/api/'); if (api && r.method === 'OPTIONS') return abreA(r, u, new Response(null, {status: 204}));
    const x = await env.SALA.get(env.SALA.idFromName(cod)).fetch(r); return api ? abreA(r, u, x) : x;
  }
};

/** Una mesa. Duerme cuando nadie habla, sin cortar las conexiones. */
export class Sala extends DurableObject {
  constructor(ctx, env) { super(ctx, env); this.espera = new Map(); this.n = 0; }
  mesa() { return this.ctx.getWebSockets('mesa').find(w => w.readyState === WebSocket.OPEN); }

  async fetch(r) {
    const u = new URL(r.url), p = u.pathname.replace(RUTA, '$2'), ws = r.headers.get('Upgrade') === 'websocket', ip = r.headers.get('CF-Connecting-IP') || '?';
    if (p === '/_mesa') {
      if (!ws) return json(426, {error: 'Falta la conexión.'});
      // El primero que abre un código se queda con él: nadie más puede hacerse pasar por esa mesa
      const llave = r.headers.get('X-Llave') || ''; if (llave.length < 20) return json(400, {error: 'Falta la llave de la mesa.'});
      const h = hex(await resume(llave)), g = await this.ctx.storage.get('llave'); if (g && g !== h) return json(409, {error: 'Ese código de mesa ya lo usa otra persona.'}); if (!g) await this.ctx.storage.put('llave', h);
      for (const w of this.ctx.getWebSockets('mesa')) w.close(4001, 'Sustituida');
      const [a, b] = Object.values(new WebSocketPair()); this.ctx.acceptWebSocket(b, ['mesa']); return new Response(null, {status: 101, webSocket: a});
    }
    const mesa = this.mesa();
    if (p === '/_ws') {
      if (!ws) return json(426, {error: 'Falta la conexión.'}); if (!mesa) return json(503, {error: 'La mesa no está abierta ahora.'});
      if (r.headers.get('Origin') !== u.origin) return json(403, {error: 'Origen no permitido.'});
      const otros = this.ctx.getWebSockets('jugador'); if (otros.length >= JUGADORES) return json(503, {error: 'Hay demasiadas conexiones a esta mesa.'});
      const g = Math.max(0, ...otros.map(w => w.deserializeAttachment()?.g || 0)) + 1, [a, b] = Object.values(new WebSocketPair());
      this.ctx.acceptWebSocket(b, ['jugador', 'g' + g]); b.serializeAttachment({g, ip}); return new Response(null, {status: 101, webSocket: a});
    }
    const post = r.method === 'POST', api = /^\/api\/(entrar|hola|accion)$/.test(p);
    if (post ? !api : r.method !== 'GET' || p.startsWith('/api/')) return json(404, {error: 'No existe'});
    if (!mesa) return p === '/api/hola' ? json(200, {mesa: false}) : p === '/' ? pagina(503, 'Mesa cerrada', '<h1>La mesa no está abierta ahora</h1><p>Avisa a quien la crea para que la abra en su ordenador. Esta página se actualiza sola.</p>', '<meta http-equiv="refresh" content="20">') : json(503, {error: 'La mesa no está abierta ahora.'});
    if (+(r.headers.get('Content-Length') || 0) > MAX || this.espera.size > 60) return json(413, {error: 'Demasiado grande.'});
    const b = post ? await r.text() : ''; if (b.length > MAX) return json(413, {error: 'Demasiado grande.'});
    const i = this.n = this.n % 2e9 + 1, res = await new Promise(ok => {
      const t = setTimeout(() => { this.espera.delete(i); ok(json(504, {error: 'La mesa no responde.'})); }, 25_000);
      this.espera.set(i, x => { clearTimeout(t); this.espera.delete(i); ok(x); });
      mesa.send(`0\n${ip}\n${JSON.stringify({i, u: p + u.search, f: r.headers.get('X-Ficha') || '', b: post ? b : undefined, z: 1})}`);
    });
    return res;
  }

  webSocketMessage(ws, m) {
    if (this.ctx.getTags(ws).includes('mesa')) {
      if (typeof m === 'string' || m.byteLength < 12) return; const v = new DataView(m), g = v.getUint32(0);
      if (g) { this.ctx.getWebSockets('g' + g)[0]?.send(m.slice(4)); return; }
      const c = v.getUint16(8), gz = v.getUint8(10), n = v.getUint8(11), tipo = new TextDecoder().decode(m.slice(12, 12 + n)), f = this.espera.get(v.getUint32(4)); if (!f) return;
      if (c === 302) return f(new Response(null, {status: 302, headers: {...CABECERAS, Location: tipo, 'Cache-Control': 'private, max-age=86400'}}));
      const h = {...CABECERAS, 'Content-Type': tipo, 'Content-Security-Policy': "default-src 'self'; connect-src 'self' ws: wss:; style-src 'self' 'unsafe-inline'; img-src 'self' data: https://cards.scryfall.io; frame-ancestors 'none'"};
      if (/^font|svg/.test(tipo)) h['Cache-Control'] = 'public, max-age=604800'; if (gz) h['Content-Encoding'] = 'gzip';
      return f(new Response(c === 204 || c === 304 ? null : m.slice(12 + n), {status: c, headers: h, encodeBody: gz ? 'manual' : 'automatic'}));
    }
    const mesa = this.mesa(), d = ws.deserializeAttachment(); if (!mesa) return ws.close(4000, 'La mesa se ha cerrado'); if (typeof m !== 'string' || m.length > MAX) return;
    mesa.send(`${d.g}\n${d.ip}\n${m}`);
  }
  webSocketClose(ws, c) {
    try { ws.close(c === 1005 || c === 1006 ? 1000 : c); } catch { }
    if (!this.ctx.getTags(ws).includes('mesa') || this.mesa()) return;
    for (const w of this.ctx.getWebSockets('jugador')) w.close(4000, 'La mesa se ha cerrado'); for (const f of [...this.espera.values()]) f(json(503, {error: 'La mesa se ha cerrado.'}));
  }
  webSocketError(ws) { this.webSocketClose(ws, 1011); }
}
