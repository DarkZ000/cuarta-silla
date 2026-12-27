package cuartasilla;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;

/** En el móvil las imágenes propias las baja la app. Aquí solo se averigua dónde está cada una, para quien entra por el puente. */
final class Imagenes {
    static final class Luego extends Exception { Luego() { super("La imagen todavía no está."); } }
    private static final String API = System.getProperty("cuartasilla.scryfall", "https://api.scryfall.com"), CDN = System.getProperty("cuartasilla.cdn", "https://cards.scryfall.io/");
    volatile Function<String, String> nombres = x -> null;
    /** «edición/número» → dirección de cada cara; vacía si no hay. */
    private final Map<String, String[]> sitios = new ConcurrentHashMap<>(); private final Set<String> curso = ConcurrentHashMap.newKeySet(); private final BlockingQueue<String> cola = new LinkedBlockingQueue<>(); private final Object campana = new Object(); private boolean empezado;
    Imagenes(Path dir) { }
    private void pide(String k) { synchronized (cola) { if (!empezado) { empezado = true; Thread t = new Thread(this::lotes, "imagenes"); t.setDaemon(true); t.start(); } } if (curso.add(k)) cola.add(k); }
    void adelanta(Collection<Card> cs) { if (Mesa.practica > 0) return; for (Card c : cs) if (c != null && !c.set.isEmpty()) { String k = c.set + "/" + c.num; if (!sitios.containsKey(k)) pide(k); } }
    byte[] card(Map<String, String> q) throws Luego { return null; }
    String enlace(Map<String, String> q) throws Luego {
        String s = q.getOrDefault("set", ""), n = q.getOrDefault("num", ""); if (!s.matches("[a-z0-9_]{2,8}") || !n.matches("[A-Za-z0-9★†-]{1,12}")) return null; String k = s + "/" + n; String[] u = sitios.get(k);
        if (u == null) { pide(k); synchronized (campana) { try { campana.wait(500); } catch (InterruptedException e) { throw new Luego(); } } u = sitios.get(k); if (u == null) throw new Luego(); }
        String x = u["1".equals(q.get("back")) ? 1 : 0]; return x.isEmpty() ? null : x;
    }

    private void lotes() {
        while (true) {
            List<String> l = new ArrayList<>();
            try {
                l.add(cola.take()); Thread.sleep(80); cola.drainTo(l, 74); Map<String, List<String>> por = new LinkedHashMap<>(); List<Object> ids = new ArrayList<>();
                for (String k : l) por.computeIfAbsent(k.toLowerCase(Locale.ROOT), x -> { int i = k.indexOf('/'); Map<String, Object> m = new LinkedHashMap<>(); m.put("set", k.substring(0, i)); m.put("collector_number", k.substring(i + 1)); ids.add(m); return new ArrayList<>(); }).add(k);
                for (Object o : consulta(ids)) { Map<String, Object> c = Json.obj(o); List<String> v = por.remove(Json.str(c.get("set")) + "/" + Json.str(c.get("collector_number")).toLowerCase(Locale.ROOT)); if (v != null) apunta(v, c); }
                // Esa edición no está en Scryfall: vale cualquier otra impresión de la misma carta
                Map<String, List<String>> nom = new LinkedHashMap<>(); List<Object> ns = new ArrayList<>();
                for (Map.Entry<String, List<String>> e : por.entrySet()) { String n = nombres.apply(e.getKey()); if (n == null) { nada(e.getValue()); continue; } String corto = n.split(" // ")[0]; nom.computeIfAbsent(CardDb.key(corto), x -> { Map<String, Object> m = new LinkedHashMap<>(); m.put("name", corto); ns.add(m); return new ArrayList<>(); }).addAll(e.getValue()); }
                if (!ns.isEmpty()) for (Object o : consulta(ns)) { Map<String, Object> c = Json.obj(o); List<String> v = nom.remove(CardDb.key(Json.str(c.get("name")).split(" // ")[0])); if (v != null) apunta(v, c); }
                for (List<String> v : nom.values()) nada(v);
            } catch (InterruptedException e) { return; } catch (IOException | RuntimeException e) { System.err.println("Imágenes: " + e); }
            curso.removeAll(l); synchronized (campana) { campana.notifyAll(); }
        }
    }
    private void nada(List<String> v) { for (String k : v) sitios.put(k, new String[]{"", ""}); }
    private void apunta(List<String> v, Map<String, Object> c) {
        List<Object> f = Json.arr(c.get("card_faces")); String una = Json.str(Json.obj(c.get("image_uris")).get("normal")); String[] u = {una, ""}; if (una.isEmpty()) for (int i = 0; i < Math.min(2, f.size()); i++) u[i] = Json.str(Json.obj(Json.obj(f.get(i)).get("image_uris")).get("normal"));
        for (int i = 0; i < 2; i++) if (!u[i].startsWith(CDN)) u[i] = ""; for (String k : v) sitios.put(k, u);
    }
    /** Hasta 75 cartas por petición y poco más de una por segundo, que es lo que admite Scryfall. */
    private List<Object> consulta(List<Object> ids) throws IOException, InterruptedException {
        for (int i = 0; ; i++) {
            Map<String, Object> m = new LinkedHashMap<>(); m.put("identifiers", ids); byte[] b = Json.write(m).getBytes(StandardCharsets.UTF_8); HttpURLConnection c = (HttpURLConnection) new URL(API + "/cards/collection").openConnection(); long pausa = 1100;
            try {
                c.setConnectTimeout(20_000); c.setReadTimeout(20_000); c.setRequestProperty("User-Agent", "CuartaSillaMovil/0.10 (uso personal)"); c.setRequestProperty("Accept", "application/json"); c.setRequestProperty("Content-Type", "application/json"); c.setRequestMethod("POST"); c.setDoOutput(true); c.setFixedLengthStreamingMode(b.length); try (OutputStream o = c.getOutputStream()) { o.write(b); }
                int r = c.getResponseCode(); if (r == 200) try (InputStream in = c.getInputStream()) { return Json.arr(Json.obj(Json.parse(new String(Comun.todo(in), StandardCharsets.UTF_8))).get("data")); }
                if (r == 429) { pausa = 35_000; try { pausa = Math.min(300, Math.max(1, Integer.parseInt(c.getHeaderField("Retry-After")))) * 1000L; } catch (NumberFormatException ignored) { } } if (i >= 2) throw new IOException("Scryfall respondió " + r);
            } finally { c.disconnect(); Thread.sleep(pausa); }
        }
    }
}
