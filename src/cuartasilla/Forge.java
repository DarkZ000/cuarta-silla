package cuartasilla;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.regex.*;
import java.util.stream.*;

/** Instala, configura y arranca Forge. */
final class Forge {
    /** Versión con la que está hecha y probada la mesa: el motor cambia por dentro entre versiones. */
    static final String PROBADA = "2.0.16", API = "https://api.github.com/repos/Card-Forge/forge/releases/tags/forge-" + PROBADA;
    static final String UA = "CuartaSilla/0.1 (launcher personal de Commander)";
    static final HttpClient HTTP = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(java.time.Duration.ofSeconds(15)).build();
    final Path home; Path dir; Process proc;
    volatile String phase = "", error = ""; volatile int percent = -1;

    Forge(Path home) { this.home = home; }

    static Path jar(Path d) {
        if (d == null || !Files.isDirectory(d)) return null;
        try (Stream<Path> s = Files.list(d)) {
            return s.filter(p -> p.getFileName().toString().matches("forge-gui-desktop-.*-jar-with-dependencies\\.jar")).sorted(Comparator.reverseOrder()).findFirst().orElse(null);
        } catch (IOException e) { return null; }
    }
    static boolean valid(Path d) { return jar(d) != null && Files.isDirectory(d.resolve("res/cardsfolder")); }
    String version() { Path j = jar(dir); if (j == null) return ""; Matcher m = Pattern.compile("desktop-(.+?)-jar-with").matcher(j.getFileName().toString()); return m.find() ? m.group(1) : ""; }

    /** Misma carpeta de usuario que usa Forge, respetando forge.profile.properties. */
    Path userDir() {
        String h = System.getProperty("user.home"), os = System.getProperty("os.name").toLowerCase();
        Path def = Path.of(h, ".forge");
        if (os.contains("windows")) { String a = System.getenv("APPDATA"); if (a != null && !a.isEmpty()) def = Path.of(a, "Forge"); }
        else if (os.contains("mac")) def = Path.of(h, "Library", "Application Support", "Forge");
        String u = profile("userDir"); return u.isEmpty() ? def : (dir == null ? Path.of(u) : dir.resolve(u));
    }
    Path decks() {
        String u = profile("decksDir"); Path base = u.isEmpty() ? userDir().resolve("decks") : dir.resolve(u);
        return base.resolve("commander");
    }
    private String profile(String k) {
        if (dir == null) return "";
        Path f = dir.resolve("forge.profile.properties"); if (!Files.exists(f)) return "";
        Properties p = new Properties(); try (InputStream in = Files.newInputStream(f)) { p.load(in); } catch (IOException e) { return ""; }
        return p.getProperty(k, "").trim();
    }
    boolean running() { return proc != null && proc.isAlive(); }

    static Map<String, Object> latest() throws Exception {
        HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(API)).header("User-Agent", UA).header("Accept", "application/vnd.github+json").build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) throw new IOException("GitHub respondió " + r.statusCode());
        return pick(Json.obj(Json.parse(r.body())));
    }
    static Map<String, Object> pick(Map<String, Object> rel) throws IOException {
        for (Object o : Json.arr(rel.get("assets"))) {
            Map<String, Object> a = Json.obj(o); String n = Json.str(a.get("name")).toLowerCase();
            if (n.matches("forge-(installer|gui-desktop)-.*\\.tar\\.bz2") && !n.contains("osx"))
                return Map.of("version", Json.str(rel.get("tag_name")).replace("forge-", ""), "url", Json.str(a.get("browser_download_url")), "size", a.getOrDefault("size", 0), "sha", Json.str(a.get("digest")).replace("sha256:", ""), "file", Json.str(a.get("name")));
        }
        throw new IOException("Esa versión de Forge no trae el paquete de escritorio esperado. Instálalo a mano e indícame la carpeta en Ajustes.");
    }

    /** Descarga desde el GitHub oficial, comprueba la huella y descomprime en una carpeta nueva. */
    void install(Runnable done) {
        if (percent >= 0) return; percent = 0; error = ""; phase = "Buscando Forge " + PROBADA;
        Thread t = new Thread(() -> {
            Path tmp = null, un = null;
            try {
                Map<String, Object> rel = latest(); String v = Json.str(rel.get("version")), url = Json.str(rel.get("url"));
                if (!url.startsWith("https://github.com/Card-Forge/forge/")) throw new IOException("Dirección de descarga inesperada: " + url);
                if (!v.matches("[A-Za-z0-9._-]+")) throw new IOException("Versión con nombre inesperado: " + v);
                Path target = home.resolve("forge").resolve(v);
                if (!valid(target)) {
                    Files.createDirectories(target.getParent()); tmp = target.resolveSibling(v + ".tar.bz2"); un = target.resolveSibling(v + ".parcial");
                    phase = "Descargando Forge " + v;
                    MessageDigest md = MessageDigest.getInstance("SHA-256");
                    HttpResponse<InputStream> r = HTTP.send(HttpRequest.newBuilder(URI.create(url)).header("User-Agent", UA).build(), HttpResponse.BodyHandlers.ofInputStream());
                    if (r.statusCode() != 200) throw new IOException("La descarga respondió " + r.statusCode());
                    long size = Math.max(1, r.headers().firstValueAsLong("content-length").orElse(((Number) rel.get("size")).longValue())), got = 0;
                    try (InputStream in = r.body(); OutputStream out = Files.newOutputStream(tmp)) {
                        byte[] b = new byte[1 << 16]; int n;
                        while ((n = in.read(b)) > 0) { out.write(b, 0, n); md.update(b, 0, n); got += n; percent = (int) Math.min(99, got * 100 / size); }
                    }
                    String sha = HexFormat.of().formatHex(md.digest()), want = Json.str(rel.get("sha"));
                    if (!want.isEmpty() && !want.equalsIgnoreCase(sha)) throw new IOException("La descarga está dañada (la huella no coincide). Vuelve a intentarlo.");
                    phase = "Descomprimiendo"; wipe(un); Files.createDirectories(un);
                    unpack(tmp, un);
                    Path root = un; if (!valid(root)) try (Stream<Path> s = Files.list(un)) { root = s.filter(Forge::valid).findFirst().orElse(null); }
                    if (root == null) throw new IOException("El paquete descargado no tiene la estructura esperada.");
                    wipe(target); Files.move(root, target);
                }
                dir = target; phase = ""; done.run();
            } catch (Exception e) { error = e.getMessage() == null ? e.toString() : e.getMessage(); phase = ""; }
            finally { percent = -1; try { if (tmp != null) Files.deleteIfExists(tmp); if (un != null) wipe(un); } catch (IOException ignored) { } }
        }, "instalar"); t.setDaemon(true); t.start();
    }
    static void unpack(Path tar, Path to) throws Exception {
        Process p;
        try { p = new ProcessBuilder("tar", "-xjf", tar.toString(), "-C", to.toString()).redirectErrorStream(true).start(); }
        catch (IOException e) { throw new IOException("Hace falta el programa «tar» para descomprimir Forge."); }
        String out = new String(p.getInputStream().readAllBytes()); if (p.waitFor() != 0) throw new IOException("No se pudo descomprimir: " + out.lines().limit(2).collect(Collectors.joining(" ")));
    }
    private static void wipe(Path p) throws IOException {
        if (!Files.exists(p)) return;
        try (Stream<Path> w = Files.walk(p)) { for (Path x : w.sorted(Comparator.reverseOrder()).toList()) Files.delete(x); }
    }

    /** Pone la lista de baneadas del launcher en Forge; guarda la original al lado. */
    boolean syncBans(Rules rules) throws IOException {
        Path f = dir.resolve("res/formats/Casual/Commander.txt"); if (!Files.exists(f)) return false;
        List<String> ls = new ArrayList<>(Files.readAllLines(f)); String want = "Banned:" + String.join("; ", rules.bannedNames); boolean ch = false;
        for (int i = 0; i < ls.size(); i++) if (ls.get(i).startsWith("Banned:") && !ls.get(i).equals(want)) { ls.set(i, want); ch = true; }
        if (ch) { Path o = home.resolve("Commander-original-" + version() + ".txt"); if (!Files.exists(o)) Files.copy(f, o); Files.write(f, ls); }
        return ch;
    }

    private static List<String> lines(Path p) throws IOException {
        try { return Files.readAllLines(p, StandardCharsets.UTF_8); } catch (MalformedInputException e) { return Files.readAllLines(p, StandardCharsets.ISO_8859_1); }
    }
    static List<String> withPrefs(List<String> lines, Map<String, String> set) {
        Map<String, String> left = new LinkedHashMap<>(set); List<String> out = new ArrayList<>();
        for (String l : lines) { int e = l.indexOf('='); String k = e < 0 ? l : l.substring(0, e); if (left.containsKey(k)) out.add(k + "=" + left.remove(k)); else out.add(l); }
        left.forEach((k, v) -> out.add(k + "=" + v)); return out;
    }

    // ---- Mesa propia: el motor de Forge en un proceso aparte, sin su interfaz ----
    static final int PUERTO = 36743; Process mesa; String codigo = "", clave = ""; int puerto = PUERTO;
    boolean mesaViva() { return mesa != null && mesa.isAlive(); }
    synchronized void cerrarMesa() { if (mesa == null) return; Process m = mesa; mesa = null; m.destroy(); try { if (!m.waitFor(4, java.util.concurrent.TimeUnit.SECONDS)) m.destroyForcibly().waitFor(3, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
    static final class Ocupada extends App.Bad { Ocupada() { super("Hay otra mesa abierta de antes."); } }
    /** Mesas que dejó abiertas otro launcher (o una versión anterior) de este mismo usuario. */
    private List<ProcessHandle> huerfanas() {
        List<ProcessHandle> l = new ArrayList<>(); long mia = mesa == null ? -1 : mesa.pid(); String yo = ProcessHandle.current().info().user().orElse("");
        try { String[] a = Files.readString(home.resolve("mesa.pid")).trim().split(" "); ProcessHandle.of(Long.parseLong(a[0])).filter(h -> h.pid() != mia && h.isAlive() && a[1].equals(inicio(h))).ifPresent(l::add); } catch (IOException | RuntimeException ignored) { }
        ProcessHandle.allProcesses().filter(h -> h.pid() != mia && h.info().commandLine().orElse("").contains("cuartasilla.Mesa ") && h.info().user().orElse("").equals(yo) && !l.contains(h)).forEach(l::add); return l;
    }
    private static String inicio(ProcessHandle h) { return h.info().startInstant().map(i -> String.valueOf(i.toEpochMilli())).orElse("?"); }
    private static boolean ocupado() { try (java.net.Socket s = new java.net.Socket()) { s.connect(new java.net.InetSocketAddress("127.0.0.1", PUERTO), 400); return true; } catch (IOException e) { return false; } }

    /** practica: rivales automáticos de una mesa de práctica; negativo si se va a jugar desde el móvil; 0, mesa normal. */
    int practica;
    synchronized void abrirMesa(Rules rules, boolean forzar, int rivales, String suCodigo, String puente) throws Exception {
        if (mesaViva()) return;
        if (ocupado()) {
            List<ProcessHandle> l = huerfanas(); if (l.isEmpty()) throw new App.Bad("Otro programa está usando el puerto " + PUERTO + ". Si tienes Forge abierto con una partida en red, ciérralo y vuelve a intentarlo.");
            if (!forzar) throw new Ocupada(); l.forEach(ProcessHandle::destroy);
            for (int i = 0; i < 50 && ocupado(); i++) { if (i == 25) l.forEach(ProcessHandle::destroyForcibly); Thread.sleep(120); }
        } if (!valid(dir)) throw new IOException("Forge no está instalado todavía.");
        if (!version().equals(PROBADA)) throw new IOException("La mesa necesita Forge " + PROBADA + " y tienes la " + version() + ". Instala la versión probada desde Ajustes.");
        syncBans(rules);
        java.security.SecureRandom r = new java.security.SecureRandom(); codigo = suCodigo;
        byte[] b = new byte[24]; r.nextBytes(b); clave = HexFormat.of().formatHex(b);
        Path self = Path.of(Forge.class.getProtectionDomain().getCodeSource().getLocation().toURI()), motor = home.resolve("motor"); Files.createDirectories(motor);
        List<String> cmd = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx3g", "-Dfile.encoding=UTF-8", "-Djava.awt.headless=true", "-Duser.home=" + motor, "-Dmesa.version=" + version()));
        for (String o : List.of("java.util", "java.lang", "java.text", "java.lang.reflect")) { cmd.add("--add-opens"); cmd.add("java.base/" + o + "=ALL-UNNAMED"); }
        cmd.addAll(List.of("-cp", self + File.pathSeparator + jar(dir), "cuartasilla.Mesa", dir.toString(), home.toString(), String.valueOf(PUERTO)));
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(motor.toFile()).redirectErrorStream(true).redirectOutput(home.resolve("mesa-salida.log").toFile());
        pb.environment().put("MESA_CODIGO", codigo); pb.environment().put("MESA_CLAVE", clave); pb.environment().put("MESA_PUENTE", puente); pb.environment().put("MESA_PRACTICA", String.valueOf(Math.abs(rivales))); pb.environment().put("APPDATA", motor.toString()); pb.environment().put("LOCALAPPDATA", motor.toString());
        practica = rivales; mesa = pb.start(); Files.writeString(home.resolve("mesa.pid"), mesa.pid() + " " + inicio(mesa.toHandle()));
        for (int i = 0; i < 80; i++) { if (!mesa.isAlive()) break; try (java.net.Socket s = new java.net.Socket()) { s.connect(new java.net.InetSocketAddress("127.0.0.1", PUERTO), 300); Thread.sleep(150); if (mesa.isAlive()) return; } catch (IOException e) { Thread.sleep(250); } }
        cerrarMesa(); throw new IOException("La mesa no ha podido abrirse. El detalle está en mesa-salida.log.");
    }
    /** Se sienta en una mesa (propia o ajena) con el mazo elegido y devuelve la dirección para el navegador. */
    static String sentarse(String base, Map<String, Object> quien, Deck mazo, List<Object> mios) throws Exception {
        Map<String, Object> r = pide(base + "/api/entrar", "", quien); String f = Json.str(r.get("ficha"));
        for (int i = 0; ; i++) try { pide(base + "/api/accion", f, Map.of("tipo", "mazo", "mazo", mazo.json())); break; }
            catch (App.Bad e) { if (e.getMessage().contains("ya ha empezado")) break; if (!e.getMessage().contains("leyendo") || i > 120) throw e; Thread.sleep(500); }
        // El resto de sus mazos, para poder cambiar desde la propia mesa. Una mesa de una versión anterior no lo admite, y no pasa nada
        try { pide(base + "/api/accion", f, Map.of("tipo", "mazos", "l", mios)); } catch (App.Bad e) { }
        return base + "/#f=" + f;
    }
    private static Map<String, Object> pide(String url, String ficha, Map<String, Object> b) throws Exception {
        HttpResponse<String> r;
        try { r = HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(java.time.Duration.ofSeconds(12)).header("Content-Type", "application/json").header("X-Ficha", ficha).POST(HttpRequest.BodyPublishers.ofString(Json.write(b))).build(), HttpResponse.BodyHandlers.ofString()); }
        catch (IOException e) { throw new App.Bad("La mesa no responde. Comprueba la dirección, que siga abierta y que estéis en la misma red privada."); }
        Map<String, Object> j; try { j = Json.obj(Json.parse(r.body())); } catch (RuntimeException e) { throw new App.Bad("En esa dirección no hay una mesa de Cuarta Silla."); }
        if (r.statusCode() != 200) throw new App.Bad(Json.str(j.getOrDefault("error", "La mesa ha respondido " + r.statusCode()))); return j;
    }

    void play(String player, String deck, boolean host, Rules rules) throws IOException {
        if (running()) throw new IOException("Forge ya está abierto. Ciérralo antes de lanzar otra partida.");
        if (!valid(dir)) throw new IOException("Forge no está instalado todavía.");
        syncBans(rules);
        // Forge lee y escribe este fichero con la codificación por defecto de Java (UTF-8 desde Java 18; en Java 17 se la pasamos)
        Path prefs = userDir().resolve("preferences/forge.preferences"); Files.createDirectories(prefs.getParent());
        boolean fresh = !Files.exists(prefs); Map<String, String> m = new LinkedHashMap<>();
        if (fresh) m.put("UI_LANGUAGE", "es-ES");
        if (!player.isBlank()) m.put("PLAYER_NAME", player.replaceAll("[=\\p{Cntrl}]", ""));
        m.put("UI_LOBBY_SETUP", "variants:Commander");
        // En una sala ajena no se sabe qué asiento toca, así que se deja elegido en todos
        if (!deck.isBlank()) for (int i = 1; i <= (host ? 1 : 8); i++) m.put("COMMANDER_P" + i + "_DECK_STATE", "COMMANDER_DECK;" + deck);
        Files.write(prefs, withPrefs(fresh ? List.of() : lines(prefs), m));
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Path log = home.resolve("forge-salida.log");
        proc = new ProcessBuilder(java, "-Xmx4096m", "-Dio.netty.tryReflectionSetAccessible=true", "-Dfile.encoding=UTF-8", "-jar", jar(dir).toString())
                .directory(dir.toFile()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
    }
}
