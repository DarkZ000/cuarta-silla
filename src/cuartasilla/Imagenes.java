package cuartasilla;

import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;

/**
 * Imágenes de Scryfall con caché en disco. Las direcciones se piden en lotes de hasta 75 cartas (muy por debajo del
 * límite de la API) y las imágenes se bajan de su servidor de ficheros, que no tiene límite.
 */
final class Imagenes {
    static final String API = System.getProperty("cuartasilla.scryfall", "https://api.scryfall.com"), CDN = System.getProperty("cuartasilla.cdn", "https://cards.scryfall.io/");
    /** No hay imagen ahora mismo, pero merece la pena volver a pedirla. */
    static final class Luego extends Exception { Luego() { super("La imagen todavía no está."); } }
    record Pedido(String set, String num, boolean back) {
        String clave() { return set + "-" + num.replace("★", "s").replace("†", "d") + (back ? "-b" : ""); }
        String id() { return set + "/" + num.toLowerCase(Locale.ROOT); }
    }
    private final Path dir; private final Object lock = new Object(); private long last; private volatile long pause;
    private final Map<String, Long> missing = new ConcurrentHashMap<>();
    private final Map<Pedido, CompletableFuture<byte[]>> curso = new ConcurrentHashMap<>();
    private final BlockingQueue<Pedido> cola = new LinkedBlockingQueue<>();
    private final ExecutorService bajadas = Executors.newFixedThreadPool(6, r -> { Thread t = new Thread(r, "imagen"); t.setDaemon(true); return t; });
    /** Nombre de la carta a partir de «edición/número», por si Scryfall no tiene esa edición. */
    volatile Function<String, String> nombres = x -> null;

    /** Dónde está cada imagen en Scryfall, para que quien entra por el puente la baje de allí y no de este ordenador. */
    private final Map<String, String> sitios = new ConcurrentHashMap<>();
    private void apunta(Pedido p, String u) { if (u.equals(sitios.put(p.clave(), u))) return; synchronized (sitios) { try { Files.writeString(dir.resolve("direcciones.txt"), p.clave() + " " + u + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND); } catch (java.io.IOException ignored) { } } }

    Imagenes(Path dir) { this.dir = dir; try { for (String l : Files.readAllLines(dir.resolve("direcciones.txt"))) { int i = l.indexOf(' '); if (i > 0 && l.startsWith(CDN, i + 1)) sitios.put(l.substring(0, i), l.substring(i + 1)); } } catch (java.io.IOException | RuntimeException ignored) { } Thread t = new Thread(this::lotes, "imagenes"); t.setDaemon(true); t.start(); }

    HttpResponse<byte[]> get(URI u, int gap) throws Exception { return api(HttpRequest.newBuilder(u), gap); }
    private HttpResponse<byte[]> api(HttpRequest.Builder b, int gap) throws Exception {
        synchronized (lock) {
            if (System.currentTimeMillis() < pause) throw new IllegalArgumentException("Scryfall ha pedido una pausa. Prueba en un minuto.");
            long w = last + gap - System.currentTimeMillis(); if (w > 0) Thread.sleep(w);
            try {
                HttpResponse<byte[]> r = Forge.HTTP.send(b.timeout(java.time.Duration.ofSeconds(20)).header("User-Agent", Forge.UA).header("Accept", "application/json;q=0.9,*/*;q=0.8").build(), HttpResponse.BodyHandlers.ofByteArray());
                if (r.statusCode() == 429) { long s = 35; try { s = Long.parseLong(r.headers().firstValue("retry-after").orElse("35")); } catch (NumberFormatException ignored) { } pause = System.currentTimeMillis() + Math.min(300, Math.max(1, s)) * 1000; System.err.println("Scryfall pide una pausa de " + s + " s"); }
                return r;
            } finally { last = System.currentTimeMillis(); }
        }
    }

    private static Pedido lee(Map<String, String> q) {
        String set = q.getOrDefault("set", ""), num = q.getOrDefault("num", "");
        return set.matches("[a-z0-9_]{2,8}") && num.matches("[A-Za-z0-9★†-]{1,12}") ? new Pedido(set, num, "1".equals(q.get("back"))) : null;
    }
    private boolean falta(Pedido p) { Long m = missing.get(p.clave()); return m != null && System.currentTimeMillis() - m < 3_600_000; }
    private CompletableFuture<byte[]> pide(Pedido p) {
        CompletableFuture<byte[]> n = new CompletableFuture<>(), v = curso.putIfAbsent(p, n); if (v != null) return v; cola.add(p); return n;
    }
    /** Va bajando estas cartas sin esperar, para que estén listas al empezar. */
    void adelanta(Collection<Card> cs) {
        for (Card c : cs) if (c != null && !c.set.isEmpty()) for (int b = 0; b < (c.layout.matches("DoubleFaced|Modal") ? 2 : 1); b++) { Pedido p = lee(Map.of("set", c.set, "num", c.num, "back", String.valueOf(b))); if (p != null && !falta(p) && !Files.exists(dir.resolve(p.clave() + ".jpg"))) pide(p); }
    }
    /** null si esa carta no tiene imagen; {@link Luego} si ha fallado algo pasajero. */
    byte[] card(Map<String, String> q) throws Luego {
        Pedido p = lee(q); if (p == null) return null; Path f = dir.resolve(p.clave() + ".jpg");
        try { if (Files.exists(f)) return Files.readAllBytes(f); if (falta(p)) return null; /* Espera corta: el navegador solo abre seis conexiones a la vez y, si las ocupan imágenes, los clics se quedan en cola */ return pide(p).get(500, TimeUnit.MILLISECONDS); }
        catch (Exception e) { throw new Luego(); }
    }

    /** La dirección de la imagen en Scryfall; null si no hay. */
    String enlace(Map<String, String> q) throws Luego {
        Pedido p = lee(q); if (p == null) return null; String u = sitios.get(p.clave()); if (u != null) return u; if (falta(p)) return null;
        try { pide(p).get(500, TimeUnit.MILLISECONDS); } catch (Exception e) { /* puede que ya se sepa la dirección aunque no haya terminado de bajar */ } u = sitios.get(p.clave()); if (u == null && !falta(p)) throw new Luego(); return u;
    }

    private void lotes() {
        while (true) {
            List<Pedido> l = new ArrayList<>();
            try {
                l.add(cola.take()); Thread.sleep(80); cola.drainTo(l, 74);
                long w = pause - System.currentTimeMillis(); if (w > 0) Thread.sleep(w);
                Map<String, List<Pedido>> por = new LinkedHashMap<>(); for (Pedido p : l) por.computeIfAbsent(p.id(), k -> new ArrayList<>()).add(p);
                List<Object> ids = new ArrayList<>(); for (List<Pedido> v : por.values()) ids.add(Map.of("set", v.get(0).set, "collector_number", v.get(0).num));
                for (Object o : consulta(ids)) { Map<String, Object> c = Json.obj(o); List<Pedido> v = por.remove(Json.str(c.get("set")) + "/" + Json.str(c.get("collector_number")).toLowerCase(Locale.ROOT)); if (v != null) reparte(v, c); }
                if (!por.isEmpty()) { // Esa edición no está en Scryfall: vale cualquier otra impresión de la misma carta
                    Map<String, List<Pedido>> nom = new LinkedHashMap<>(); por.forEach((k, v) -> { String n = nombres.apply(k); if (n == null) nada(v); else nom.computeIfAbsent(CardDb.key(n.split(" // ")[0]), x -> new ArrayList<>()).addAll(v); });
                    List<Object> ns = new ArrayList<>(); for (List<Pedido> v : nom.values()) ns.add(Map.of("name", nombres.apply(v.get(0).id()).split(" // ")[0]));
                    if (!ns.isEmpty()) for (Object o : consulta(ns)) { Map<String, Object> c = Json.obj(o); List<Pedido> v = nom.remove(CardDb.key(Json.str(c.get("name")).split(" // ")[0])); if (v != null) reparte(v, c); }
                    nom.values().forEach(this::nada);
                }
            } catch (Exception e) { System.err.println("Imágenes: " + e.getMessage()); }
            // Lo que no se haya resuelto ni descartado ha sido un fallo pasajero: el navegador volverá a pedirlo
            for (Pedido p : l) if (!enBajada.contains(p)) { CompletableFuture<byte[]> c = curso.remove(p); if (c != null) c.completeExceptionally(new Luego()); }
        }
    }
    private final Set<Pedido> enBajada = ConcurrentHashMap.newKeySet();
    private List<Object> consulta(List<Object> ids) throws Exception {
        for (int i = 0; ; i++) {
            HttpResponse<byte[]> r = api(HttpRequest.newBuilder(URI.create(API + "/cards/collection")).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(Json.write(Map.of("identifiers", ids)))), 1100);
            if (r.statusCode() == 200) return Json.arr(Json.obj(Json.parse(new String(r.body(), StandardCharsets.UTF_8))).get("data"));
            if (i >= 2) throw new java.io.IOException("Scryfall respondió " + r.statusCode()); long w = pause - System.currentTimeMillis(); Thread.sleep(Math.max(1500, w + 200));
        }
    }
    private void nada(List<Pedido> v) { for (Pedido p : v) { missing.put(p.clave(), System.currentTimeMillis()); CompletableFuture<byte[]> c = curso.remove(p); if (c != null) c.complete(null); } }
    private void reparte(List<Pedido> v, Map<String, Object> c) {
        for (Pedido p : v) {
            List<Object> caras = Json.arr(c.get("card_faces")); Map<String, Object> im = Json.obj(c.get("image_uris"));
            if (im.isEmpty() && caras.size() > (p.back ? 1 : 0)) im = Json.obj(Json.obj(caras.get(p.back ? 1 : 0)).get("image_uris")); else if (p.back) im = Map.of();
            String u = Json.str(im.get("normal")); if (!u.startsWith(CDN)) { nada(List.of(p)); continue; }
            apunta(p, u); if (Files.exists(dir.resolve(p.clave() + ".jpg"))) { CompletableFuture<byte[]> f = curso.remove(p); if (f != null) f.complete(new byte[0]); continue; }
            enBajada.add(p); bajadas.execute(() -> baja(p, u));
        }
    }
    private void baja(Pedido p, String u) {
        byte[] ok = null;
        for (int i = 0; i < 3 && ok == null; i++) try {
            if (i > 0) Thread.sleep(700L * i);
            HttpResponse<byte[]> r = Forge.HTTP.send(HttpRequest.newBuilder(URI.create(u)).timeout(java.time.Duration.ofSeconds(20)).header("User-Agent", Forge.UA).build(), HttpResponse.BodyHandlers.ofByteArray());
            if (r.statusCode() == 200 && r.headers().firstValue("content-type").orElse("").startsWith("image/")) { ok = r.body(); Path t = Files.createTempFile(dir, ".img", null); Files.write(t, ok); Files.move(t, dir.resolve(p.clave() + ".jpg"), StandardCopyOption.REPLACE_EXISTING); }
            else System.err.println("Imagen " + p.clave() + ": respuesta " + r.statusCode());
        } catch (Exception e) { System.err.println("Imagen " + p.clave() + ": " + e); }
        enBajada.remove(p); CompletableFuture<byte[]> c = curso.remove(p); if (c != null) { if (ok != null) c.complete(ok); else c.completeExceptionally(new Luego()); }
    }
}
