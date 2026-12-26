package com.sun.net.httpserver;

import java.io.*;
import java.net.*;
import java.util.concurrent.Executor;

/** Servidor HTTP mínimo con la parte de la interfaz de Java que usa la mesa. Android no trae el original. */
public class HttpServer {
    private final ServerSocket ss; private Executor e = r -> new Thread(r, "http").start(); private HttpHandler h; private volatile boolean fin;
    private HttpServer(ServerSocket ss) { this.ss = ss; }
    public static HttpServer create(InetSocketAddress a, int cola) throws IOException { ServerSocket s = new ServerSocket(); s.setReuseAddress(true); s.bind(a, cola > 0 ? cola : 50); return new HttpServer(s); }
    public void setExecutor(Executor x) { e = x; }
    public void createContext(String ruta, HttpHandler x) { h = x; }
    public InetSocketAddress getAddress() { return (InetSocketAddress) ss.getLocalSocketAddress(); }
    public void start() {
        Thread t = new Thread(() -> { while (!fin) try { Socket s = ss.accept(); e.execute(() -> atiende(s)); } catch (IOException x) { if (!fin) try { Thread.sleep(50); } catch (InterruptedException i) { return; } } }, "acepta"); t.setDaemon(true); t.start();
    }
    public void stop(int s) { fin = true; try { ss.close(); } catch (IOException ignored) { } }

    private void atiende(Socket s) {
        try {
            s.setSoTimeout(30000); s.setTcpNoDelay(true); InputStream in = new BufferedInputStream(s.getInputStream(), 16384); String l = linea(in); String[] p = l == null ? new String[0] : l.split(" "); if (p.length != 3) { s.close(); return; }
            Headers c = new Headers(); int n = 0; while ((l = linea(in)) != null && !l.isEmpty()) { int i = l.indexOf(':'); if (i > 0) c.add(l.substring(0, i).trim(), l.substring(i + 1).trim()); if (++n > 100) { s.close(); return; } }
            String t = c.getFirst("Content-Length"); int q = t == null ? 0 : Integer.parseInt(t); if (q < 0 || q > 4_000_000) { s.close(); return; } byte[] b = new byte[q]; new DataInputStream(in).readFully(b);
            HttpExchange x = new HttpExchange(s, p[0], new URI(p[1]), c, new ByteArrayInputStream(b)); try { h.handle(x); } finally { x.close(); }
        } catch (Exception x) { try { s.close(); } catch (IOException ignored) { } }
    }
    private static String linea(InputStream in) throws IOException { StringBuilder b = new StringBuilder(); int c; while ((c = in.read()) >= 0 && c != '\n') { if (c != '\r') b.append((char) c); if (b.length() > 16384) throw new IOException("Cabecera demasiado larga"); } return c < 0 && b.length() == 0 ? null : b.toString(); }
}
