'use strict';
/* Versión web: hace en el navegador lo que en el teléfono hace la parte Android de la app */
window.Nativo = (() => {
  const S = {get: k => { try { return sessionStorage.getItem(k) || ''; } catch { return ''; } }, set: (k, v) => { try { v ? sessionStorage.setItem(k, v) : sessionStorage.removeItem(k); } catch { } }}, MESA = location.origin.replace('//jugar.', '//mesa.') + '/';
  async function pide(id, url, ficha, cuerpo) {
    let c = 0, t = ''; const a = /^https:\/\/archidekt\.com\/api\/decks\/(\d+)\/$/.exec(url); if (a) url = '/api/archidekt?id=' + a[1];
    // Una página segura no puede hablar con una dirección de Tailscale o de la wifi
    if (/^https:\/\/api\.scryfall\.com\/|^\/api\//.test(url) || url.startsWith(location.origin + '/') || url.startsWith(MESA)) try { const r = await fetch(url, {signal: AbortSignal.timeout(20000), ...(cuerpo ? {method: 'POST', body: cuerpo, headers: {'Content-Type': 'application/json', ...(ficha ? {'X-Ficha': ficha} : {})}} : {})}); c = r.status; t = await r.text(); } catch { }
    Movil.vuelta(id, c, t);
  }
  const copia = async t => { try { await navigator.clipboard.writeText(t); } catch { const a = document.createElement('textarea'); a.value = t; (document.querySelector('dialog[open]') || document.body).append(a); a.select(); document.execCommand('copy'); a.remove(); } };
  return {
    web: true, pide, copia, actualiza: id => setTimeout(() => Movil.vuelta(id, 200, '{}')), instala: id => setTimeout(() => Movil.vuelta(id, 200, '')),
    abreMesa: u => { if (!u.startsWith(MESA)) return; S.set('mesa', u); location.href = u; }, hayMesa: () => !!S.get('mesa'), vuelveMesa: () => { location.href = S.get('mesa'); }, dejaMesa: () => S.set('mesa', ''), enMesa: () => false,
    llevaMotor: () => false, arrancaMotor() { }, paraMotor() { }, estadoMotor: () => '', compartido: () => '',
    comparte: (t, titulo) => { if (navigator.share) navigator.share(/^https:\/\/\S+$/.test(t) ? {title: titulo, url: t} : {title: titulo, text: t}).catch(() => {}); else copia(t).then(() => aviso('Copiado.')); }
  };
})();
