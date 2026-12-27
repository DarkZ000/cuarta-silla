package cuartasilla;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;

/**
 * Une la mesa del móvil con el puente de internet, igual que hace Puente en el launcher. Android no trae el cliente de
 * WebSocket de Java, así que aquí va lo justo de ese protocolo (RFC 6455) sobre una conexión normal.
 */
public final class Tunel {
    /** «ok» si la mesa se ve desde fuera; si no, qué pasa. */
    public interface Aviso { void dice(String estado); }
    private static final int MAX = 4 << 20;
    private final String mesas, nube, codigo, llave, ficha; private final int puerto; private final Aviso aviso; private volatile boolean quiero = true; private volatile Hilo hilo; private volatile String dicho = ""; private final Object espera = new Object();
    private final ExecutorService trabajos = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "tunel"); t.setDaemon(true); return t; });

    public Tunel(String mesas, String nube, String codigo, String llave, String ficha, int puerto, Aviso aviso) { this.mesas = mesas; this.nube = nube; this.codigo = codigo; this.llave = llave; this.ficha = ficha; this.puerto = puerto; this.aviso = aviso; }
    public void abre() { trabajos.execute(this::mantiene); trabajos.execute(this::presenta); }
    /** Avisa de que la mesa ya no está y corta. Puede tardar unos segundos: no llamar desde el hilo de la pantalla. */
    public void cierra() { boolean dentro = quiero; quiero = false; synchronized (espera) { espera.notifyAll(); } Hilo h = hilo; if (h != null) h.corta(1000); if (dentro) try { presencia("{\"codigo\":\"\"}"); } catch (IOException e) { /* caduca sola en dos minutos */ } trabajos.shutdownNow(); }
    /** Al volver la conexión no hace falta esperar al siguiente intento. */
    public void prueba() { synchronized (espera) { espera.notifyAll(); } }
    private void di(String s) { if (!s.equals(dicho)) { dicho = s; aviso.dice(s); } }
    private void duerme(long ms) throws InterruptedException { synchronized (espera) { espera.wait(ms); } }

    private void mantiene() {
        int falla = 0;
        while (quiero) {
            try { Hilo h = new Hilo(); long t = System.currentTimeMillis(); hilo = h; di("ok"); int c = h.lee(); if (System.currentTimeMillis() - t > 30_000) falla = 0; if (c == 4001) { di("Esta mesa se ha abierto en otro sitio."); quiero = false; } else if (quiero) di("Se ha cortado la conexión. Vuelvo a intentarlo."); }
            catch (Rechazo e) { di(e.codigo == 403 ? "Entra otra vez con tu cuenta en Ajustes." : e.codigo == 409 ? "Ese código de mesa ya lo usa otra persona." : "El puente no responde. Sigo intentándolo."); if (e.codigo == 403 || e.codigo == 409) quiero = false; }
            catch (IOException | RuntimeException e) { if (quiero) di("Sin conexión con el puente. Sigo intentándolo."); }
            hilo = null; if (!quiero) return; try { duerme(Math.min(15_000, 800L << Math.min(5, falla++))); } catch (InterruptedException e) { return; }
        }
    }

    // ---- presencia: que el grupo vea la mesa abierta y con quién ----
    private int presencia(String t) throws IOException { HttpURLConnection c = pide(nube + "/api/presencia", 8000); c.setRequestProperty("X-Ficha", ficha); return manda(c, t); }
    private static HttpURLConnection pide(String u, int plazo) throws IOException { HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection(); c.setConnectTimeout(plazo); c.setReadTimeout(plazo); c.setUseCaches(false); c.setInstanceFollowRedirects(false); return c; }
    private static int manda(HttpURLConnection c, String t) throws IOException { byte[] b = t.getBytes(StandardCharsets.UTF_8); c.setRequestMethod("POST"); c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json"); c.setFixedLengthStreamingMode(b.length); try (OutputStream o = c.getOutputStream()) { o.write(b); } int r = c.getResponseCode(); try (InputStream i = cuerpo(c)) { if (i != null) todo(i); } return r; }
    private static InputStream cuerpo(HttpURLConnection c) throws IOException { return c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream(); }
    private static byte[] todo(InputStream i) throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384]; for (int n; (n = i.read(b)) > 0; ) { o.write(b, 0, n); if (o.size() > MAX) throw new IOException("Demasiado grande"); } return o.toByteArray(); }
    private void presenta() {
        String antes = ""; long cuando = 0;
        while (quiero) try {
            Thread.sleep(cuando == 0 ? 1500 : 5000); if (!dicho.equals("ok")) continue;
            Map<String, Object> d = new LinkedHashMap<>(); d.put("codigo", codigo); d.put("jugando", Mesa.partida != null); d.put("plazas", Mesa.PLAZAS); List<Object> l = new ArrayList<>(); for (Asiento a : Mesa.sillas) l.add(a.nombre); d.put("sillas", l);
            String t = Json.write(d); if (t.equals(antes) && System.currentTimeMillis() - cuando < 90_000) continue; cuando = Math.max(cuando, 1); if (presencia(t) == 200) { antes = t; cuando = System.currentTimeMillis(); }
        } catch (InterruptedException e) { return; } catch (IOException | RuntimeException e) { cuando = Math.max(cuando, 1); }
    }

    private static final class Rechazo extends IOException { final int codigo; Rechazo(int c) { super("Respuesta " + c); codigo = c; } }

    /** Una conexión con el puente. */
    private final class Hilo {
        private final Socket s; private final DataInputStream in; private final OutputStream out; private final Random azar = new java.security.SecureRandom(); private final ExecutorService envio = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "tunel-envio"); t.setDaemon(true); return t; });

        Hilo() throws IOException {
            URL u = new URL(mesas); boolean tls = u.getProtocol().equals("https"); int p = u.getPort() > 0 ? u.getPort() : u.getDefaultPort(); Socket b = new Socket(); boolean bien = false;
            try {
                b.connect(new InetSocketAddress(u.getHost(), p), 15_000); b.setTcpNoDelay(true); b.setSoTimeout(15_000);
                if (tls) { SSLSocket t = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(b, u.getHost(), p, true); b = t; /* que el certificado sea de esta dirección */ SSLParameters q = t.getSSLParameters(); q.setEndpointIdentificationAlgorithm("HTTPS"); t.setSSLParameters(q); t.startHandshake(); }
                s = b; in = new DataInputStream(new BufferedInputStream(s.getInputStream(), 1 << 16)); out = new BufferedOutputStream(s.getOutputStream(), 1 << 16); byte[] k = new byte[16]; azar.nextBytes(k); String clave = Base64.getEncoder().encodeToString(k);
                out.write(("GET /" + codigo + "/_mesa HTTP/1.1\r\nHost: " + u.getHost() + (u.getPort() > 0 ? ":" + u.getPort() : "") + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: " + clave + "\r\nSec-WebSocket-Version: 13\r\nX-Cuenta: " + ficha + "\r\nX-Llave: " + llave + "\r\nUser-Agent: CuartaSillaMovil\r\n\r\n").getBytes(StandardCharsets.US_ASCII)); out.flush();
                String l = linea(); String[] x = l.split(" "); int c; try { c = Integer.parseInt(x[1]); } catch (RuntimeException e) { throw new IOException("Respuesta rara"); } if (c != 101) throw new Rechazo(c);
                String acepta = ""; while (!(l = linea()).isEmpty()) if (l.toLowerCase(Locale.ROOT).startsWith("sec-websocket-accept:")) acepta = l.substring(21).trim();
                try { if (!acepta.equals(Base64.getEncoder().encodeToString(java.security.MessageDigest.getInstance("SHA-1").digest((clave + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII))))) throw new IOException("Respuesta rara"); } catch (java.security.NoSuchAlgorithmException e) { throw new IOException(e); }
                bien = true;
            } finally { if (!bien) { try { b.close(); } catch (IOException ignored) { } envio.shutdownNow(); } }
        }
        private String linea() throws IOException { StringBuilder b = new StringBuilder(); for (int c; (c = in.read()) != '\n'; ) { if (c < 0) throw new EOFException(); if (c != '\r') b.append((char) c); if (b.length() > 16384) throw new IOException("Cabecera demasiado larga"); } return b.toString(); }

        /** Escucha hasta que se corta. Devuelve el código de cierre. */
        int lee() throws IOException {
            ByteArrayOutputStream m = new ByteArrayOutputStream(); long oido = System.currentTimeMillis();
            try {
                while (true) {
                    int a; try { a = in.read(); } catch (SocketTimeoutException e) { if (System.currentTimeMillis() - oido > 40_000) return 1006; trama(9, new byte[0]); continue; } if (a < 0) return 1006;
                    // A partir de aquí la trama llega seguida: si se para a medias, la conexión no sirve
                    int b = in.readUnsignedByte(), op = a & 15; long n = b & 127; if (n == 126) n = in.readUnsignedShort(); else if (n == 127) n = in.readLong(); if ((b & 128) != 0 || n < 0 || n + m.size() > MAX) throw new IOException("Trama no válida"); byte[] d = new byte[(int) n]; in.readFully(d); oido = System.currentTimeMillis();
                    if (op == 8) { trama(8, d); return d.length >= 2 ? (d[0] & 255) << 8 | d[1] & 255 : 1005; } if (op == 9) { trama(10, d); continue; } if (op == 10) continue;
                    m.write(d); if ((a & 128) != 0) { String t = new String(m.toByteArray(), StandardCharsets.UTF_8); m.reset(); trabajos.execute(() -> { try { atiende(t); } catch (RuntimeException e) { System.err.println("Puente: " + e); } }); }
                }
            } catch (RejectedExecutionException e) { return 1000; } finally { corta(0); }
        }
        void corta(int c) { if (c > 0) { trama(8, new byte[]{(byte) (c >> 8), (byte) c}); envio.shutdown(); try { envio.awaitTermination(2, TimeUnit.SECONDS); } catch (InterruptedException ignored) { } } envio.shutdownNow(); try { s.close(); } catch (IOException ignored) { } }

        /** Lo que envía quien no es servidor va siempre enmascarado. */
        private void trama(int op, byte[]... partes) {
            try { envio.execute(() -> { try {
                int n = 0; for (byte[] p : partes) n += p.length; ByteBuffer h = ByteBuffer.allocate(14); h.put((byte) (128 | op)); if (n < 126) h.put((byte) (128 | n)); else if (n < 65536) h.put((byte) 254).putShort((short) n); else h.put((byte) 255).putLong(n);
                byte[] k = new byte[4]; azar.nextBytes(k); h.put(k); out.write(h.array(), 0, h.position()); int i = 0; for (byte[] p : partes) { byte[] x = new byte[p.length]; for (int j = 0; j < p.length; j++) x[j] = (byte) (p[j] ^ k[i++ & 3]); out.write(x); } out.flush();
            } catch (IOException e) { try { s.close(); } catch (IOException ignored) { } } }); } catch (RejectedExecutionException ignored) { }
        }

        /** «jugador, ip, petición»: se repite en la mesa de este móvil y se devuelve la respuesta. */
        private void atiende(String t) {
            int a = t.indexOf('\n'), b = t.indexOf('\n', a + 1), g = Integer.parseInt(t.substring(0, a)); String ip = t.substring(a + 1, b).replaceAll("[^0-9A-Fa-f:.]", ""); Map<String, Object> m = Json.obj(Json.parse(t.substring(b + 1))); int i = Json.num(m.get("i"), 0);
            String o = Json.str(m.get("o")), u = g == 0 ? Json.str(m.get("u")) : "/api/" + o; if (g != 0 && !o.matches("(?s)(estado|carta|resumen|entrar|hola|accion)(\\?.*)?") || !u.startsWith("/") || u.matches("(?s).*[\\s#].*")) { responde(g, i, 404, false, "application/json", bytes("{\"error\":\"No existe\"}")); return; }
            HttpURLConnection c = null;
            try {
                c = pide("http://127.0.0.1:" + puerto + u, 30_000); c.setRequestProperty("X-Puente", ip.isEmpty() ? "?" : ip); c.setRequestProperty("X-Ficha", Json.str(m.get("f")).replaceAll("[^0-9a-f]", "")); c.setRequestProperty("Accept-Encoding", Json.num(m.get("z"), 0) == 1 ? "gzip" : "identity");
                if (m.get("b") != null) { byte[] d = bytes(m.get("b") instanceof String x ? x : Json.write(m.get("b"))); c.setRequestMethod("POST"); c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json"); c.setFixedLengthStreamingMode(d.length); try (OutputStream s = c.getOutputStream()) { s.write(d); } }
                int r = c.getResponseCode(); byte[] d; try (InputStream s = cuerpo(c)) { d = s == null ? new byte[0] : todo(s); } String tipo = r == 302 ? c.getHeaderField("Location") : c.getContentType();
                responde(g, i, r, "gzip".equals(c.getHeaderField("Content-Encoding")), tipo == null ? "text/plain" : tipo, d);
            } catch (IOException e) { responde(g, i, 503, false, "application/json", bytes("{\"error\":\"La mesa no responde.\"}")); } finally { if (c != null) c.disconnect(); }
        }
        private byte[] bytes(String t) { return t.getBytes(StandardCharsets.UTF_8); }
        private void responde(int g, int i, int c, boolean gz, String tipo, byte[] d) { byte[] t = bytes(tipo); if (t.length > 255) t = new byte[0]; ByteBuffer h = ByteBuffer.allocate(12); h.putInt(g).putInt(i).putShort((short) c).put((byte) (gz ? 1 : 0)).put((byte) t.length); trama(2, h.array(), t, d); }
    }
}
