package cuartasilla;

import com.sun.net.httpserver.*;
import forge.deck.io.DeckSerializer;
import forge.game.*;
import forge.game.card.CardView;
import forge.game.phase.PhaseType;
import forge.game.player.*;
import forge.game.spellability.StackItemView;
import forge.gamemodes.match.*;
import forge.gui.GuiBase;
import forge.interfaces.IGameController;
import forge.localinstance.properties.ForgeConstants;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.player.*;
import forge.util.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.*;
import java.util.zip.GZIPOutputStream;

/** La mesa: un proceso en el ordenador de quien la crea, con el motor de Forge dentro. Los demás entran con el navegador. */
public final class Mesa {
    static final int PLAZAS = 6; static final boolean LIGERA = Boolean.getBoolean("mesa.ligera");
    static volatile CardDb db; static volatile Rules reglas; static volatile String fase = "Preparando el motor de reglas", averia = "";
    static final List<Asiento> sillas = new CopyOnWriteArrayList<>(); static final AtomicLong version = new AtomicLong(1); static final Object campana = new Object();
    static volatile HostedMatch partida; static volatile boolean terminada; static final Deque<Map<String, Object>> charla = new ConcurrentLinkedDeque<>();
    static String codigo, claveAnfitrion; static Imagenes imagenes; static Path casa; static int serie;
    private static final Map<String, long[]> fallos = new ConcurrentHashMap<>();

    static void cambio() { version.incrementAndGet(); synchronized (campana) { campana.notifyAll(); } }
    static void averia(String x) { averia = String.join(" ", Arrays.asList(x.split("\\R")).subList(0, Math.min(3, x.split("\\R").length))); cambio(); }
    static void fin() { terminada = true; cambio(); }
    static Asiento deJugador(PlayerView p) { for (Asiento a : sillas) if (p.equals(a.yo)) return a; return null; }

    // ---------- arranque ----------
    public static void main(String[] args) throws Exception {
        Path forge = Paths.get(args[0]); casa = Paths.get(args[1]); int puerto = Integer.parseInt(args[2]); codigo = Comun.ajuste("MESA_CODIGO"); claveAnfitrion = Comun.ajuste("MESA_CLAVE");
        if (codigo == null || claveAnfitrion == null) throw new IllegalStateException("Falta el código de la mesa");
        Files.createDirectories(casa.resolve("imagenes")); imagenes = new Imagenes(casa.resolve("imagenes"));
        // El idioma, antes que nada: varias clases del motor lo piden al cargarse
        GuiBase.setInterface(new BaseForge(forge.toString() + File.separator, System.getProperty("mesa.version", "")));
        Localizer.getInstance().initialize("es-ES", forge.resolve("res/languages").toString() + File.separator);
        HttpServer s = HttpServer.create(Boolean.getBoolean("mesa.local") ? new InetSocketAddress(InetAddress.getByName("127.0.0.1"), puerto) : new InetSocketAddress(puerto), 0);
        s.setExecutor(Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "http"); t.setDaemon(true); return t; })); s.createContext("/", Mesa::atiende); s.start();
        System.out.println("MESA LISTA " + puerto);
        // Si el launcher se cierra de golpe, la mesa se cierra también
        Thread v = new Thread(() -> { try { while (System.in.read() >= 0) { } } catch (IOException ignored) { } System.exit(0); }, "vigia"); v.setDaemon(true); if (!Boolean.getBoolean("mesa.suelta")) v.start();
        try {
            CardDb c = CardDb.load(forge.resolve("res")); imagenes.nombres = c.porEdicion(); Path r = casa.resolve("reglas.json");
            Map<String, Object> base = Json.obj(Json.parse(new String(res("reglas.json"), StandardCharsets.UTF_8))), prop = Files.exists(r) ? Json.obj(Json.parse(Comun.texto(r))) : Map.of();
            reglas = Rules.load(Json.str(prop.get("fecha")).compareTo(Json.str(base.get("fecha"))) >= 0 ? prop : base, c.forgeBanned); db = c; cambio(); // «db» al final: es lo que miran los demás para saber que ya se puede
            FModel.initialize(null, p -> {
                for (FPref f : new FPref[]{FPref.UI_ENABLE_SOUNDS, FPref.UI_ENABLE_MUSIC, FPref.UI_RECORD_REPLAYS, FPref.UI_COIN_DICE_ANIMATION, FPref.UI_ENABLE_ONLINE_IMAGE_FETCHER, FPref.MATCH_AI_FLAT_MONTE_CARLO, FPref.UI_MANA_LOST_PROMPT, FPref.UI_SELECT_FROM_CARD_DISPLAYS}) p.setPref(f, false);
                p.setPref(FPref.UI_SHOW_ACTIONABLE_HIGHLIGHTS, true); p.setPref(FPref.UI_LANGUAGE, "es-ES"); p.setPref(FPref.UI_MATCHES_PER_GAME, "1"); p.setPref(FPref.UI_ALLOW_ORDER_GRAVEYARD_WHEN_NEEDED, ForgeConstants.GRAVEYARD_ORDERING_OWN_CARDS); p.setPref(FPref.PLAYER_NAME, "Mesa");
                // En el móvil: sin datos para inventar mazos, sin historial para deshacer y con las cartas leídas solo cuando se usan
                if (LIGERA) { p.setPref(FPref.DECKGEN_CARDBASED, false); p.setPref(FPref.LOAD_CARD_SCRIPTS_LAZILY, true); p.setPref(FPref.UI_UNDO_MODE, ForgeConstants.UNDO_MODE_OFF); } return null; });
            fase = ""; System.out.println("MOTOR LISTO");
        } catch (Throwable t) { t.printStackTrace(); fase = ""; averia("El motor no ha arrancado: " + t); }
        cambio();
    }

    // ---------- HTTP ----------
    static byte[] res(String n) throws IOException { try (InputStream in = Mesa.class.getResourceAsStream("/web/" + n)) { if (in == null) throw new FileNotFoundException(n); return Comun.todo(in); } }
    static final class No extends RuntimeException { final int c; No(int c, String m) { super(m); this.c = c; } }

    static void atiende(HttpExchange x) throws IOException {
        int code = 200; String tipo = "application/json; charset=utf-8"; byte[] out;
        try {
            // Lo que llega por el puente lo repite el launcher desde este mismo ordenador, con la dirección de quien lo pide
            String puente = x.getRemoteAddress().getAddress().isLoopbackAddress() ? x.getRequestHeaders().getFirst("X-Puente") : null;
            String p = x.getRequestURI().getPath(); boolean post = x.getRequestMethod().equals("POST"); Map<String, String> q = Comun.query(x.getRequestURI().getRawQuery());
            if (p.startsWith("/api/")) {
                Map<String, Object> b = post ? Json.obj(Json.parse(new String(Comun.hasta(x.getRequestBody(), 1_000_000), StandardCharsets.UTF_8))) : Map.of();
                String quien = puente == null ? x.getRemoteAddress().getAddress().getHostAddress() : "p " + puente; Object r;
                if (p.equals("/api/entrar") && post) r = entrar(b, quien);
                else if (p.equals("/api/hola") && post) r = hola(b, quien);
                else {
                    Asiento a = silla(x.getRequestHeaders().getFirst("X-Ficha")); a.visto = System.currentTimeMillis();
                    r = switch (p) { case "/api/estado" -> espera(a, Long.parseLong(q.getOrDefault("v", "0"))); case "/api/carta" -> detalle(a, q); case "/api/resumen" -> Vista.resumen(a); case "/api/accion" -> { if (!post) throw new No(405, "Solo POST"); yield accion(a, b); } default -> throw new No(404, "No existe"); };
                }
                out = Json.write(r).getBytes(StandardCharsets.UTF_8);
            } else if (p.equals("/img")) {
                silla(q.get("f")); if (puente != null) { String u; try { u = imagenes.enlace(q); } catch (Imagenes.Luego e) { throw new No(503, e.getMessage()); } if (u == null) throw new No(404, "No hay"); x.getResponseHeaders().set("Location", u); x.sendResponseHeaders(302, -1); x.close(); return; }
                try { out = imagenes.card(q); } catch (Imagenes.Luego e) { throw new No(503, e.getMessage()); } tipo = "image/jpeg"; if (out == null) { code = 404; out = new byte[0]; } else x.getResponseHeaders().set("Cache-Control", "private, max-age=604800");
            } else {
                String n = p.equals("/") ? "mesa.html" : p.substring(1); if (!n.matches("[A-Za-z0-9-]+\\.(html|css|js|woff2|svg)") || n.equals("index.html")) throw new No(404, "No existe");
                out = res(n); tipo = n.endsWith("html") ? "text/html; charset=utf-8" : n.endsWith("css") ? "text/css; charset=utf-8" : n.endsWith("js") ? "text/javascript; charset=utf-8" : n.endsWith("svg") ? "image/svg+xml" : "font/woff2";
            }
        } catch (Cambio e) { code = 403; tipo = "application/json; charset=utf-8"; out = "{\"error\":\"Ese código ya no vale.\",\"cambio\":true}".getBytes(StandardCharsets.UTF_8); }
        catch (No e) { code = e.c; tipo = "application/json; charset=utf-8"; out = Json.write(Map.of("error", e.getMessage())).getBytes(StandardCharsets.UTF_8); }
        catch (FileNotFoundException e) { code = 404; out = new byte[0]; }
        catch (IllegalArgumentException e) { code = 400; tipo = "application/json; charset=utf-8"; out = Json.write(Map.of("error", String.valueOf(e.getMessage()))).getBytes(StandardCharsets.UTF_8); }
        catch (Exception | LinkageError e) { e.printStackTrace(); code = 500; tipo = "application/json; charset=utf-8"; out = Json.write(Map.of("error", String.valueOf(e.getMessage()))).getBytes(StandardCharsets.UTF_8); }
        Headers h = x.getResponseHeaders(); h.set("Content-Type", tipo); h.set("X-Content-Type-Options", "nosniff"); h.set("Referrer-Policy", "no-referrer"); if (!h.containsKey("Cache-Control")) h.set("Cache-Control", "no-store");
        h.set("Content-Security-Policy", "default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; frame-ancestors 'none'");
        if (out.length > 1400 && !tipo.startsWith("image/j") && !tipo.startsWith("font") && String.valueOf(x.getRequestHeaders().getFirst("Accept-Encoding")).contains("gzip")) { ByteArrayOutputStream o = new ByteArrayOutputStream(); try (GZIPOutputStream z = new GZIPOutputStream(o)) { z.write(out); } out = o.toByteArray(); h.set("Content-Encoding", "gzip"); }
        try { x.sendResponseHeaders(code, out.length == 0 ? -1 : out.length); if (out.length > 0) x.getResponseBody().write(out); } catch (IOException ignored) { } finally { x.close(); }
    }
    static Asiento silla(String f) { if (f != null) for (Asiento a : sillas) if (!a.ia && a.ficha.equals(f)) return a; throw new No(401, "Vuelve a entrar en la mesa."); }
    static String nuevaFicha() { byte[] b = new byte[18]; new java.security.SecureRandom().nextBytes(b); return Comun.hex(b); }

    static final class Cambio extends RuntimeException { }
    /** Para que los amigos vean si la mesa está abierta sin sentarse. Tiene su propio límite de intentos, para no gastar los de entrar. */
    static Object hola(Map<String, Object> b, String quien) {
        if (practica > 0) return Map.of(); long[] f = fallos.computeIfAbsent("hola " + quien, k -> new long[2]); long t = System.currentTimeMillis();
        synchronized (f) { if (t - f[1] > 60_000) { f[0] = 0; f[1] = t; } if (f[0] >= 20) throw new No(429, "Demasiados intentos. Espera un minuto."); if (!codigo.equalsIgnoreCase(Json.str(b.get("codigo")).trim())) { f[0]++; throw new Cambio(); } }
        Map<String, Object> m = new LinkedHashMap<>(); m.put("mesa", true); m.put("jugando", partida != null); m.put("plazas", PLAZAS); String jefe = ""; List<Object> l = new ArrayList<>(), ips = new ArrayList<>(); for (Asiento a : sillas) { l.add(a.nombre); if (a.anfitrion) jefe = a.nombre; }
        try { if (!LIGERA) for (Map<String, Object> d : Comun.direcciones()) ips.add(d.get("ip")); } catch (SocketException ignored) { } m.put("anfitrion", jefe); m.put("sillas", l); m.put("ips", ips); String pu = Comun.ajuste("MESA_PUENTE"); if (pu != null && !pu.isEmpty()) m.put("puente", pu); return m;
    }
    static synchronized Object entrar(Map<String, Object> b, String quien) {
        long[] f = fallos.computeIfAbsent(quien, k -> new long[2]); if (f[0] >= 12 && System.currentTimeMillis() - f[1] < 60_000) throw new No(429, "Demasiados intentos. Espera un minuto.");
        boolean host = claveAnfitrion.equals(Json.str(b.get("clave")));
        if (!host && !codigo.equalsIgnoreCase(Json.str(b.get("codigo")).trim())) { if (System.currentTimeMillis() - f[1] > 60_000) f[0] = 0; f[0]++; f[1] = System.currentTimeMillis(); throw new No(403, "El código de la mesa no es correcto."); }
        String n = Deck.cleanName(Json.str(b.get("nombre"))); if (Json.str(b.get("nombre")).isBlank()) throw new No(400, "Escribe tu nombre."); if (n.length() > 24) n = n.substring(0, 24);
        // Quien creó la mesa siempre recupera su sitio, aunque haya cambiado de nombre
        if (host) for (Asiento a : sillas) if (a.anfitrion) { a.visto = System.currentTimeMillis(); cambio(); return Map.of("ficha", a.ficha); }
        for (Asiento a : sillas) if (!a.ia && a.nombre.equalsIgnoreCase(n)) { if (System.currentTimeMillis() - a.visto < 45_000 && !(host && a.anfitrion)) throw new No(409, "Ya hay alguien con ese nombre. Si eres tú, espera unos segundos y vuelve a entrar."); a.visto = System.currentTimeMillis(); if (host) a.anfitrion = true; cambio(); return Map.of("ficha", a.ficha); }
        if (partida != null) throw new No(409, "La partida ya ha empezado. Si estabas jugando, entra con el mismo nombre."); if (sillas.size() >= PLAZAS) throw new No(409, "La mesa está llena.");
        Asiento a = new Asiento(++serie, nuevaFicha(), n); a.anfitrion = host; sillas.add(a); cambio(); return Map.of("ficha", a.ficha);
    }

    static Object espera(Asiento a, long v) throws InterruptedException {
        long limite = System.currentTimeMillis() + 20_000;
        synchronized (campana) { while (version.get() <= v && System.currentTimeMillis() < limite) campana.wait(Math.max(1, limite - System.currentTimeMillis())); }
        a.visto = System.currentTimeMillis(); if (version.get() <= v) return Map.of("v", v, "igual", true);
        Thread.sleep(40); // agrupa cambios seguidos del motor
        for (int i = 0; ; i++) {
            long n = version.get();
            try { Map<String, Object> m = sala(a); if (partida != null && a.gui != null) m.put("partida", Vista.estado(a)); m.put("v", n); return m; }
            catch (ConcurrentModificationException | NullPointerException | IndexOutOfBoundsException e) { if (i >= 12) { e.printStackTrace(); throw new No(503, "El motor está ocupado."); } Thread.sleep(15 + i * 10L); }
        }
    }
    static Map<String, Object> sala(Asiento yo) {
        Map<String, Object> m = new LinkedHashMap<>(); m.put("motor", fase); m.put("averia", averia); m.put("enPartida", partida != null); m.put("terminada", terminada); m.put("yo", yo.id); m.put("anfitrion", yo.anfitrion); m.put("codigo", codigo); if (yo.anfitrion && practica == 0 && Comun.ajuste("MESA_PUENTE") != null) m.put("enlace", Comun.ajuste("MESA_PUENTE"));
        List<Object> l = new ArrayList<>(); for (Asiento a : sillas) { Map<String, Object> s = new LinkedHashMap<>(); s.put("id", a.id); s.put("n", a.nombre); s.put("ia", a.ia); s.put("listo", a.listo); s.put("aqui", a.conectado()); s.put("anfitrion", a.anfitrion);
            if (a.mazo != null) { s.put("cmd", new ArrayList<>(a.mazo.commander.keySet())); s.put("ci", a.analisis.get("ci")); s.put("legal", a.analisis.get("legal")); s.put("bracket", a.analisis.get("bracket")); Card c = a.mazo.commander.isEmpty() ? null : db.find(a.mazo.commander.keySet().iterator().next()); if (c != null) { s.put("set", c.set); s.put("num", c.num); } if (a == yo) { s.put("mazo", a.mazo.name); s.put("pegas", a.analisis.get("issues")); s.put("sin", a.mazo.unknown); } }
            l.add(s); }
        if (partida == null && !yo.mios.isEmpty()) { List<Object> t = new ArrayList<>(); for (Deck d : yo.mios) t.add(Map.of("n", d.name, "cmd", new ArrayList<>(d.commander.keySet()))); m.put("mios", t); }
        m.put("sillas", l); m.put("charla", new ArrayList<>(charla)); return m;
    }

    // ---------- acciones ----------
    static Object accion(Asiento a, Map<String, Object> b) throws Exception {
        String t = Json.str(b.get("tipo"));
        switch (t) {
            case "mazo" -> { if (db == null) throw new No(409, "Aún estoy leyendo las cartas. Prueba en unos segundos."); if (partida != null) throw new No(409, "La partida ya ha empezado."); int i = Json.num(b.get("mio"), -1); List<Deck> l = a.mios; if (b.containsKey("mio") && (i < 0 || i >= l.size())) throw new No(400, "Ese mazo ya no está en la lista.");
                poner(a, b.containsKey("mio") ? Deck.of(l.get(i).json()) : b.containsKey("mazo") ? Deck.of(Json.obj(b.get("mazo"))) : Deck.parse(Json.str(b.get("lista")), db)); practicar(a); cambio(); return Map.of("ok", true, "cmd", new ArrayList<>(a.mazo.commander.keySet()), "ci", a.analisis.get("ci")); }
            case "mazos" -> { List<Deck> l = new ArrayList<>(); for (Object o : Json.arr(b.get("l"))) if (l.size() < 60) l.add(Deck.of(Json.obj(o))); a.mios = List.copyOf(l); }
            case "comandante" -> { if (partida != null || a.mazo == null) throw new No(409, "Ahora no se puede."); Deck d = a.mazo; String n = Json.str(b.get("n")); if (!d.main.containsKey(n) || !db.find(n).canCommand) throw new No(400, "Esa carta no puede ser comandante."); d.main.computeIfPresent(n, (k, v) -> v > 1 ? v - 1 : null); d.commander.put(n, 1); poner(a, d); }
            case "listo" -> { if (a.mazo == null) throw new No(409, "Elige antes un mazo."); if (!Boolean.TRUE.equals(a.analisis.get("legal"))) throw new No(409, "Tu mazo todavía no es legal."); a.listo = Boolean.TRUE.equals(b.get("on")); }
            case "ia" -> { manda(a); if (partida != null) throw new No(409, "La partida ya ha empezado."); if (sillas.size() >= PLAZAS) throw new No(409, "La mesa está llena."); if (db == null || !fase.isEmpty()) throw new No(409, "El motor aún se está preparando."); robot(); }
            case "echar" -> { manda(a); int id = Json.num(b.get("id"), -1); for (Asiento s : sillas) if (s.id == id && s != a) { if (partida == null) sillas.remove(s); else if (s.gui != null) rendirse(s); } }
            case "empezar" -> { manda(a); empezar(); }
            case "otra" -> { manda(a); otra(); }
            case "charla" -> { String x = Json.str(b.get("t")).trim(); if (!x.isEmpty()) { charla.add(Map.of("n", a.nombre, "t", x.length() > 300 ? x.substring(0, 300) : x, "k", ++serie)); while (charla.size() > 60) charla.poll(); } }
            default -> juego(a, t, b);
        }
        cambio(); return Map.of("ok", true);
    }
    static void manda(Asiento a) { if (!a.anfitrion) throw new No(403, "Eso solo puede hacerlo quien ha creado la mesa."); }
    static void poner(Asiento a, Deck d) { if (d.main.isEmpty() && d.commander.isEmpty()) throw new No(400, "No he reconocido ninguna carta en ese texto."); a.analisis = reglas.analyze(d, db); a.mazo = d; a.listo = false; adelanta(d); }
    static void adelanta(Deck d) { List<Card> l = new ArrayList<>(); for (String n : d.commander.keySet()) l.add(db.find(n)); for (String n : d.main.keySet()) l.add(db.find(n)); imagenes.adelanta(l); }

    private static List<Path> precons;
    static void robot() throws IOException {
        if (precons == null) try (Stream<Path> w = Files.walk(Paths.get(GuiBase.getInterface().getAssetsDir(), "res", "quest", "commanderprecons"))) { precons = w.filter(p -> p.toString().endsWith(".dck")).collect(Collectors.toList()); }
        List<Path> l = new ArrayList<>(precons); Collections.shuffle(l); List<String> nombres = new ArrayList<>(List.of("Bot Bruma", "Bot Cobre", "Bot Ámbar", "Bot Sauce", "Bot Ónice")); for (Asiento s : sillas) nombres.remove(s.nombre);
        for (Path p : l) { Deck d = Deck.fromForge(Comun.texto(p), Comun.stem(p), db); Map<String, Object> an = reglas.analyze(d, db); if (!Boolean.TRUE.equals(an.get("legal"))) continue; Asiento a = new Asiento(++serie, "", nombres.get(0)); a.ia = true; a.mazo = d; a.analisis = an; a.listo = true; sillas.add(a); adelanta(d); return; }
        throw new No(500, "No encuentro mazos para la máquina.");
    }

    /** En Commander nada entra desde fuera de la partida (deseos, lecciones). Del banquillo solo pasa un compañero que cumpla identidad y no esté prohibido. */
    static String paraMotor(Deck d) {
        int ci = 0; for (String n : d.commander.keySet()) { Card c = db.find(n); if (c != null) ci |= c.ci; } Deck x = Deck.of(Json.obj(Json.parse(Json.write(d.json())))); x.side.clear();
        for (String n : d.side.keySet()) { Card c = db.find(n); if (c != null && c.text.contains("Companion \u2014") && (c.ci & ~ci) == 0 && !reglas.banned.contains(c.nameKey) && !c.name.startsWith("Lutri")) x.side.put(n, 1); }
        return x.toForge();
    }
    /** Mesa de práctica: el primero que llega con un mazo legal manda en ella, y la partida empieza sola contra los rivales automáticos. */
    static final int practica = Math.max(0, Math.min(5, Comun.entero(Comun.ajuste("MESA_PRACTICA")))); private static boolean practicando;
    static synchronized void practicar(Asiento a) {
        if (practica == 0 || practicando || partida != null || a.analisis == null || !Boolean.TRUE.equals(a.analisis.get("legal"))) return; practicando = true; a.anfitrion = true; a.listo = true;
        Thread t = new Thread(() -> {
            try {
                for (int i = 0; i < 600 && (db == null || !fase.isEmpty()); i++) Thread.sleep(300);
                synchronized (Mesa.class) { if (partida != null || !sillas.contains(a)) return; while (sillas.stream().filter(s -> s.ia).count() < practica && sillas.size() < PLAZAS) robot(); if (sillas.stream().allMatch(s -> s.ia || s.listo)) empezar(); } cambio();
            } catch (Exception e) { e.printStackTrace(); }
        }, "practica"); t.setDaemon(true); t.start();
    }
    static synchronized void empezar() {
        if (partida != null) throw new No(409, "La partida ya ha empezado."); if (!fase.isEmpty()) throw new No(409, "El motor aún se está preparando."); if (sillas.size() < 2) throw new No(409, "Hacen falta al menos dos jugadores.");
        for (Asiento a : sillas) if (!a.listo) throw new No(409, a.nombre + " no está listo.");
        List<RegisteredPlayer> js = new ArrayList<>(); Map<RegisteredPlayer, forge.gui.interfaces.IGuiGame> guis = new HashMap<>(); Set<GameType> var = EnumSet.of(GameType.Commander); int eq = 0;
        List<Asiento> orden = new ArrayList<>(sillas); Collections.shuffle(orden);
        for (Asiento a : orden) {
            forge.deck.Deck d = DeckSerializer.fromSections(FileSection.parseSections(Arrays.asList(paraMotor(a.mazo).split("\n"))));
            int n = d.getMain().countAll() + d.getCommanders().size(), quiero = a.mazo.commander.size() + a.mazo.main.values().stream().mapToInt(i -> i).sum(); if (n != quiero) throw new No(409, "El motor solo reconoce " + n + " de las " + quiero + " cartas del mazo de " + a.nombre + ".");
            RegisteredPlayer rp = RegisteredPlayer.forVariants(orden.size(), var, d, null, false, null, null); rp.setTeamNumber(eq++);
            rp.setPlayer(a.ia ? GamePlayerUtil.createAiPlayer(a.nombre, 0, 0) : new LobbyPlayerHuman(a.nombre, 0, 0)); js.add(rp); if (!a.ia) { a.yo = null; a.gui = new Asiento.Gui(a); guis.put(rp, a.gui); }
        }
        terminada = false; averia = ""; HostedMatch h = new HostedMatch(); partida = h;
        try { h.startMatch(GameType.Constructed, var, js, guis); } catch (RuntimeException e) { partida = null; e.printStackTrace(); throw new No(500, "El motor no ha podido empezar: " + e.getMessage()); }
        for (Asiento a : sillas) if (!a.ia) a.manos.execute(() -> { a.preferencias(); auto(a, a.autopaso); });
    }
    static synchronized void otra() {
        if (partida == null) return; if (!terminada) for (Asiento a : sillas) if (a.gui != null) rendirse(a); HostedMatch h = partida; partida = null; for (Asiento a : sillas) { if (a.gui != null) a.gui.cerrar(); a.gui = null; a.yo = null; a.listo = a.ia; }
        try { h.endCurrentGame(); } catch (RuntimeException e) { e.printStackTrace(); } terminada = false;
    }
    static IGameController mando(Asiento a) { return a.gui == null ? null : a.gui.getGameController(); }
    static void auto(Asiento a, boolean on) { IGameController c = mando(a); if (c != null) c.applyYieldUpdate(new YieldUpdate.SetYieldPref(FPref.YIELD_AUTO_PASS_NO_ACTIONS, String.valueOf(on))); }
    static void rendirse(Asiento a) { Asiento.Gui g = a.gui; for (IGameController c : g.getOriginalGameControllers()) c.concede(); for (Asiento.Pregunta p : g.preguntas) p.r.complete(null); }

    static void juego(Asiento a, String t, Map<String, Object> b) {
        Asiento.Gui g = a.gui; if (partida == null || g == null) throw new No(409, "No hay partida en marcha.");
        switch (t) {
            case "respuesta" -> { String id = Json.str(b.get("id")); for (Asiento.Pregunta p : g.preguntas) if (p.id.equals(id)) { p.r.complete(b.get("valor")); return; } return; }
            case "auto" -> { a.autopaso = Boolean.TRUE.equals(b.get("on")); a.manos.execute(() -> auto(a, a.autopaso)); return; }
            case "parada" -> { PhaseType f = PhaseType.valueOf(Json.str(b.get("fase"))); Set<PhaseType> s = Boolean.TRUE.equals(b.get("mia")) ? a.paradasMias : a.paradasRival; synchronized (s) { if (!s.remove(f)) s.add(f); } return; }
            case "frena" -> { a.frena = Boolean.TRUE.equals(b.get("on")); a.manos.execute(a::preferencias); cambio(); return; }
            case "rendirse" -> { rendirse(a); return; }
            default -> { }
        }
        Runnable r = switch (t) {
            case "ok" -> () -> { if (g.on1 && Json.num(b.get("e"), -1) == g.turnoEntrada()) mando(a).selectButtonOk(); };
            case "no" -> () -> { if (g.on2 && Json.num(b.get("e"), -1) == g.turnoEntrada()) mando(a).selectButtonCancel(); };
            case "carta" -> () -> { CardView c = busca(a, Json.num(b.get("id"), -1)); if (c != null) mando(a).selectCard(c, null, new Clic(Boolean.TRUE.equals(b.get("der")) ? 3 : 1)); };
            case "jugador" -> () -> { for (PlayerView p : g.getGameView().getPlayers()) if (p.getId() == Json.num(b.get("id"), -1)) mando(a).selectPlayer(p, new Clic(1)); };
            case "pila" -> () -> { for (StackItemView s : g.getGameView().getStack()) if (s.getId() == Json.num(b.get("id"), -1)) mando(a).selectStackItem(s); };
            case "hastamiturno" -> () -> { a.hastaMiTurno(Boolean.TRUE.equals(b.get("on"))); cambio(); };
            case "siempre" -> () -> { for (StackItemView s : g.getGameView().getStack()) if (s.getId() == Json.num(b.get("id"), -1)) { a.pasaSiempre(s, Boolean.TRUE.equals(b.get("on"))); break; } cambio(); };
            case "disparo" -> () -> { a.disparo(Boolean.TRUE.equals(b.get("si"))); cambio(); };
            case "olvida" -> () -> { a.olvida(); cambio(); };
            case "mana" -> () -> { int i = "WUBRG".indexOf(Json.str(b.get("c"))); mando(a).useMana(i < 0 ? (byte) forge.card.MagicColor.COLORLESS : (byte) (1 << i)); };
            default -> throw new No(400, "Acción desconocida.");
        };
        a.manos.execute(() -> { try { if (mando(a) != null) r.run(); } catch (RuntimeException e) { e.printStackTrace(); g.avisa("El motor ha rechazado esa acción.", List.of()); } });
    }
    record Clic(int b) implements forge.util.ITriggerEvent { public int getButton() { return b; } public int getX() { return 0; } public int getY() { return 0; } }

    private static final forge.game.zone.ZoneType[] ZONAS = {forge.game.zone.ZoneType.Battlefield, forge.game.zone.ZoneType.Hand, forge.game.zone.ZoneType.Command, forge.game.zone.ZoneType.Graveyard, forge.game.zone.ZoneType.Exile, forge.game.zone.ZoneType.Library, forge.game.zone.ZoneType.Stack, forge.game.zone.ZoneType.Flashback};
    /** Solo devuelve cartas que ese jugador puede ver o que están en la mesa. */
    static CardView busca(Asiento a, int id) {
        for (PlayerView p : a.gui.getGameView().getPlayers()) for (var z : ZONAS) { var cs = p.getCards(z); if (cs != null) for (CardView c : cs.threadSafeIterable()) if (c.getId() == id) return z == forge.game.zone.ZoneType.Battlefield || a.gui.mayView(c) ? c : null; }
        for (StackItemView s : a.gui.getGameView().getStack()) if (s.getSourceCard() != null && s.getSourceCard().getId() == id) return s.getSourceCard(); return null;
    }
    static Object detalle(Asiento a, Map<String, String> q) {
        Map<String, Object> m = new LinkedHashMap<>(); CardView c = q.containsKey("id") && a.gui != null ? busca(a, Integer.parseInt(q.get("id"))) : null;
        if (c != null) { Map<String, Object> f = Vista.carta(c, a.gui); m.putAll(f); if (!f.containsKey("oculta")) { String v = ""; try { v = c.isFaceDown() && c.getAlternateState() != null ? c.getText(c.getAlternateState(), new HashMap<>()) : c.getText(); } catch (RuntimeException e) { v = c.getCurrentState().getOracleText(); } m.put("vivo", v == null ? "" : v.trim()); } }
        String n = c != null ? Json.str(m.get("n")) : q.getOrDefault("n", ""); Card k = db == null || n.isEmpty() || m.containsKey("oculta") ? null : db.find(n); if (k != null) { m.put("txt", k.text); m.put("txtEs", k.textEs); m.put("tEs", k.typeEs); if (c == null) { m.put("n", k.name); m.put("es", k.nameEs); m.put("t", k.type); m.put("k", k.cost); m.put("pt", k.pt); m.put("set", k.set); m.put("num", k.num); } }
        return m;
    }
}
