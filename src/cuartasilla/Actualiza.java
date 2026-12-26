package cuartasilla;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;

/**
 * Actualizaciones desde las publicaciones de GitHub. Cada una lleva un «version.json» firmado con la clave del proyecto; sin
 * esa firma no se acepta nada, aunque venga del repositorio. La versión nueva se guarda aparte y se usa al volver a arrancar.
 */
final class Actualiza {
    static final String REPO = "DarkZ000/cuarta-silla", WEB = System.getProperty("cuartasilla.versiones", "https://github.com/" + REPO + "/releases");
    static final int REINICIA = 75;
    private final Path dir; volatile String estado = "", nueva = "", notas = "", error = "", lista = ""; volatile long mirado;
    Actualiza(Path home) { dir = home.resolve("versiones"); }

    static int compara(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\."); for (int i = 0; i < Math.max(x.length, y.length); i++) { int c = Integer.compare(i < x.length ? Comun.entero(x[i]) : 0, i < y.length ? Comun.entero(y[i]) : 0); if (c != 0) return c; } return 0;
    }
    /** Lee el aviso de versión solo si la firma es buena. */
    static Map<String, Object> comprueba(byte[] json, byte[] firma) throws Exception {
        byte[] k; try (InputStream in = Actualiza.class.getResourceAsStream("/web/firma.pub")) { if (in == null) throw new IOException("Falta la clave de firma."); k = Base64.getMimeDecoder().decode(in.readAllBytes()); }
        Signature s = Signature.getInstance("SHA256withRSA"); s.initVerify(KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(k))); s.update(json);
        boolean ok; try { ok = s.verify(Base64.getMimeDecoder().decode(firma)); } catch (SignatureException | IllegalArgumentException e) { ok = false; } if (!ok) throw new SecurityException("La actualización no lleva una firma válida. No la he instalado.");
        Map<String, Object> m = Json.obj(Json.parse(new String(json, "UTF-8"))); if (!Json.str(m.get("version")).matches("\\d{1,4}(\\.\\d{1,4}){1,3}")) throw new IOException("Aviso de versión ilegible."); return m;
    }
    static String huella(Path p) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256"); try (InputStream in = Files.newInputStream(p)) { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) d.update(b, 0, n); } return HexFormat.of().formatHex(d.digest());
    }
    private static HttpResponse<InputStream> pide(String u) throws Exception { return Forge.HTTP.send(HttpRequest.newBuilder(URI.create(u)).timeout(java.time.Duration.ofSeconds(60)).header("User-Agent", Forge.UA).build(), HttpResponse.BodyHandlers.ofInputStream()); }
    private static byte[] trae(String u) throws Exception { HttpResponse<InputStream> r = pide(u); try (InputStream in = r.body()) { if (r.statusCode() == 404) return null; if (r.statusCode() != 200) throw new IOException("GitHub ha respondido " + r.statusCode() + "."); return in.readNBytes(200_000); } }

    /** Busca una versión nueva y, si la hay, la descarga y la deja lista. */
    synchronized void busca() {
        error = ""; estado = "Buscando actualizaciones";
        try {
            byte[] j = trae(WEB + "/latest/download/version.json"), f = j == null ? null : trae(WEB + "/latest/download/version.json.sig"); mirado = System.currentTimeMillis(); if (j == null || f == null) return;
            Map<String, Object> m = comprueba(j, f); String v = Json.str(m.get("version")); if (compara(v, App.VERSION) <= 0) { nueva = lista = ""; return; } nueva = v; notas = Json.str(m.get("notas")); if (v.equals(lista)) return;
            Files.createDirectories(dir); Path d = dir.resolve(v), jar = d.resolve("cuarta-silla.jar"); String h = Json.str(m.get("jar"));
            if (!Files.exists(d.resolve("fallida")) && !(Files.exists(jar) && huella(jar).equals(h))) {
                estado = "Descargando la versión " + v; Path t = Files.createTempFile(dir, "baja", null);
                try { HttpResponse<InputStream> r = pide(WEB + "/download/v" + v + "/cuarta-silla.jar"); try (InputStream in = r.body()) { if (r.statusCode() != 200) throw new IOException("GitHub ha respondido " + r.statusCode() + "."); Files.copy(in, t, StandardCopyOption.REPLACE_EXISTING); }
                    if (!huella(t).equals(h)) throw new SecurityException("La descarga no coincide con lo publicado. No la he instalado."); Files.createDirectories(d); Files.write(d.resolve("version.json"), j); Files.write(d.resolve("version.json.sig"), f); Files.move(t, jar, StandardCopyOption.REPLACE_EXISTING);
                } finally { Files.deleteIfExists(t); }
            }
            if (Files.exists(d.resolve("fallida"))) throw new IOException("La versión " + v + " no ha llegado a arrancar. Sigo con la " + App.VERSION + "."); lista = v;
        } catch (IOException e) { error = e instanceof java.net.ConnectException || e instanceof HttpTimeoutException || e instanceof java.net.UnknownHostException ? "No hay conexión con GitHub." : e.getMessage(); }
        catch (Exception e) { error = String.valueOf(e.getMessage()); } finally { estado = ""; }
    }
    Map<String, Object> json(boolean auto) { return Map.of("auto", auto, "estado", estado, "nueva", nueva, "notas", notas, "error", error, "lista", lista, "mirado", mirado); }

    /** La versión descargada más nueva que esta, comprobada otra vez antes de usarla. */
    static Path mejor(Path home) {
        Path dir = home.resolve("versiones"), r = null; String v = App.VERSION; if (!Files.isDirectory(dir)) return null;
        try (DirectoryStream<Path> l = Files.newDirectoryStream(dir)) {
            for (Path d : l) try { String n = d.getFileName().toString(); Path j = d.resolve("cuarta-silla.jar"); if (!n.matches("[0-9.]+") || !Files.exists(j) || Files.exists(d.resolve("fallida")) || compara(n, v) <= 0) continue;
                Map<String, Object> m = comprueba(Files.readAllBytes(d.resolve("version.json")), Files.readAllBytes(d.resolve("version.json.sig"))); if (!n.equals(m.get("version")) || !huella(j).equals(m.get("jar"))) continue; r = j; v = n; } catch (Exception e) { System.err.println("No uso " + d.getFileName() + ": " + e.getMessage()); }
        } catch (IOException e) { return null; } return r;
    }
    /** Arranca la versión descargada y espera a que termine. Devuelve false si no hay ninguna o si no ha podido arrancar. */
    static boolean releva(Path home) throws Exception {
        while (true) {
            Path j = mejor(home); if (j == null) return false; long t = System.currentTimeMillis(); List<String> c = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Dfile.encoding=UTF-8", "-Dcuartasilla.relevo=true"));
            for (String p : System.getProperties().stringPropertyNames()) if (p.startsWith("cuartasilla.") && !p.equals("cuartasilla.relevo")) c.add("-D" + p + "=" + System.getProperty(p)); c.addAll(List.of("-jar", j.toString()));
            Process p = new ProcessBuilder(c).inheritIO().start(); Thread fin = new Thread(p::destroy); Runtime.getRuntime().addShutdownHook(fin); int x = p.waitFor(); try { Runtime.getRuntime().removeShutdownHook(fin); } catch (IllegalStateException e) { return true; }
            if (x == REINICIA) { System.setProperty("cuartasilla.noopen", "true"); continue; } if (x == 1 && System.currentTimeMillis() - t < 20_000) { Files.writeString(j.resolveSibling("fallida"), "no arrancó"); System.err.println("La versión nueva no arranca; sigo con la anterior."); continue; } return true;
        }
    }
    /** Borra las versiones que ya no hacen falta. */
    static void limpia(Path home) {
        Path dir = home.resolve("versiones"); if (!Files.isDirectory(dir)) return;
        try (DirectoryStream<Path> l = Files.newDirectoryStream(dir)) { for (Path d : l) if (d.getFileName().toString().matches("[0-9.]+") && compara(d.getFileName().toString(), App.VERSION) < 0) { for (String n : List.of("cuarta-silla.jar", "version.json", "version.json.sig", "fallida")) Files.deleteIfExists(d.resolve(n)); Files.deleteIfExists(d); } } catch (IOException ignored) { }
    }
}
