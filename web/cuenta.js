'use strict';
/* La cuenta del grupo: mazos iguales en todos los aparatos y las mesas de los demás a la vista. Sirve igual en el launcher, en la app y en la web */
const Cuenta = (() => {
  let s = null, sinc = {rev: 0, m: {}}, grupo = [], miradoG = 0, curso = null, ultima = 0, error = '', cargada = false, tS, tP;
  const enc = new TextEncoder(), hex = b => [...new Uint8Array(b)].map(x => x.toString(16).padStart(2, '0')).join('');
  /* La contraseña no sale de aquí: se convierte en una llave que cuesta mucho adivinar */
  async function llave(nombre, clave) { const k = await crypto.subtle.importKey('raw', enc.encode(clave.normalize('NFC')), 'PBKDF2', false, ['deriveBits']); return hex(await crypto.subtle.deriveBits({name: 'PBKDF2', hash: 'SHA-256', salt: enc.encode('cuartasilla:' + nombre.normalize('NFC').replace(/\s+/g, ' ').trim().toLowerCase()), iterations: 600000}, k, 256)); }
  async function nube(op, b = {}) {
    const url = `${st.nube}/api/${op}`, t = s?.token || ''; let c, j;
    if (M) { const r = await M.nube(url, t, JSON.stringify(b)); c = r.c; try { j = JSON.parse(r.t); } catch { } }
    else try { const r = await fetch(url, {method: 'POST', headers: {'Content-Type': 'application/json', 'X-Ficha': t}, body: JSON.stringify(b)}); c = r.status; j = await r.json(); } catch { }
    if (!c || !j) throw new Error('No llego al servicio de cuentas. Comprueba tu conexión.');
    if (c === 401 && s) { await pon(null); pinta(); throw new Error('Tu sesión ha caducado. Vuelve a entrar en Ajustes.'); } if (c !== 200) throw Object.assign(new Error(j.error || 'El servicio de cuentas ha fallado.'), {c}); return j;
  }
  async function pon(x, limpia = true) { s = x; if (limpia) sinc = {rev: 0, m: {}}; if (!x) grupo = []; await api('sesion', {sesion: x, sinc}); st = await api('status'); }

  // ---- mazos ----
  const orden = o => Object.fromEntries(Object.entries(o || {}).sort(([a], [b]) => a < b ? -1 : 1)), justo = d => ({name: d.name, source: d.source || '', commander: [...d.commander || []].sort(), main: orden(d.main), side: orden(d.side)});
  /* Resumen corto para saber si un mazo ha cambiado */
  function huella(d) { const t = JSON.stringify(justo(d)); let a = 0xdeadbeef, b = 0x41c6ce57; for (let i = 0; i < t.length; i++) { const c = t.charCodeAt(i); a = Math.imul(a ^ c, 2654435761); b = Math.imul(b ^ c, 1597334677); } a = Math.imul(a ^ a >>> 16, 2246822507) ^ Math.imul(b ^ b >>> 13, 3266489909); b = Math.imul(b ^ b >>> 16, 2246822507) ^ Math.imul(a ^ a >>> 13, 3266489909); return (b >>> 0).toString(36) + (a >>> 0).toString(36); }
  async function locales() { const r = new Map(); for (const d of await api('todos')) r.set(d.name, {file: d.file, d, h: huella(d)}); return r; }
  const guardaSinc = () => api('sesion', {sinc});
  async function pasada() {
    if (dirty) await guardar(true); const L = await locales(), B = sinc.m, abierto = view.startsWith('mazo/') && deck?.file; let toca = false, espera = false, copias = 0;
    // Si de golpe no queda ningún mazo, lo más probable es que algo haya ido mal en este aparato: se recuperan en vez de borrarlos de la cuenta
    if (!L.size && Object.keys(B).length > 1) { sinc = {rev: 0, m: {}}; return pasada(); }
    const r = await nube('sinc', {desde: sinc.rev});
    const escribe = async (n, m, x) => { const g = await api('deck', {...m, file: x?.file || ''}), d = await api('deck?file=' + encodeURIComponent(g.file)), h = huella(d); L.set(d.name, {file: g.file, d, h}); toca = true; return h; };
    for (const c of r.l) {
      const b = B[c.n], x = L.get(c.n); if (b && c.r <= b.r) continue; if (x && x.file === abierto) { espera = true; continue; }
      if (!c.m) { if (x && b && x.h === b.h) { await api('delete', {file: x.file}); L.delete(c.n); delete B[c.n]; toca = true; } else if (x) B[c.n] = {r: c.r, h: ''}; else delete B[c.n]; continue; }
      if (x && huella(c.m) === x.h) { B[c.n] = {r: c.r, h: x.h}; continue; }
      if (x && !(b && x.h === b.h)) { // cambiado en los dos sitios: no se pierde ninguno
        let i = 1, n; do n = `${c.n.slice(0, 60)} (otra copia${i > 1 ? ' ' + i : ''})`; while (L.has(n) && ++i); await escribe(n, {...x.d, name: n}); copias++;
      }
      B[c.n] = {r: c.r, h: await escribe(c.n, c.m, x)};
    }
    if (!espera) sinc.rev = r.rev;
    const cam = []; for (const [n, x] of L) if (B[n]?.h !== x.h) cam.push({n, b: B[n]?.r || 0, m: justo(x.d)}); for (const n in B) if (!L.has(n)) cam.push({n, b: B[n].r, m: null});
    for (let i = 0; i < cam.length; i += 20) { const t = cam.slice(i, i + 20), v = await nube('sinc', {desde: 1e9, cambios: t}); for (const c of t) if (c.n in v.ok) { if (c.m) B[c.n] = {r: v.ok[c.n], h: L.get(c.n).h}; else delete B[c.n]; } else espera = true; }
    await guardaSinc(); ultima = Date.now(); if (copias) aviso(copias === 1 ? 'Un mazo tenía cambios en dos aparatos. He guardado los dos.' : `${copias} mazos tenían cambios en dos aparatos. He guardado las dos versiones.`); if (toca && view === 'mazos') await mazos();
  }
  function sincroniza() { return curso ||= (async () => { try { if (s && st.cards) { await pasada(); error = ''; } } catch (e) { error = e.message; throw e; } finally { curso = null; pintaSinc(); } })(); }
  const pronto = (ms = 4000) => { clearTimeout(tS); tS = setTimeout(() => { if (s && !document.hidden) sincroniza().catch(() => {}); clearTimeout(tS); tS = setTimeout(pronto, 180e3, 0); }, ms); };

  // ---- grupo ----
  /** Los demás, con su mesa si la tienen abierta. */
  async function gente() { if (!s) return []; if (Date.now() - miradoG > 14000) { miradoG = Date.now(); try { grupo = (await nube('grupo')).l.map(a => ({...a, grupo: true, enlace: a.codigo ? `${st.nube.replace('//jugar.', '//mesa.')}/${a.codigo}/` : ''})); } catch { /* se queda lo último que se supo */ } } return grupo; }

  // ---- pantallas ----
  const campo = (id, t, x = '') => `<label for="${id}" style="margin-top:12px">${t}</label><input id="${id}" ${x}>`, claveN = 'type="password" autocomplete="new-password" minlength="8"';
  const codigoDe = t => { t = t.trim(); const m = /#invita=([A-Za-z0-9]+)/.exec(t); return (m ? m[1] : t).toUpperCase(); };
  const mira = (id, m) => { const e = $(id); if (!e.value.trim()) { e.focus(); throw new Error(m); } return e.value; };
  async function espera(b, f) { const t = b.textContent; b.disabled = true; b.textContent = 'Un momento…'; try { return await f(); } finally { b.disabled = false; b.textContent = t; } }
  async function dentro(r, d) { await pon({usuario: r.usuario, token: r.token, admin: r.admin}); if (!st.player) await api('settings', {player: r.usuario}); st = await api('status'); d.close(); miradoG = 0; pinta(); aviso(`Hola, ${r.usuario}.`); sincroniza().catch(e => aviso(e.message)); miraAmigos(); }
  function entrar() {
    dialogo(`<h2>Entrar</h2>${campo('cn', 'Nombre', 'maxlength="24" autocomplete="username" autocapitalize="off"')}${campo('cc', 'Contraseña', 'type="password" autocomplete="current-password"')}<p class="soft small" style="margin-top:10px">¿La has olvidado? Pide un enlace nuevo a quien administra el grupo.</p><div class="row end"><button data-d="cerrar">Cancelar</button><button data-d="nueva">Crear cuenta</button><button class="main" data-d="ok">Entrar</button></div>`, {
      nueva: d => { d.close(); crear(); }, ok: async (d, b) => { const n = mira('#cn', 'Escribe tu nombre.'), c = mira('#cc', 'Escribe tu contraseña.'); await espera(b, async () => dentro(await nube('entra', {nombre: n, llave: await llave(n, c)}), d)); }}); intro('cc');
  }
  const intro = id => { $('#' + id).onkeydown = e => { if (e.key === 'Enter') $('#dialogo [data-d=ok]').click(); }; };
  function dos() { const c = mira('#cc', 'Elige una contraseña.'); if (c.length < 8) { $('#cc').focus(); throw new Error('La contraseña debe tener al menos 8 caracteres.'); } if (c !== $('#c2').value) { $('#c2').focus(); throw new Error('Las dos contraseñas no coinciden.'); } return c; }
  async function crear(cod = '') {
    const pue = !cod && st.puente?.clave;
    dialogo(`<h2>Crear cuenta</h2><p class="soft">Tus mazos te seguirán a cualquier aparato y verás las mesas de tus amigos.</p>${cod || pue ? '' : campo('ci', 'Invitación', 'autocomplete="off" autocapitalize="characters" placeholder="El enlace o el código que te han pasado"')}${campo('cn', 'Nombre', 'maxlength="24" autocomplete="username" placeholder="El que verán tus amigos"')}${campo('cc', 'Contraseña', claveN)}${campo('c2', 'Repite la contraseña', claveN)}<p class="soft small" style="margin-top:10px">Al menos 8 caracteres. No uses la de otro sitio.</p>${pue ? '<details class="unir"><summary>Tengo una invitación</summary><input id="ci" aria-label="Invitación" autocomplete="off"></details>' : ''}<div class="row end"><button data-d="cerrar">Cancelar</button><button class="main" data-d="ok">Crear cuenta</button></div>`, {
      ok: async (d, b) => { const i = cod || codigoDe($('#ci')?.value || ''); if (!i && !pue) { $('#ci').focus(); throw new Error('Pega la invitación.'); } const n = mira('#cn', 'Escribe tu nombre.'), c = dos(); await espera(b, async () => dentro(await nube('registro', {nombre: n, llave: await llave(n, c), ...(i ? {invitacion: i} : {puente: (await api('invitacion')).t.split('#')[1]})}), d)); }}); intro('c2');
  }
  function restablece(nombre, codigo) {
    dialogo(`<h2>Contraseña nueva</h2><p>Para la cuenta de <b>${esc(nombre)}</b>.</p>${campo('cc', 'Contraseña', claveN)}${campo('c2', 'Repite la contraseña', claveN)}<div class="row end"><button data-d="cerrar">Cancelar</button><button class="main" data-d="ok">Guardar y entrar</button></div>`, {ok: async (d, b) => { const c = dos(); await espera(b, async () => dentro(await nube('restablece', {nombre, codigo, llave: await llave(nombre, c)}), d)); }}); intro('c2');
  }
  function cambiar() {
    dialogo(`<h2>Cambiar contraseña</h2>${campo('cv', 'Contraseña actual', 'type="password" autocomplete="current-password"')}${campo('cc', 'Contraseña nueva', claveN)}${campo('c2', 'Repite la nueva', claveN)}<p class="soft small" style="margin-top:10px">Los demás aparatos tendrán que volver a entrar.</p><div class="row end"><button data-d="cerrar">Cancelar</button><button class="main" data-d="ok">Cambiar</button></div>`, {ok: async (d, b) => { const v = mira('#cv', 'Escribe la contraseña actual.'), c = dos(); await espera(b, async () => { await nube('cambiaclave', {vieja: await llave(s.usuario, v), llave: await llave(s.usuario, c)}); d.close(); aviso('Contraseña cambiada.'); }); }}); intro('c2');
  }
  const enlace = (t, d) => dialogo(`<h2>${t}</h2><p>${d.p}</p><input id="cl" readonly value="${esc(d.u)}" aria-label="Enlace"><div class="row end"><button data-d="cerrar">Cerrar</button><button class="main" data-d="ok">${M ? 'Compartir' : 'Copiar enlace'}</button></div>`, {ok: async () => { if (M) M.comparte(d.u, t); else await copiar(d.u, 'Enlace copiado.'); }});
  async function olvido() {
    const l = (await nube('grupo')).l; if (!l.length) throw new Error('Todavía no hay nadie más en el grupo.');
    dialogo(`<h2>¿Quién ha olvidado su contraseña?</h2><label for="cq">Persona</label><select id="cq">${l.map(a => `<option>${esc(a.nombre)}</option>`).join('')}</select><div class="row end"><button data-d="cerrar">Cancelar</button><button class="main" data-d="ok">Crear enlace</button></div>`, {ok: async d => { const n = $('#cq').value, r = await nube('invita', {nombre: n}); d.close(); enlace('Enlace para ' + n, {u: `${st.nube}/#clave=${encodeURIComponent(n)}:${r.codigo}`, p: `Pásaselo solo a ${esc(n)}: con él se elige una contraseña nueva. Vale una vez, durante ${r.dias} días.`}); }});
  }
  const cuando = () => error ? `<span class="err">${esc(error)}</span>` : curso ? 'Sincronizando…' : ultima ? `Mazos sincronizados a las ${new Date(ultima).toLocaleTimeString('es', {hour: '2-digit', minute: '2-digit'})}.` : 'Tus mazos se sincronizan solos.';
  const pintaSinc = () => { const e = $('#csin'); if (e) e.innerHTML = cuando(); };
  const bloque = () => `<section class="set" id="cuenta"><h2>Tu cuenta</h2><div>${s ? `<p>Has entrado como <b>${esc(s.usuario)}</b>.<br><span class="soft small" id="csin">${cuando()}</span></p><div class="row">${s.admin ? '<button class="main" data-cu="invita">Invitar amigos</button>' : ''}<button data-cu="sinc">Sincronizar ahora</button><button data-cu="clave">Cambiar contraseña</button>${s.admin ? '<button data-cu="olvido">Alguien ha olvidado la suya</button>' : ''}<button data-cu="sale">Salir</button></div>` : '<p>Con una cuenta, tus mazos te siguen a cualquier aparato, ves las mesas abiertas de tus amigos y las tuyas funcionan desde cualquier sitio.</p><div class="row"><button class="main" data-cu="entra">Entrar</button><button data-cu="crea">Crear cuenta</button></div>'}</div></section>`;
  /** Aviso corto para Jugar cuando aún no se ha entrado. */
  const invita = () => s || !cargada ? '' : '<p class="nota cta">Entra con tu cuenta y verás aquí las mesas de tus amigos. <button data-cu="entra">Entrar</button> <button class="plain" data-cu="crea">Crear cuenta</button></p>';
  function pinta() { if (view === 'ajustes') (M ? M.ajustes : ajustes)(); else if (view.startsWith('jugar')) (M ? M.jugar() : jugar()); }
  const pulsa = async e => {
    const b = e.target.closest('[data-cu]'); if (!b) return; const q = b.dataset.cu; if (q === 'entra') return entrar(); if (q === 'crea') return crear(); if (q === 'clave') return cambiar(); if (q === 'olvido') return olvido();
    if (q === 'sinc') return espera(b, async () => { await sincroniza(); aviso('Mazos al día.'); });
    if (q === 'invita') { const r = await nube('invita'); return enlace('Invitar amigos', {u: `${st.nube}/#invita=${r.codigo}`, p: `Con este enlace pueden crear su cuenta hasta ${r.usos} personas, durante ${r.dias} días. Pásalo solo a tu grupo.`}); }
    if (q === 'sale') dialogo('<h2>¿Salir de tu cuenta?</h2><p>Los mazos se quedan en este aparato, pero dejan de sincronizarse.</p><div class="row end"><button data-d="cerrar">Cancelar</button><button class="main" data-d="ok">Salir</button></div>', {ok: async d => { await sincroniza().catch(() => {}); await nube('sale').catch(() => {}); await pon(null); d.close(); pinta(); miraAmigos(); }});
  };

  /* Enlaces que llegan por la dirección: invitación, contraseña nueva o una mesa */
  function deEnlace() {
    const h = location.hash; let m; const limpia = x => history.replaceState(null, '', location.pathname + x);
    if (m = /^#invita=([A-Za-z0-9]{6,20})$/.exec(h)) { limpia('#mazos'); return () => s ? aviso(`Ya has entrado como ${s.usuario}.`) : crear(m[1].toUpperCase()); }
    if (m = /^#clave=([^:]{1,80}):([A-Za-z0-9]{6,20})$/.exec(h)) { limpia('#mazos'); return () => restablece(decodeURIComponent(m[1]), m[2]); }
    if (m = /^#mesa=([A-Za-z0-9]{6,12})$/.exec(h)) { limpia('#jugar'); return async () => { await api('settings', {lastHost: `${st.nube.replace('//jugar.', '//mesa.')}/${m[1].toUpperCase()}/`}); if (!s) entrar(); }; }
  }
  /** La llama app.js cuando ya está todo lo suyo. */
  async function arranca() {
    vista.addEventListener('click', run(pulsa)); document.addEventListener('visibilitychange', () => { if (!document.hidden) pronto(1500); }); const llega = deEnlace();
    for (; !st.nube; await new Promise(r => setTimeout(r, 300)));
    try { const j = await api('sesion'); s = j.sesion || null; sinc = j.sinc?.m ? j.sinc : sinc; } catch { } cargada = true; if (llega) await llega(); if (view === 'ajustes' || view.startsWith('jugar')) pinta();
    for (; !st.cards; await new Promise(r => setTimeout(r, 700))); if (s) { nube('yo').then(r => { if (s && r.admin !== s.admin) pon({...s, admin: r.admin}, false); }).catch(() => {}); miraAmigos(); } pronto(1500);
  }
  return {arranca, gente, bloque, invita, cambio: () => { if (!curso) pronto(); }, get dentro() { return !!s; }, get admin() { return !!s?.admin; }};
})();
