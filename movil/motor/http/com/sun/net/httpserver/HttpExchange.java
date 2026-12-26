package com.sun.net.httpserver;

import java.io.*;
import java.net.*;

/** Una petición y su respuesta. */
public class HttpExchange {
    private final Socket s; private final String metodo; private final URI uri; private final Headers pide, da = new Headers(); private final InputStream cuerpo; private final OutputStream sale; boolean enviada;
    HttpExchange(Socket s, String metodo, URI uri, Headers pide, InputStream cuerpo) throws IOException { this.s = s; this.metodo = metodo; this.uri = uri; this.pide = pide; this.cuerpo = cuerpo; sale = new BufferedOutputStream(s.getOutputStream(), 16384); }
    public String getRequestMethod() { return metodo; }
    public URI getRequestURI() { return uri; }
    public Headers getRequestHeaders() { return pide; }
    public Headers getResponseHeaders() { return da; }
    public InputStream getRequestBody() { return cuerpo; }
    public OutputStream getResponseBody() { return sale; }
    public InetSocketAddress getRemoteAddress() { return (InetSocketAddress) s.getRemoteSocketAddress(); }
    public void sendResponseHeaders(int c, long n) throws IOException {
        enviada = true; StringBuilder b = new StringBuilder("HTTP/1.1 ").append(c).append(c < 400 ? " OK" : " Error").append("\r\n"); da.set("Content-Length", String.valueOf(Math.max(0, n))); da.set("Connection", "close");
        da.m.forEach((k, l) -> { for (String v : l) b.append(k).append(": ").append(v.replaceAll("[\\r\\n]", " ")).append("\r\n"); }); sale.write(b.append("\r\n").toString().getBytes("ISO-8859-1"));
    }
    public void close() { try { sale.flush(); s.shutdownOutput(); } catch (IOException ignored) { } try { s.close(); } catch (IOException ignored) { } }
}
