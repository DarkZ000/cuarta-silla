package cuartasilla.movil;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

/** Imágenes de Scryfall guardadas en el móvil. Las direcciones se piden por lotes para no pasar del límite de su API. */
final class Imagenes {
    private static final String API = "https://api.scryfall.com/cards/collection", CDN = "https://cards.scryfall.io/";
    private static final long TOPE = 400L << 20;
    private static final class Pedido { final String set, num; final CountDownLatch fin = new CountDownLatch(1); JSONObject carta; boolean fallo = true; Pedido(String s, String n) { set = s; num = n; } }
    private final File dir; private final BlockingQueue<Pedido> cola = new LinkedBlockingQueue<>(); private final Map<String, Pedido> curso = new HashMap<>(); private final Map<String, JSONObject> sabidas = new ConcurrentHashMap<>(); private final Thread hilo;

    Imagenes(File cache) {
        dir = new File(cache, "cartas"); dir.mkdirs(); hilo = new Thread(new Runnable() { @Override public void run() { poda(); lotes(); } }, "imagenes"); hilo.setDaemon(true); hilo.start();
    }
    void cierra() { hilo.interrupt(); }
    private static boolean vale(String s, String n) { return s != null && n != null && s.matches("[a-z0-9_]{2,8}") && n.matches("[A-Za-z0-9★†-]{1,12}"); }
    private File fichero(String s, String n, boolean b) { return new File(dir, s + "-" + n.replace("★", "s").replace("†", "d") + (b ? "-b" : "") + ".jpg"); }
    byte[] guardada(String s, String n, boolean b) {
        if (!vale(s, n)) return null; File f = fichero(s, n, b); if (!f.isFile()) return null;
        try { RandomAccessFile r = new RandomAccessFile(f, "r"); try { byte[] x = new byte[(int) r.length()]; r.readFully(x); return x; } finally { r.close(); } } catch (IOException e) { return null; }
    }
    /** null si no hay imagen de esa carta; excepción si el fallo es pasajero. */
    byte[] carta(String s, String n, boolean back) throws Exception {
        byte[] g = guardada(s, n, back); if (g != null || !vale(s, n)) return g; String k = s + "/" + n.toLowerCase(Locale.ROOT); JSONObject c = sabidas.get(k);
        if (c == null) {
            Pedido p; synchronized (curso) { p = curso.get(k); if (p == null) { p = new Pedido(s, n); curso.put(k, p); cola.add(p); } }
            if (!p.fin.await(25, TimeUnit.SECONDS) || p.fallo) throw new IOException("Luego"); c = p.carta; if (c == null) return null;
        }
        JSONObject im = c.optJSONObject("image_uris"); JSONArray caras = c.optJSONArray("card_faces"); if (im == null && caras != null && caras.length() > (back ? 1 : 0)) im = caras.getJSONObject(back ? 1 : 0).optJSONObject("image_uris"); else if (back) im = null;
        String u = im == null ? "" : im.optString("normal"); if (!u.startsWith(CDN)) return null;
        Red.Respuesta r = Red.pide(u, null, null, 20000); if (r.codigo != 200 || !r.tipo.startsWith("image/")) throw new IOException("Luego");
        File t = File.createTempFile("img", null, dir); FileOutputStream o = new FileOutputStream(t); try { o.write(r.datos); } finally { o.close(); } if (!t.renameTo(fichero(s, n, back))) t.delete(); return r.datos;
    }
    private void lotes() {
        while (!Thread.currentThread().isInterrupted()) {
            List<Pedido> l = new ArrayList<>(); long pausa = 1100;
            try {
                l.add(cola.take()); Thread.sleep(80); cola.drainTo(l, 74); JSONArray ids = new JSONArray(); for (Pedido p : l) ids.put(new JSONObject().put("set", p.set).put("collector_number", p.num));
                Red.Respuesta r = Red.pide(API, null, new JSONObject().put("identifiers", ids).toString(), 20000); if (r.codigo == 429) { pausa = 35000; try { pausa = Math.min(300, Math.max(1, Integer.parseInt(r.espera))) * 1000L; } catch (NumberFormatException ignored) { } }
                if (r.codigo == 200) {
                    JSONArray d = new JSONObject(r.texto()).getJSONArray("data"); Map<String, JSONObject> m = new HashMap<>(); for (int i = 0; i < d.length(); i++) { JSONObject c = d.getJSONObject(i); m.put(c.optString("set") + "/" + c.optString("collector_number").toLowerCase(Locale.ROOT), c); }
                    for (Pedido p : l) { String k = p.set + "/" + p.num.toLowerCase(Locale.ROOT); p.carta = m.get(k); p.fallo = false; if (p.carta != null) { JSONObject c = new JSONObject(); c.putOpt("image_uris", p.carta.opt("image_uris")); c.putOpt("card_faces", p.carta.opt("card_faces")); p.carta = c; if (sabidas.size() > 3000) sabidas.clear(); sabidas.put(k, c); } }
                }
            } catch (InterruptedException e) { Thread.currentThread().interrupt(); } catch (Exception ignored) { }
            synchronized (curso) { for (Pedido p : l) curso.remove(p.set + "/" + p.num.toLowerCase(Locale.ROOT)); } for (Pedido p : l) p.fin.countDown();
            try { Thread.sleep(pausa); } catch (InterruptedException e) { return; }
        }
    }
    /** La caché no crece sin límite: se borran las más antiguas. */
    private void poda() {
        File[] f = dir.listFiles(); if (f == null) return; long n = 0; for (File x : f) n += x.length(); if (n < TOPE) return; final Map<File, Long> e = new HashMap<>(); for (File x : f) e.put(x, x.lastModified());
        Arrays.sort(f, new Comparator<File>() { @Override public int compare(File a, File b) { return Long.compare(e.get(a), e.get(b)); } }); for (File x : f) { if (n < TOPE / 2) break; n -= x.length(); x.delete(); }
    }
}
