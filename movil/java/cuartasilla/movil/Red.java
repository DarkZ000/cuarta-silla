package cuartasilla.movil;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

final class Red {
    static final String UA = "CuartaSillaMovil/0.4 (uso personal)";
    static final class Respuesta { int codigo; byte[] datos; String tipo, espera; String texto() throws IOException { return new String(datos, "UTF-8"); } }
    static Respuesta pide(String url, String ficha, String cuerpo, int plazo) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(plazo); c.setReadTimeout(plazo); c.setUseCaches(false); c.setRequestProperty("User-Agent", UA); c.setRequestProperty("Accept", "application/json;q=0.9,*/*;q=0.8"); if (ficha != null && !ficha.isEmpty()) c.setRequestProperty("X-Ficha", ficha);
            if (cuerpo != null) { byte[] b = cuerpo.getBytes("UTF-8"); c.setRequestMethod("POST"); c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json"); c.setFixedLengthStreamingMode(b.length); c.getOutputStream().write(b); }
            Respuesta r = new Respuesta(); r.codigo = c.getResponseCode(); r.tipo = String.valueOf(c.getContentType()); r.espera = c.getHeaderField("Retry-After"); InputStream in = r.codigo >= 400 ? c.getErrorStream() : c.getInputStream(); ByteArrayOutputStream o = new ByteArrayOutputStream();
            if (in != null) { byte[] b = new byte[16384]; int n; while ((n = in.read(b)) > 0) { o.write(b, 0, n); if (o.size() > 12000000) throw new IOException("Respuesta demasiado grande"); } in.close(); } r.datos = o.toByteArray(); return r;
        } finally { c.disconnect(); }
    }
    private Red() { }
}
