package cuartasilla;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** Las mesas de los amigos. No hay servidor central: cada launcher tiene un código fijo y se pregunta directamente a sus direcciones. */
final class Amigos {
    static final Pattern ENLACE = Pattern.compile("^(?:https?://)?([A-Za-z0-9.-]+)(?::(\\d{1,5}))?/?(?:\\?c=([A-Za-z0-9]+))?.*$");
    static final int SITIOS = 5;
    static final class Amigo { String codigo, nombre, estado = "", sitio = ""; List<String> sitios = new ArrayList<>(), sillas = List.of(); int plazas; }
    private final Map<String, Object> cfg; private final Runnable guarda; private final List<Amigo> todos = new CopyOnWriteArrayList<>(); private volatile long mirado; private final Object turno = new Object();

    Amigos(Map<String, Object> cfg, Runnable guarda) {
        this.cfg = cfg; this.guarda = guarda;
        for (Object o : Json.arr(cfg.get("amigos"))) { Map<String, Object> m = Json.obj(o); Amigo a = new Amigo(); a.codigo = Json.str(m.get("codigo")); a.nombre = Json.str(m.get("nombre")); a.sitios.addAll(Json.strings(m.get("sitios"))); if (!a.codigo.isEmpty() && !a.sitios.isEmpty()) todos.add(a); }
    }
    /** El código de mis mesas. Es siempre el mismo, para que el enlace que tienen los amigos no caduque. */
    synchronized String mio() { String c = Json.str(cfg.get("codigo")); if (c.isEmpty()) { c = nuevo(8); cfg.put("codigo", c); guarda.run(); } return c; }
    synchronized void cambia() { cfg.put("codigo", nuevo(8)); guarda.run(); }
    static String nuevo(int n) { java.security.SecureRandom r = new java.security.SecureRandom(); StringBuilder c = new StringBuilder(); for (int i = 0; i < n; i++) c.append("ABCDEFGHJKMNPQRSTUVWXYZ23456789".charAt(r.nextInt(31))); return c.toString(); }

    private synchronized void salva() { List<Object> l = new ArrayList<>(); for (Amigo a : todos) { Map<String, Object> m = new LinkedHashMap<>(); m.put("codigo", a.codigo); m.put("nombre", a.nombre); m.put("sitios", new ArrayList<>(a.sitios)); l.add(m); } cfg.put("amigos", l); guarda.run(); }
    Amigo de(String codigo) { for (Amigo a : todos) if (a.codigo.equalsIgnoreCase(codigo)) return a; return null; }
    static String nombre(Object o) { String n = Json.str(o).replaceAll("\\p{Cntrl}", " ").trim(); return n.length() > 24 ? n.substring(0, 24).trim() : n; }

    /** Añade o corrige un amigo a partir de su enlace. «antes» es el código que tenía, si se está corrigiendo. */
    void pon(String enlace, String nombre, String antes) {
        Matcher m = ENLACE.matcher(enlace.trim()); if (!m.matches() || m.group(3) == null) throw new App.Bad("Ese enlace no parece de una mesa. Debe ser como http://100.80.12.3:36743/?c=AB12CD");
        String c = m.group(3).toUpperCase(Locale.ROOT), s = m.group(1) + ":" + (m.group(2) == null ? Forge.PUERTO : Integer.parseInt(m.group(2))); if (c.equalsIgnoreCase(mio())) throw new App.Bad("Ese enlace es el tuyo. Pásaselo a tus amigos y pega aquí el suyo.");
        nombre = nombre(nombre); Amigo a = de(c), v = antes.isEmpty() ? null : de(antes);
        if (v != null && v != a) { if (a != null) todos.remove(v); else { a = v; a.codigo = c; a.sitios.clear(); a.estado = a.sitio = ""; } }
        if (a == null) { if (todos.size() >= 40) throw new App.Bad("Ya tienes 40 amigos guardados. Quita alguno antes."); a = new Amigo(); a.codigo = c; todos.add(a); }
        junta(a, s, List.of()); if (!nombre.isEmpty()) a.nombre = nombre; else if (a.nombre == null) a.nombre = ""; mirado = 0; salva();
    }
    void quita(String codigo) { Amigo a = de(codigo); if (a != null) { todos.remove(a); salva(); } }

    private static boolean junta(Amigo a, String buena, List<String> ips) {
        Set<String> l = new LinkedHashSet<>(); l.add(buena); String p = buena.substring(buena.lastIndexOf(':')); for (String i : ips) if (Comun.privada(i)) l.add(i + p); l.addAll(a.sitios);
        List<String> n = new ArrayList<>(l); if (n.size() > SITIOS) n = new ArrayList<>(n.subList(0, SITIOS)); boolean x = !new HashSet<>(n).equals(new HashSet<>(a.sitios)); a.sitios = n; return x;
    }

    /** Pregunta en una dirección. Vacío si ahí no hay una mesa; «cambio» si la hay pero ese código ya no vale. */
    private static CompletableFuture<Map<String, Object>> hola(String sitio, String codigo) {
        try {
            return Forge.HTTP.sendAsync(HttpRequest.newBuilder(URI.create("http://" + sitio + "/api/hola")).timeout(Duration.ofSeconds(4)).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(Json.write(Map.of("codigo", codigo)))).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).handle((r, e) -> {
                if (e != null || r.body().length() > 20_000) return Map.of(); Map<String, Object> m; try { m = Json.obj(Json.parse(r.body())); } catch (RuntimeException x) { return Map.of(); }
                if (r.statusCode() == 403 && Boolean.TRUE.equals(m.get("cambio"))) return Map.of("cambio", true); return r.statusCode() == 200 && Boolean.TRUE.equals(m.get("mesa")) ? m : Map.of();
            });
        } catch (IllegalArgumentException e) { return CompletableFuture.completedFuture(Map.of()); }
    }
    private boolean mira(Amigo a) {
        List<String> l = List.copyOf(a.sitios); BlockingQueue<Map.Entry<String, Map<String, Object>>> q = new LinkedBlockingQueue<>(); for (String s : l) hola(s, a.codigo).thenAccept(m -> q.add(Map.entry(s, m)));
        boolean cambio = false;
        try { for (int i = 0; i < l.size(); i++) { Map.Entry<String, Map<String, Object>> e = q.poll(6, TimeUnit.SECONDS); if (e == null) break; Map<String, Object> m = e.getValue(); if (m.containsKey("cambio")) cambio = true; if (!m.containsKey("mesa")) continue;
            a.sillas = Json.strings(m.get("sillas")).stream().map(Amigos::nombre).limit(10).toList(); a.plazas = Json.num(m.get("plazas"), 6); a.sitio = e.getKey(); a.estado = Boolean.TRUE.equals(m.get("jugando")) ? "jugando" : "abierta"; boolean x = junta(a, e.getKey(), Json.strings(m.get("ips"))); if (a.nombre.isEmpty()) { a.nombre = nombre(m.get("anfitrion")); x |= !a.nombre.isEmpty(); } return x; } } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        a.sitio = ""; a.sillas = List.of(); a.estado = cambio ? "cambio" : "nada"; return false;
    }
    /** Mira a la vez las mesas de todos. Varias pestañas abiertas comparten el resultado. */
    List<Object> mira(boolean ya) {
        synchronized (turno) { if (!todos.isEmpty() && (ya || System.currentTimeMillis() - mirado > 4000)) {
            ExecutorService x = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "amigos"); t.setDaemon(true); return t; }); boolean cambia = false;
            try { List<Future<Boolean>> f = new ArrayList<>(); for (Amigo a : todos) f.add(x.submit(() -> mira(a))); for (Future<Boolean> k : f) cambia |= k.get(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } catch (ExecutionException e) { e.getCause().printStackTrace(); } finally { x.shutdown(); }
            mirado = System.currentTimeMillis(); if (cambia) salva();
        } }
        return lista();
    }
    List<Object> lista() {
        List<Object> l = new ArrayList<>(); for (Amigo a : todos) { Map<String, Object> m = new LinkedHashMap<>(); m.put("codigo", a.codigo); m.put("nombre", a.nombre.isEmpty() ? "Amigo" : a.nombre); m.put("estado", a.estado); m.put("sillas", a.sillas); m.put("plazas", a.plazas); m.put("enlace", "http://" + a.sitios.get(0) + "/?c=" + a.codigo); l.add(m); } return l;
    }
    /** Dónde está abierta ahora la mesa de un amigo. */
    String sitio(String codigo) { Amigo a = de(codigo); if (a == null) throw new App.Bad("Ese amigo ya no está en tu lista."); if (a.sitio.isEmpty()) mira(true); if (a.sitio.isEmpty()) throw new App.Bad("La mesa de " + (a.nombre.isEmpty() ? "tu amigo" : a.nombre) + " no está abierta ahora."); return a.sitio; }
    /** Tras entrar por enlace, se recuerda la mesa si es de las que tienen código fijo. */
    void recuerda(String sitio, String codigo) {
        try { if (codigo.equalsIgnoreCase(mio())) return; Map<String, Object> m = hola(sitio, codigo).get(6, TimeUnit.SECONDS); if (!m.containsKey("mesa")) return; boolean nuevo = de(codigo) == null; pon("http://" + sitio + "/?c=" + codigo, nuevo ? Json.str(m.get("anfitrion")) : "", ""); }
        catch (Exception e) { System.err.println("No he podido guardar al amigo: " + e.getMessage()); }
    }
}
