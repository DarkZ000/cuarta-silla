package cuartasilla;

import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import java.util.stream.*;

/** Servidor local (solo accesible desde este ordenador) que sirve la interfaz y conecta con Forge. */
public final class App {
    static final String VERSION = "0.10.1"; static final int FORGE_PORT = 36743;
    final Path home; final Forge forge; final String token; int port;
    volatile CardDb db; volatile Rules rules; volatile String loading = "", loadError = "";
    Map<String, Object> cfg = new LinkedHashMap<>();
    final Imagenes imagenes; final Actualiza actualiza; final Amigos amigos; final Puente puente; private HttpServer servidor;
    boolean auto() { return !Boolean.FALSE.equals(cfg.get("auto")); }

    App(Path home) throws IOException {
        this.home = home; Files.createDirectories(home.resolve("imagenes")); Files.createDirectories(home.resolve("papelera")); imagenes = new Imagenes(home.resolve("imagenes"));
        byte[] b = new byte[24]; new SecureRandom().nextBytes(b); token = HexFormat.of().formatHex(b);
        Path c = home.resolve("ajustes.json");
        if (Files.exists(c)) try { cfg.putAll(Json.obj(Json.parse(Files.readString(c)))); } catch (Exception e) { System.err.println("Ajustes ilegibles; se empieza de cero."); }
        forge = new Forge(home); actualiza = new Actualiza(home); amigos = new Amigos(cfg, () -> { try { saveCfg(); } catch (IOException e) { throw new UncheckedIOException(e); } }); puente = new Puente(cfg, () -> { try { saveCfg(); } catch (IOException e) { throw new UncheckedIOException(e); } });
        String d = Json.str(cfg.get("forgeDir")); if (!d.isEmpty() && Forge.valid(Path.of(d))) forge.dir = Path.of(d);
        if (forge.dir != null) reload();
    }

    static Path defaultHome() {
        String o = System.getProperty("cuartasilla.home"); if (o != null) return Path.of(o);
        String h = System.getProperty("user.home"), os = System.getProperty("os.name").toLowerCase();
        if (os.contains("windows") && System.getenv("LOCALAPPDATA") != null) return Path.of(System.getenv("LOCALAPPDATA"), "CuartaSilla");
        if (os.contains("mac")) return Path.of(h, "Library", "Application Support", "CuartaSilla");
        String x = System.getenv("XDG_DATA_HOME"); return (x != null && x.startsWith("/") ? Path.of(x) : Path.of(h, ".local", "share")).resolve("cuarta-silla");
    }

    synchronized void saveCfg() throws IOException { atomic(home.resolve("ajustes.json"), Json.write(cfg)); }
    static void atomic(Path p, String s) throws IOException {
        Files.createDirectories(p.getParent()); Path t = Files.createTempFile(p.getParent(), ".tmp", null);
        Files.writeString(t, s); Files.move(t, p, StandardCopyOption.REPLACE_EXISTING);
    }
    Map<String, Object> rulesJson() throws IOException {
        Path p = home.resolve("reglas.json");
        String own = new String(res("reglas.json"), StandardCharsets.UTF_8); Map<String, Object> base = Json.obj(Json.parse(own));
        if (Files.exists(p)) try { Map<String, Object> m = Json.obj(Json.parse(Files.readString(p))); if (Json.str(m.get("fecha")).compareTo(Json.str(base.get("fecha"))) >= 0) return m; } catch (Exception e) { System.err.println("reglas.json ilegible; uso las incluidas."); }
        return base;
    }
    void reload() {
        loading = "Leyendo las cartas de Forge"; loadError = "";
        Thread t = new Thread(() -> {
            try { CardDb n = CardDb.load(forge.dir.resolve("res")); rules = Rules.load(rulesJson(), n.forgeBanned); imagenes.nombres = n.porEdicion(); db = n; }
            catch (Exception e) { e.printStackTrace(); loadError = "No pude leer las cartas: " + e.getMessage(); }
            loading = "";
        }, "cartas"); t.setDaemon(true); t.start();
    }

    byte[] res(String n) throws IOException { try (InputStream in = App.class.getResourceAsStream("/web/" + n)) { if (in == null) throw new FileNotFoundException(n); return in.readAllBytes(); } }

    void start(int want) throws IOException {
        HttpServer s;
        try { s = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), want), 0); }
        catch (BindException e) { s = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0); }
        port = s.getAddress().getPort(); s.setExecutor(Executors.newFixedThreadPool(12, r -> { Thread t = new Thread(r); t.setDaemon(false); return t; }));
        s.createContext("/", this::handle); s.start(); servidor = s;
        Thread t = new Thread(() -> { try { Thread.sleep(4000); while (true) { if (auto()) actualiza.busca(); Thread.sleep(6 * 3600_000L); } } catch (InterruptedException ignored) { } }, "actualiza"); t.setDaemon(true); t.start();
    }

    record Reply(int code, String type, byte[] body) { }
    static Reply json(Object o) { return new Reply(200, "application/json; charset=utf-8", Json.write(o).getBytes(StandardCharsets.UTF_8)); }
    static class Bad extends RuntimeException { Bad(String m) { super(m); } }

    void handle(HttpExchange x) throws IOException {
        Reply r;
        try {
            // Solo se atiende a la propia página: nada de otras webs abiertas en el navegador
            String host = x.getRequestHeaders().getFirst("Host");
            if (host == null || !host.equals("127.0.0.1:" + port) && !host.equals("localhost:" + port)) r = new Reply(403, "text/plain", "No permitido".getBytes());
            else {
                String path = x.getRequestURI().getPath(); Map<String, String> q = Comun.query(x.getRequestURI().getRawQuery());
                if (path.startsWith("/api/")) {
                    if (!token.equals(x.getRequestHeaders().getFirst("X-Token"))) r = new Reply(403, "text/plain", "No permitido".getBytes());
                    else {
                        boolean post = x.getRequestMethod().equals("POST"); byte[] body = post ? x.getRequestBody().readNBytes(4_000_000) : new byte[0];
                        r = api(path.substring(5), post, q, post && body.length > 0 ? Json.obj(Json.parse(new String(body, StandardCharsets.UTF_8))) : Map.of());
                    }
                } else if (path.equals("/img")) r = token.equals(q.get("t")) ? image(q) : new Reply(403, "text/plain", new byte[0]);
                else if (path.equals("/hola")) r = new Reply(200, "text/plain; charset=utf-8", quien(home).getBytes(StandardCharsets.UTF_8));
                else r = file(path);
            }
        } catch (Forge.Ocupada e) { r = new Reply(409, "application/json; charset=utf-8", Json.write(Map.of("error", e.getMessage(), "ocupada", true)).getBytes(StandardCharsets.UTF_8)); }
        catch (Bad | IllegalArgumentException e) { r = new Reply(400, "application/json; charset=utf-8", Json.write(Map.of("error", String.valueOf(e.getMessage()))).getBytes(StandardCharsets.UTF_8)); }
        catch (Exception e) { e.printStackTrace(); r = new Reply(500, "application/json; charset=utf-8", Json.write(Map.of("error", friendly(e))).getBytes(StandardCharsets.UTF_8)); }
        Headers h = x.getResponseHeaders(); h.set("Content-Type", r.type); h.set("X-Content-Type-Options", "nosniff"); h.set("Referrer-Policy", "no-referrer");
        h.set("Content-Security-Policy", "default-src 'self'; connect-src 'self' " + Puente.NUBE + "; style-src 'self' 'unsafe-inline'; img-src 'self' data:; frame-ancestors 'none'");
        h.set("Cache-Control", r.type.startsWith("image/") || r.type.startsWith("font/") ? "private, max-age=86400" : "no-store");
        try { x.sendResponseHeaders(r.code, r.body.length == 0 ? -1 : r.body.length); if (r.body.length > 0) x.getResponseBody().write(r.body); } catch (IOException ignored) { } finally { x.close(); }
    }
    static String friendly(Exception e) {
        if (e instanceof ConnectException || e instanceof UnknownHostException || e instanceof HttpTimeoutException) return "No hay conexión con el servidor. Comprueba tu conexión a internet.";
        return e.getMessage() == null ? e.toString() : e.getMessage();
    }
    Reply file(String path) throws IOException {
        if (path.equals("/")) return new Reply(200, "text/html; charset=utf-8", new String(res("index.html"), StandardCharsets.UTF_8).replace("%TOKEN%", token).getBytes(StandardCharsets.UTF_8));
        String n = path.substring(1); if (!n.matches("[A-Za-z0-9-]+\\.(css|js|woff2|svg)|cambios\\.json")) return new Reply(404, "text/plain", new byte[0]);
        String t = n.endsWith("css") ? "text/css; charset=utf-8" : n.endsWith("js") ? "text/javascript; charset=utf-8" : n.endsWith("svg") ? "image/svg+xml" : n.endsWith("json") ? "application/json; charset=utf-8" : "font/woff2";
        try { return new Reply(200, t, res(n)); } catch (FileNotFoundException e) { return new Reply(404, "text/plain", new byte[0]); }
    }

    CardDb cards() { if (db == null) throw new Bad(loading.isEmpty() ? "Primero hay que instalar Forge: de ahí salen las cartas." : "Aún estoy leyendo las cartas. Prueba en unos segundos."); return db; }

    Reply api(String op, boolean post, Map<String, String> q, Map<String, Object> b) throws Exception {
        String key = (post ? "POST " : "GET ") + op;
        switch (key) {
            case "GET status": return json(status());
            case "POST install": forge.install(() -> { try { cfg.put("forgeDir", forge.dir.toString()); saveCfg(); } catch (IOException e) { throw new UncheckedIOException(e); } reload(); }); return json(status());
            case "GET latest": return json(Forge.latest());
            case "POST settings": {
                if (b.containsKey("player")) cfg.put("player", Json.str(b.get("player")).replaceAll("[=;\\p{Cntrl}]", "").trim());
                if (b.containsKey("forgeDir")) {
                    String d = Json.str(b.get("forgeDir")).trim(); if (d.startsWith("~")) d = System.getProperty("user.home") + d.substring(1);
                    Path p = Path.of(d); if (!Forge.valid(p)) throw new Bad("En esa carpeta no está Forge. Busca la que contiene el fichero forge-gui-desktop-…-jar-with-dependencies.jar.");
                    forge.dir = p.toAbsolutePath(); cfg.put("forgeDir", forge.dir.toString()); reload();
                }
                if (b.containsKey("auto")) { cfg.put("auto", Boolean.TRUE.equals(b.get("auto"))); if (auto()) new Thread(actualiza::busca).start(); }
                if (b.containsKey("lastHost")) cfg.put("lastHost", Json.str(b.get("lastHost")).trim());
                saveCfg(); return json(status());
            }
            case "GET search": {
                List<Card> l = cards().search(q, rules.banned, 80);
                return json(l.stream().map(c -> { Map<String, Object> m = c.json(false); m.put("gc", rules.gameChangers.contains(CardDb.key(c.front))); return m; }).toList());
            }
            case "GET card": {
                Card c = cards().find(q.getOrDefault("name", "")); if (c == null) throw new Bad("No conozco esa carta.");
                Map<String, Object> m = c.json(true); m.put("gc", rules.gameChangers.contains(CardDb.key(c.front))); m.put("banned", rules.banned.contains(c.nameKey)); return json(m);
            }
            case "GET decks": return json(decks());
            // Para sincronizar con la cuenta: todos enteros, y si alguno no se puede leer, error, que no parezca borrado
            case "GET todos": {
                CardDb c = cards(); List<Object> l = new ArrayList<>(); if (!Files.isDirectory(forge.decks())) return json(l);
                List<Path> fs; try (Stream<Path> s = Files.list(forge.decks())) { fs = s.filter(p -> p.toString().endsWith(".dck")).sorted().toList(); }
                for (Path p : fs) { Map<String, Object> m = Deck.fromForge(Files.readString(p), Comun.stem(p), c).json(); m.put("file", p.getFileName().toString()); l.add(m); } return json(l);
            }
            case "GET sesion": case "POST sesion": {
                if (b.containsKey("sesion")) { String antes = puente.ficha(); if (b.get("sesion") == null) cfg.remove("sesion"); else cfg.put("sesion", Json.obj(b.get("sesion"))); if (!antes.equals(puente.ficha()) && forge.mesaViva() && forge.practica == 0) { saveCfg(); puente.abre(amigos.mio()); } }
                if (b.containsKey("sinc")) cfg.put("sinc", Json.obj(b.get("sinc"))); if (post) saveCfg();
                Map<String, Object> m = new HashMap<>(); m.put("sesion", cfg.get("sesion")); m.put("sinc", cfg.get("sinc")); return json(m);
            }
            case "GET deck": { Path p = deckFile(q.get("file")); Map<String, Object> m = Deck.fromForge(Files.readString(p), Comun.stem(p), cards()).json(); m.put("file", p.getFileName().toString()); return json(m); }
            case "POST deck": return json(save(b));
            case "POST delete": { Path p = deckFile(Json.str(b.get("file"))); Files.move(p, home.resolve("papelera").resolve(System.currentTimeMillis() + "-" + p.getFileName())); return json(decks()); }
            case "POST analyze": return json(rules.analyze(Deck.of(b), cards()));
            case "POST import": return json(importDeck(Json.str(b.get("text")).trim(), Json.str(b.get("name"))));
            case "POST play": {
                String f = Json.str(b.get("file")), name = f.isEmpty() ? "" : Deck.fromForge(Files.readString(deckFile(f)), Comun.stem(deckFile(f)), cards()).name;
                forge.play(Json.str(cfg.get("player")), name, Boolean.TRUE.equals(b.get("host")), db == null ? Rules.load(rulesJson(), List.of()) : rules); return json(status());
            }
            case "POST mesa": {
                Deck d = elegido(b); String n = nombre(); forge.abrirMesa(rules, Boolean.TRUE.equals(b.get("forzar")), 0, amigos.mio(), puente.mesa(amigos.mio())); puente.abre(amigos.mio());
                return json(Map.of("url", Forge.sentarse("http://127.0.0.1:" + Forge.PUERTO, Map.of("clave", forge.clave, "nombre", n), d, mios())));
            }
            case "POST practica": {
                if (forge.mesaViva()) throw new Bad("Ya tienes una mesa abierta. Ciérrala antes de practicar."); boolean movil = Boolean.TRUE.equals(b.get("movil")); int r = Math.max(1, Math.min(5, Json.num(b.get("rivales"), 3)));
                Deck d = movil ? null : elegido(b); String n = movil ? "" : nombre(); cards(); forge.abrirMesa(rules, Boolean.TRUE.equals(b.get("forzar")), movil ? -r : r, Amigos.nuevo(6), "");
                return json(movil ? Map.of("movil", true) : Map.of("url", Forge.sentarse("http://127.0.0.1:" + Forge.PUERTO, Map.of("clave", forge.clave, "nombre", n), d, mios())));
            }
            case "POST unirse": {
                if (b.containsKey("amigo")) { String c = Json.str(b.get("amigo")); Deck d = elegido(b); String n = nombre(); return json(Map.of("url", Forge.sentarse(Amigos.base(amigos.sitio(c)), Map.of("codigo", c, "nombre", n), d, mios()))); }
                String[] m = Amigos.lee(Json.str(b.get("enlace"))); if (m == null) throw new Bad("Ese enlace no parece de una mesa. Pide que te lo pasen entero.");
                if (m[1] == null) throw new Bad("Al enlace le falta el código de la mesa. Pide que te lo pasen entero."); Deck d = elegido(b);
                String s = m[0], u = Forge.sentarse(Amigos.base(s), Map.of("codigo", m[1], "nombre", nombre()), d, mios()); if (!Boolean.TRUE.equals(b.get("grupo"))) { cfg.put("lastHost", Json.str(b.get("enlace")).trim()); saveCfg(); amigos.recuerda(s, m[1]); } return json(Map.of("url", u));
            }
            case "GET amigos": return json(q.containsKey("mira") ? amigos.mira(false) : amigos.lista());
            case "POST amigo": amigos.pon(Json.str(b.get("enlace")), Json.str(b.get("nombre")), Json.str(b.get("codigo"))); return json(amigos.mira(true));
            case "POST quitaamigo": amigos.quita(Json.str(b.get("codigo"))); return json(amigos.lista());
            case "POST puente": if (Boolean.TRUE.equals(b.get("usar"))) puente.enciende(); else puente.pon(Json.str(b.get("direccion"))); if (forge.mesaViva() && forge.practica == 0) puente.abre(amigos.mio()); return json(status());
            case "POST clavepuente": return json(Map.of("clave", puente.nuevaClave()));
            case "GET invitacion": return json(Map.of("t", puente.url() + "/#" + puente.clave()));
            case "POST nuevocodigo": if (forge.mesaViva()) throw new Bad("Tienes una mesa abierta. Ciérrala antes de cambiar tu enlace."); amigos.cambia(); return json(status());
            case "POST cerrarmesa": puente.cierra(); forge.cerrarMesa(); return json(status());
            case "GET net": return json(net());
            case "GET publicip": return json(Map.of("ip", publicIp()));
            case "POST ping": return json(ping(Json.str(b.get("address"))));
            case "POST rules": return json(updateRules());
            case "POST actualiza": actualiza.busca(); return json(status());
            case "POST reinicia": {
                if (forge.mesaViva()) throw new Bad("Tienes una mesa abierta. Ciérrala antes de actualizar."); if (actualiza.lista.isEmpty()) throw new Bad("No hay ninguna versión nueva lista.");
                new Thread(() -> { try { Thread.sleep(400); servidor.stop(0); if (Boolean.getBoolean("cuartasilla.relevo")) System.exit(Actualiza.REINICIA); System.setProperty("cuartasilla.noopen", "true"); if (Actualiza.releva(home)) System.exit(0); start(port); } catch (Exception e) { e.printStackTrace(); System.exit(1); } }, "relevo").start(); return json(Map.of("ok", true));
            }
            case "POST quit": new Thread(() -> { try { Thread.sleep(300); } catch (InterruptedException ignored) { } System.exit(0); }).start(); return json(Map.of("ok", true));
            default: return new Reply(404, "application/json", "{\"error\":\"No existe\"}".getBytes());
        }
    }

    /** Mis mazos listos para jugar, para cambiar de uno a otro sin salir de la mesa. */
    private List<Object> mios() throws IOException {
        List<Object> l = new ArrayList<>(); for (Object o : (Iterable<?>) decks()) { Map<String, Object> m = Json.obj(o); if (!Boolean.TRUE.equals(m.get("legal")) || l.size() >= 60) continue; Path p = deckFile(Json.str(m.get("file"))); l.add(Deck.fromForge(Files.readString(p), Comun.stem(p), cards()).json()); } return l;
    }
    private Deck elegido(Map<String, Object> b) throws IOException {
        Path p = deckFile(Json.str(b.get("file"))); Deck d = Deck.fromForge(Files.readString(p), Comun.stem(p), cards());
        if (!Boolean.TRUE.equals(rules.analyze(d, db).get("legal"))) throw new Bad("El mazo «" + d.name + "» todavía no es legal. Ábrelo en Mazos para ver qué falta."); return d;
    }
    private String nombre() { String n = Json.str(cfg.get("player")); if (n.isBlank()) throw new Bad("Escribe tu nombre: sirve para recuperar tu sitio si te desconectas."); return n; }

    Map<String, Object> status() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", VERSION); m.put("installed", Forge.valid(forge.dir)); m.put("forgeVersion", forge.version()); m.put("forgeDir", forge.dir == null ? "" : forge.dir.toString());
        m.put("phase", forge.phase); m.put("percent", forge.percent); m.put("error", forge.error.isEmpty() ? loadError : forge.error); m.put("loading", loading);
        m.put("cards", db == null ? 0 : db.cards.stream().filter(c -> c.paper).count()); m.put("running", forge.running()); m.put("probada", Forge.PROBADA); m.put("mesa", forge.mesaViva()); m.put("codigo", forge.mesaViva() ? forge.codigo : ""); m.put("miCodigo", amigos.mio()); m.put("puente", Map.of("url", puente.url(), "enlace", puente.mesa(amigos.mio()).isEmpty() ? "" : puente.mesa(amigos.mio()) + "/", "conectado", puente.conectado, "error", forge.mesaViva() ? puente.error : "", "clave", !puente.clave().isEmpty(), "apagado", puente.apagado())); m.put("nube", Puente.NUBE); m.put("practicaMovil", forge.mesaViva() && forge.practica < 0);
        m.put("actualiza", actualiza.json(auto())); m.put("player", Json.str(cfg.get("player"))); m.put("lastHost", Json.str(cfg.get("lastHost"))); m.put("java", System.getProperty("java.version")); m.put("home", home.toString());
        if (rules != null) { m.put("rulesDate", rules.date); m.put("rulesOrigin", rules.origin); }
        return m;
    }

    Path deckFile(String n) {
        if (n == null || n.isBlank() || n.contains("/") || n.contains("\\") || n.contains("..") && !n.endsWith(".dck") || !n.endsWith(".dck")) throw new Bad("Mazo no válido.");
        Path p = forge.decks().resolve(n).normalize(); if (!p.getParent().equals(forge.decks().normalize()) || !Files.isRegularFile(p)) throw new Bad("No encuentro ese mazo."); return p;
    }
    List<Map<String, Object>> decks() throws IOException {
        List<Map<String, Object>> l = new ArrayList<>(); Path d = forge.decks(); if (!Files.isDirectory(d) || db == null) return l;
        List<Path> fs; try (Stream<Path> s = Files.list(d)) { fs = s.filter(p -> p.toString().endsWith(".dck")).sorted().toList(); }
        for (Path p : fs) try {
            Deck k = Deck.fromForge(Files.readString(p), Comun.stem(p), db); Map<String, Object> a = rules.analyze(k, db);
            Card c = k.commander.isEmpty() ? null : db.find(k.commander.keySet().iterator().next());
            Map<String, Object> m = new LinkedHashMap<>(); m.put("file", p.getFileName().toString()); m.put("name", k.name); m.put("commander", new ArrayList<>(k.commander.keySet()));
            m.put("ci", a.get("ci")); m.put("total", a.get("total")); m.put("legal", a.get("legal")); m.put("bracket", a.get("bracket")); m.put("set", c == null ? "" : c.set); m.put("num", c == null ? "" : c.num); l.add(m);
        } catch (IOException e) { System.err.println("No pude leer " + p + ": " + e.getMessage()); }
        return l;
    }
    Map<String, Object> save(Map<String, Object> b) throws IOException {
        Deck d = Deck.of(b); Path dir = forge.decks(); Files.createDirectories(dir);
        String old = Json.str(b.get("file")); Path to = dir.resolve(d.name + ".dck");
        if (!old.equals(to.getFileName().toString()) && Files.exists(to) && !(!old.isEmpty() && Files.isSameFile(deckFile(old), to))) {
            if (!old.isEmpty()) throw new Bad("Ya tienes otro mazo llamado «" + d.name + "».");
            int i = 2; String base = d.name; while (Files.exists(dir.resolve(base + " " + i + ".dck"))) i++; d.name = base + " " + i; to = dir.resolve(d.name + ".dck");
        }
        Path prev = old.isEmpty() ? null : deckFile(old);
        atomic(to, d.toForge());
        if (prev != null && !prev.getFileName().equals(to.getFileName()) && Files.exists(prev) && !Files.isSameFile(prev, to)) Files.delete(prev);
        Map<String, Object> m = d.json(); m.put("file", to.getFileName().toString()); return m;
    }

    Map<String, Object> importDeck(String t, String name) throws Exception {
        if (t.isEmpty()) throw new Bad("Pega una lista o un enlace.");
        Matcher a = Pattern.compile("^(?:https?://)?(?:www\\.)?archidekt\\.com/(?:api/)?decks/(\\d+)\\S*$").matcher(t); Deck d;
        if (a.matches()) {
            HttpResponse<String> r = Forge.HTTP.send(HttpRequest.newBuilder(URI.create("https://archidekt.com/api/decks/" + a.group(1) + "/")).timeout(java.time.Duration.ofSeconds(20)).header("User-Agent", Forge.UA).header("Accept", "application/json").build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) throw new Bad("Archidekt no ha devuelto el mazo (" + r.statusCode() + "). Comprueba que sea público o usa Export y pega el texto.");
            try { d = archidekt(Json.obj(Json.parse(r.body())), cards()); } catch (IllegalArgumentException e) { throw new Bad("Archidekt ha cambiado su formato. Usa Export en su web y pega aquí el texto."); }
            d.source = "https://archidekt.com/decks/" + a.group(1);
        } else if (t.matches("(?i)^(https?://)?\\S*moxfield\\.com/\\S+$")) throw new Bad("Moxfield no permite importar por enlace. En su web, abre el mazo, entra en More → Export, copia la lista y pégala aquí.");
        else if (t.matches("(?i)^https?://\\S+$")) throw new Bad("De esa web no sé leer enlaces. Exporta el mazo como texto (o MTGO) y pégalo aquí.");
        else d = Deck.parse(t, cards());
        if (!name.isBlank()) d.name = Deck.cleanName(name); else if (d.name.equals("Mazo sin nombre") && !d.commander.isEmpty()) d.name = Deck.cleanName(d.commander.keySet().iterator().next());
        if (d.main.isEmpty() && d.commander.isEmpty()) throw new Bad("No he reconocido ninguna carta en ese texto.");
        return d.json();
    }
    static Deck archidekt(Map<String, Object> j, CardDb db) {
        if (!j.containsKey("cards")) throw new IllegalArgumentException("sin cartas");
        Set<String> out = new HashSet<>(Set.of("Maybeboard"));
        for (Object o : Json.arr(j.get("categories"))) { Map<String, Object> c = Json.obj(o); if (Boolean.FALSE.equals(c.get("includedInDeck"))) out.add(Json.str(c.get("name"))); }
        StringBuilder cmd = new StringBuilder("Commander\n"), main = new StringBuilder("Deck\n"), side = new StringBuilder("Sideboard\n");
        for (Object o : Json.arr(j.get("cards"))) {
            Map<String, Object> c = Json.obj(o); List<String> cats = Json.strings(c.get("categories")); String cat = cats.isEmpty() ? "" : cats.get(0);
            String line = Json.num(c.get("quantity"), 1) + " " + Json.str(Json.obj(Json.obj(c.get("card")).get("oracleCard")).get("name")) + "\n";
            if (cats.contains("Commander")) cmd.append(line); else if (cat.equals("Sideboard")) side.append(line); else if (!out.contains(cat)) main.append(line);
        }
        Deck d = Deck.parse((cmd.length() > 10 ? cmd : "") + "" + main + side, db); d.name = Deck.cleanName(Json.str(j.get("name"))); return d;
    }

    // ---- Red ----
    Map<String, Object> net() throws SocketException {
        return Map.of("port", FORGE_PORT, "addresses", Comun.direcciones());
    }
    String publicIp() throws Exception {
        HttpResponse<String> r = Forge.HTTP.send(HttpRequest.newBuilder(URI.create("https://checkip.amazonaws.com")).timeout(java.time.Duration.ofSeconds(8)).build(), HttpResponse.BodyHandlers.ofString());
        String s = r.body().trim(); if (!s.matches("[0-9.]{7,15}")) throw new Bad("No pude averiguar tu IP pública."); return s;
    }
    Map<String, Object> ping(String a) {
        Matcher m = Pattern.compile("^([A-Za-z0-9.-]+)(?::(\\d{1,5}))?$").matcher(a.trim()); if (!m.matches()) throw new Bad("Dirección no válida. Debe ser como 100.80.12.3:36743.");
        int p = m.group(2) == null ? FORGE_PORT : Integer.parseInt(m.group(2)); if (p < 1 || p > 65535) throw new Bad("Puerto no válido.");
        long t = System.nanoTime();
        try (Socket s = new Socket()) { s.connect(new InetSocketAddress(m.group(1), p), 4000); return Map.of("ok", true, "ms", (System.nanoTime() - t) / 1_000_000, "address", m.group(1) + ":" + p); }
        catch (IOException e) { return Map.of("ok", false, "address", m.group(1) + ":" + p); }
    }

    // ---- Scryfall: imágenes y listas ----
    Reply image(Map<String, String> q) { byte[] b; try { b = imagenes.card(q); } catch (Imagenes.Luego e) { return new Reply(503, "text/plain", new byte[0]); } return b == null ? new Reply(404, "text/plain", new byte[0]) : new Reply(200, "image/jpeg", b); }
    private List<String> scryNames(String query) throws Exception {
        List<String> l = new ArrayList<>(); String u = Imagenes.API + "/cards/search?unique=cards&q=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
        for (int i = 0; i < 10 && u != null; i++) {
            if (!u.startsWith(Imagenes.API + "/")) break;
            HttpResponse<byte[]> r = imagenes.get(URI.create(u), 600); if (r.statusCode() != 200) throw new Bad("Scryfall respondió " + r.statusCode() + ". No he cambiado nada.");
            Map<String, Object> j = Json.obj(Json.parse(new String(r.body(), StandardCharsets.UTF_8)));
            for (Object o : Json.arr(j.get("data"))) l.add(Json.str(Json.obj(o).get("name")));
            u = Boolean.TRUE.equals(j.get("has_more")) ? Json.str(j.get("next_page")) : null;
        }
        return l;
    }
    Map<String, Object> updateRules() throws Exception {
        List<String> ban = scryNames("banned:commander"), gc = scryNames("is:gamechanger");
        applyRules(ban, gc, java.time.LocalDate.now().toString()); return status();
    }
    void applyRules(List<String> ban, List<String> gc, String date) throws IOException {
        if (ban.size() < 30 || gc.size() < 10) throw new Bad("La respuesta de Scryfall parece incompleta. No he cambiado nada.");
        // Se conservan los nombres tal como los escribe Forge
        List<String> names = ban.stream().map(n -> { Card c = db == null ? null : db.find(n); return c == null ? n : c.name; }).distinct().sorted().toList();
        Map<String, Object> m = new LinkedHashMap<>(rulesJson()); m.remove("desbaneadas"); m.put("fecha", date); m.put("origen", "Scryfall"); m.put("baneadas", names); m.put("gameChangers", gc);
        atomic(home.resolve("reglas.json"), Json.write(m)); if (db != null) rules = Rules.load(m, db.forgeBanned);
    }

    static String quien(Path home) { return "CuartaSilla " + VERSION + " " + Integer.toHexString(home.toAbsolutePath().toString().hashCode()); }
    /** Si ya hay un launcher igual en marcha, se vuelve a él en vez de abrir un segundo. */
    static String yaAbierto(Path home) {
        try {
            String u = "http://127.0.0.1:" + Integer.parseInt(Files.readString(home.resolve("launcher.puerto")).trim()) + "/";
            HttpResponse<String> r = Forge.HTTP.send(HttpRequest.newBuilder(URI.create(u + "hola")).timeout(java.time.Duration.ofSeconds(2)).build(), HttpResponse.BodyHandlers.ofString());
            return r.body().equals(quien(home)) ? u : null;
        } catch (Exception e) { return null; }
    }
    static void open(String url) {
        String os = System.getProperty("os.name").toLowerCase();
        String[] c = os.contains("windows") ? new String[]{"rundll32", "url.dll,FileProtocolHandler", url} : os.contains("mac") ? new String[]{"open", url} : new String[]{"xdg-open", url};
        try { new ProcessBuilder(c).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start(); } catch (IOException e) { System.out.println("Abre tú la dirección en el navegador."); }
    }
    public static void main(String[] a) throws Exception {
        if (!Boolean.getBoolean("cuartasilla.relevo")) { if (Actualiza.releva(defaultHome())) return; } else Actualiza.limpia(defaultHome());
        String ya = yaAbierto(defaultHome());
        if (ya != null) { System.out.println("Cuarta Silla ya estaba abierta en " + ya + "\nTe llevo allí. Para cerrarla del todo: Ajustes, Cerrar Cuarta Silla."); if (!Boolean.getBoolean("cuartasilla.noopen")) open(ya); return; }
        App app = new App(defaultHome()); Runtime.getRuntime().addShutdownHook(new Thread(() -> { app.puente.cierra(); app.forge.cerrarMesa(); })); app.start(Integer.getInteger("cuartasilla.port", 36800));
        String url = "http://127.0.0.1:" + app.port + "/"; atomic(app.home.resolve("launcher.puerto"), String.valueOf(app.port));
        System.out.println("Cuarta Silla " + VERSION + " en " + url + "\nDeja esta ventana abierta mientras la uses. Ctrl+C para cerrar.");
        if (!Boolean.getBoolean("cuartasilla.noopen")) open(url);
    }
}
