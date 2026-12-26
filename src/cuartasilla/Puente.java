package cuartasilla;

import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/** Une mi mesa con el puente de internet, para que entren sin Tailscale. Solo se conecta mientras la mesa está abierta. */
final class Puente {
    /** Para ensayarlo en el propio ordenador, sin certificado. */
    static final String ESQ = Boolean.getBoolean("cuartasilla.puente.local") ? "https?" : "https";
    private static final java.util.regex.Pattern INVITA = java.util.regex.Pattern.compile("^(" + ESQ + "://[A-Za-z0-9.:-]+)/?(?:#([A-Za-z0-9_-]{12,80}))?$"), OP = java.util.regex.Pattern.compile("(estado|carta|resumen|entrar|hola|accion)(\\?.*)?", java.util.regex.Pattern.DOTALL);
    private static final HttpClient LOCAL = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).followRedirects(HttpClient.Redirect.NEVER).proxy(HttpClient.Builder.NO_PROXY).build();
    private final Map<String, Object> cfg; private final Runnable guarda;
    private volatile WebSocket ws; private volatile boolean quiero; volatile boolean conectado; volatile String error = ""; private volatile long pong; private Thread hilo;
    Puente(Map<String, Object> cfg, Runnable guarda) { this.cfg = cfg; this.guarda = guarda; }

    /** El puente y las cuentas del grupo. Vienen de serie; lo que hace falta para abrir mesas es una cuenta. */
    static final String MESAS = System.getProperty("cuartasilla.mesas", "https://mesa.cuartasilla.workers.dev"), NUBE = System.getProperty("cuartasilla.nube", "https://jugar.cuartasilla.workers.dev");
    String url() { String u = Json.str(cfg.get("puente")); return u.isEmpty() ? MESAS : u; }
    boolean apagado() { return Boolean.TRUE.equals(cfg.get("puenteNo")); }
    /** Llave de la cuenta con la que se ha entrado. Solo se envía al puente de serie, que es quien la entiende. */
    String ficha() { return url().equals(MESAS) ? Json.str(Json.obj(cfg.get("sesion")).get("token")) : ""; }
    String clave() { return Json.str(cfg.get("puenteClave")); }
    /** La dirección pública de mi mesa, o vacío si no hay puente. */
    String mesa(String codigo) { return apagado() || clave().isEmpty() && ficha().isEmpty() || clave().isEmpty() && !url().equals(MESAS) ? "" : url() + "/" + codigo; }
    /** La clave la elige este launcher; quien pone en marcha el puente la guarda también en GitHub. */
    synchronized String nuevaClave() { if (clave().isEmpty()) { cfg.put("puenteClave", Amigos.nuevo(28)); guarda.run(); } return clave(); }
    private synchronized String llave() { if (Json.str(cfg.get("puenteLlave")).isEmpty()) { cfg.put("puenteLlave", Amigos.nuevo(32)); guarda.run(); } return Json.str(cfg.get("puenteLlave")); }

    /** Guarda el puente tras comprobar que contesta. Vale la dirección a secas, o la invitación con la clave detrás de #. */
    void pon(String t) throws Exception {
        t = t.trim(); if (t.isEmpty()) { cfg.put("puenteNo", true); guarda.run(); cierra(); return; } if (!t.contains("://")) t = "https://" + t;
        var m = INVITA.matcher(t); if (!m.matches()) throw new App.Bad("Esa dirección no parece la del puente. Debe ser como https://mesa.algo.workers.dev");
        String c = m.group(2) == null ? clave() : m.group(2); if (c.isEmpty()) throw new App.Bad("Falta la clave. Crea una aquí, o pide la invitación completa a quien puso en marcha el puente.");
        HttpResponse<String> r; try { r = Forge.HTTP.send(HttpRequest.newBuilder(URI.create(m.group(1) + "/_puente")).timeout(Duration.ofSeconds(15)).header("X-Clave", c).build(), HttpResponse.BodyHandlers.ofString()); }
        catch (java.io.IOException e) { throw new App.Bad("El puente no contesta. Comprueba la dirección. Si acabas de ponerlo en marcha, espera un minuto."); }
        if (r.statusCode() == 403) throw new App.Bad("El puente contesta, pero la clave no coincide con la que tiene guardada."); if (r.statusCode() != 200 || !r.body().contains("\"puente\"")) throw new App.Bad("En esa dirección no hay un puente de Cuarta Silla.");
        cfg.put("puente", m.group(1).equals(MESAS) ? "" : m.group(1)); cfg.put("puenteClave", c); cfg.remove("puenteNo"); guarda.run();
    }

    void enciende() { cfg.remove("puenteNo"); guarda.run(); }
    private volatile String codigo = "";
    synchronized void abre(String codigo) { cierra(); String u = mesa(codigo); if (u.isEmpty()) return; this.codigo = codigo; quiero = true; error = ""; hilo = new Thread(() -> mantiene(u), "puente"); hilo.setDaemon(true); hilo.start(); Thread p = new Thread(() -> presenta(hilo), "presencia"); p.setDaemon(true); p.start(); }

    /** Mientras la mesa está en internet, el grupo la ve abierta y con quién. Solo se avisa cuando algo cambia o para que no caduque. */
    private void presenta(Thread de) {
        String dicho = ""; long cuando = 0;
        while (quiero && hilo == de) {
            try { Thread.sleep(cuando == 0 ? 1500 : 5000); if (!conectado || hilo != de) continue; if (ficha().isEmpty()) return;
                HttpResponse<String> r = LOCAL.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + Forge.PUERTO + "/api/hola")).timeout(Duration.ofSeconds(5)).POST(HttpRequest.BodyPublishers.ofString(Json.write(Map.of("codigo", codigo)))).build(), HttpResponse.BodyHandlers.ofString()); if (r.statusCode() != 200) continue;
                Map<String, Object> m = Json.obj(Json.parse(r.body())), d = new LinkedHashMap<>(); d.put("codigo", codigo); d.put("jugando", Boolean.TRUE.equals(m.get("jugando"))); d.put("plazas", Json.num(m.get("plazas"), 6)); d.put("sillas", Json.strings(m.get("sillas"))); String t = Json.write(d);
                if (t.equals(dicho) && System.currentTimeMillis() - cuando < 90_000) continue; if (di(t)) { dicho = t; cuando = System.currentTimeMillis(); } else cuando = Math.max(cuando, 1);
            } catch (InterruptedException e) { return; } catch (Exception e) { cuando = Math.max(cuando, 1); }
        }
    }
    private boolean di(String t) throws Exception { return Forge.HTTP.send(HttpRequest.newBuilder(URI.create(NUBE + "/api/presencia")).timeout(Duration.ofSeconds(8)).header("Content-Type", "application/json").header("X-Ficha", ficha()).POST(HttpRequest.BodyPublishers.ofString(t)).build(), HttpResponse.BodyHandlers.discarding()).statusCode() == 200; }

    synchronized void cierra() { if (quiero && !ficha().isEmpty()) try { Forge.HTTP.sendAsync(HttpRequest.newBuilder(URI.create(NUBE + "/api/presencia")).timeout(Duration.ofSeconds(4)).header("Content-Type", "application/json").header("X-Ficha", ficha()).POST(HttpRequest.BodyPublishers.ofString("{\"codigo\":\"\"}")).build(), HttpResponse.BodyHandlers.discarding()).get(4, TimeUnit.SECONDS); } catch (Exception e) { /* caduca sola en dos minutos */ }
        quiero = false; conectado = false; WebSocket w = ws; ws = null; if (hilo != null) hilo.interrupt(); hilo = null; if (w != null) w.sendClose(1000, "").exceptionally(e -> null).thenRun(w::abort); }

    private void mantiene(String u) {
        Thread yo = Thread.currentThread(); int falla = 0;
        while (quiero && hilo == yo) {
            Oyente o = new Oyente();
            try {
                WebSocket w = Forge.HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(15)).header("X-Clave", clave()).header("X-Cuenta", ficha()).header("X-Llave", llave()).buildAsync(URI.create(u.replaceFirst("^http", "ws") + "/_mesa"), o).get(20, TimeUnit.SECONDS);
                ws = w; pong = System.currentTimeMillis(); conectado = true; error = ""; falla = 0;
                while (quiero && !o.fin.isDone()) { try { o.fin.get(20, TimeUnit.SECONDS); } catch (TimeoutException e) { if (System.currentTimeMillis() - pong > 65_000) break; o.manda(() -> w.sendPing(ByteBuffer.allocate(0))); } }
                w.abort(); if (o.sustituida) { error = "Otra copia del launcher ha abierto esta mesa."; quiero = false; }
            } catch (InterruptedException e) { break; }
            catch (ExecutionException e) {
                int c = e.getCause() instanceof WebSocketHandshakeException h ? h.getResponse().statusCode() : 0;
                error = c == 403 ? "Entra otra vez con tu cuenta en Ajustes." : c == 409 ? "Ese código de mesa ya lo usa otra persona. Cambia tu enlace en Ajustes." : "No llego al puente. Sigo intentándolo."; if (c == 403 || c == 409) quiero = false;
            } catch (Exception e) { error = "No llego al puente. Sigo intentándolo."; }
            finally { o.envio.shutdownNow(); if (hilo == yo) conectado = false; }
            if (!quiero) break; try { Thread.sleep(Math.min(20_000, 800L << Math.min(5, falla++))); } catch (InterruptedException e) { break; }
        }
    }

    private final class Oyente implements WebSocket.Listener {
        final CompletableFuture<Void> fin = new CompletableFuture<>(); volatile boolean sustituida; private final StringBuilder t = new StringBuilder();
        // Java solo admite un envío a la vez
        final ExecutorService envio = Executors.newSingleThreadExecutor(r -> { Thread h = new Thread(r, "puente-envio"); h.setDaemon(true); return h; });
        void manda(Callable<CompletableFuture<WebSocket>> f) { try { envio.execute(() -> { try { f.call().get(30, TimeUnit.SECONDS); } catch (Exception e) { fin.complete(null); } }); } catch (RejectedExecutionException ignored) { } }
        @Override public CompletionStage<?> onText(WebSocket w, CharSequence d, boolean ultimo) { t.append(d); if (ultimo) { String s = t.toString(); t.setLength(0); try { atiende(w, s); } catch (RuntimeException e) { System.err.println("Puente: " + e); } } w.request(1); return null; }
        @Override public CompletionStage<?> onPong(WebSocket w, ByteBuffer b) { pong = System.currentTimeMillis(); w.request(1); return null; }
        @Override public CompletionStage<?> onClose(WebSocket w, int c, String r) { sustituida = c == 4001; fin.complete(null); return null; }
        @Override public void onError(WebSocket w, Throwable e) { fin.complete(null); }

        /** «jugador, ip, petición»: se repite tal cual en la mesa de este ordenador y se devuelve la respuesta. */
        private void atiende(WebSocket w, String s) {
            pong = System.currentTimeMillis(); int a = s.indexOf('\n'), b = s.indexOf('\n', a + 1); int g = Integer.parseInt(s.substring(0, a)); String ip = s.substring(a + 1, b).replaceAll("[^0-9A-Fa-f:.]", ""); Map<String, Object> m = Json.obj(Json.parse(s.substring(b + 1)));
            int i = Json.num(m.get("i"), 0); String o = Json.str(m.get("o")), u = g == 0 ? Json.str(m.get("u")) : "/api/" + o; if (g != 0 && !OP.matcher(o).matches() || !u.startsWith("/")) { responde(w, g, i, 404, false, "application/json", "{\"error\":\"No existe\"}".getBytes()); return; }
            HttpRequest.Builder q; try { q = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + Forge.PUERTO + u)); } catch (IllegalArgumentException e) { responde(w, g, i, 400, false, "application/json", "{\"error\":\"Petición rara\"}".getBytes()); return; }
            q.timeout(Duration.ofSeconds(30)).header("X-Puente", ip.isEmpty() ? "?" : ip).header("X-Ficha", Json.str(m.get("f")).replaceAll("[^0-9a-f]", "")); if (Json.num(m.get("z"), 0) == 1) q.header("Accept-Encoding", "gzip");
            if (m.get("b") != null) q.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(m.get("b") instanceof String t ? t : Json.write(m.get("b"))));
            LOCAL.sendAsync(q.build(), HttpResponse.BodyHandlers.ofByteArray()).whenComplete((r, e) -> {
                if (e != null) responde(w, g, i, 503, false, "application/json", "{\"error\":\"La mesa no responde.\"}".getBytes());
                else responde(w, g, i, r.statusCode(), r.headers().firstValue("Content-Encoding").orElse("").equals("gzip"), r.statusCode() == 302 ? r.headers().firstValue("Location").orElse("") : r.headers().firstValue("Content-Type").orElse("text/plain"), r.body());
            });
        }
        private void responde(WebSocket w, int g, int i, int c, boolean gz, String tipo, byte[] d) {
            byte[] t = tipo.getBytes(StandardCharsets.UTF_8); if (t.length > 255) t = new byte[0]; ByteBuffer b = ByteBuffer.allocate(12 + t.length + d.length).putInt(g).putInt(i).putShort((short) c).put((byte) (gz ? 1 : 0)).put((byte) t.length).put(t).put(d).flip(); manda(() -> w.sendBinary(b, true));
        }
    }
}
