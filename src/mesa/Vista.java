package cuartasilla;

import forge.card.*;
import forge.card.mana.ManaCost;
import forge.game.*;
import forge.game.card.*;
import forge.game.card.CardView.CardStateView;
import forge.game.combat.CombatView;
import forge.game.player.*;
import forge.game.spellability.StackItemView;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.*;
import forge.trackable.*;
import java.util.*;

/** Traduce el estado del motor a lo que puede ver un jugador concreto. Lo oculto no sale del servidor. */
final class Vista {
    private Vista() { }

    static Map<String, Object> carta(CardView c, Asiento.Gui g) {
        Map<String, Object> m = new LinkedHashMap<>(); m.put("id", c.getId());
        CardStateView s = c.getCurrentState(); boolean ver = g.mayView(c);
        if (c.isFaceDown() && ver && !c.canFaceDownBeShownToAny(g.getLocalPlayers())) ver = false;
        if (c.getZone() == ZoneType.Battlefield) estado(m, c, s);
        if (!ver) { m.put("oculta", true); return m; }
        if (c.isFaceDown() && c.getAlternateState() != null) { m.put("bocabajo", true); s = c.getAlternateState(); }
        ficha(m, c, s); return m;
    }
    static Map<String, Object> papel(CardView c) { Map<String, Object> m = new LinkedHashMap<>(); m.put("id", -1); ficha(m, c, c.getCurrentState()); return m; }

    private static void ficha(Map<String, Object> m, CardView c, CardStateView s) {
        String n = s.getOracleName() == null || s.getOracleName().isEmpty() ? s.getName() : s.getOracleName(); Card k = n == null ? null : Mesa.db.find(n);
        m.put("n", n == null ? "" : n.replaceAll(" \\(\\d+\\)", "")); if (k != null && !k.nameEs.isEmpty() && (k.front.equals(n) || k.name.equals(n))) m.put("es", k.nameEs);
        m.put("t", String.valueOf(s.getType())); ManaCost mc = s.getManaCost(); if (mc != null && !mc.isNoCost()) m.put("k", mc.toString().replace("}{", " ").replaceAll("[{}]", "").replace("/", ""));
        ColorSet cs = s.getColors(); if (cs != null) { StringBuilder b = new StringBuilder(); if (cs.hasWhite()) b.append('W'); if (cs.hasBlue()) b.append('U'); if (cs.hasBlack()) b.append('B'); if (cs.hasRed()) b.append('R'); if (cs.hasGreen()) b.append('G'); m.put("col", b.toString()); }
        if (s.isCreature() || s.isVehicle()) m.put("pt", s.getPower() + "/" + s.getToughness()); else if (s.isPlaneswalker()) m.put("loy", s.getLoyalty()); else if (s.isBattle()) m.put("loy", s.getDefense());
        if (k != null && !k.set.isEmpty() && (!c.isToken() || k.paper)) { m.put("set", k.set); m.put("num", k.num); if (k.faces.size() > 1 && k.faces.get(1).equals(n) && k.layout.matches("DoubleFaced|Modal")) m.put("back", true); }
        if (c.isToken()) m.put("tok", true); if (c.isCommander()) m.put("cmd", true);
    }
    private static void estado(Map<String, Object> m, CardView c, CardStateView s) {
        if (c.isTapped()) m.put("tap", true); if (c.isSick() && s.isCreature()) m.put("sick", true); if (c.getDamage() > 0) m.put("dmg", c.getDamage()); if (c.isPhasedOut()) m.put("fase", true);
        if (s.isCreature()) m.put("pt", s.getPower() + "/" + s.getToughness());
        m.put("g", s.isLand() ? "t" : s.isCreature() ? "c" : "o"); if (c.isAttacking()) m.put("atk", true); if (c.isBlocking()) m.put("blk", true);
        GameEntityView at = c.getEntityAttachedTo(); if (at != null) m.put("en", (at instanceof PlayerView ? "p" : "") + at.getId());
        var ct = c.getCounters(); if (ct != null && !ct.isEmpty()) { Map<String, Integer> x = new LinkedHashMap<>(); ct.entrySet().forEach(e -> x.put(e.getElement().getName(), e.getCount())); m.put("cnt", x); }
        if (c.getOwner() != null && c.getController() != null && !c.getOwner().equals(c.getController())) m.put("de", c.getOwner().getName());
        if (c.getChosenType() != null && !c.getChosenType().isEmpty()) m.put("nota", c.getChosenType());
    }
    static List<Object> zona(PlayerView p, ZoneType z, Asiento.Gui g, boolean soloVisibles) {
        List<Object> l = new ArrayList<>(); var cs = p.getCards(z); if (cs == null) return l;
        for (CardView c : cs.threadSafeIterable()) if (!soloVisibles || g.mayView(c)) l.add(carta(c, g)); return l;
    }

    static Map<String, Object> estado(Asiento a) {
        Asiento.Gui g = a.gui; GameView v = g.getGameView(); Map<String, Object> m = new LinkedHashMap<>(); if (v == null) return m;
        m.put("turno", v.getTurn()); m.put("fase", v.getPhase() == null ? "" : v.getPhase().name()); m.put("de", v.getPlayerTurn() == null ? -1 : v.getPlayerTurn().getId()); m.put("mulligan", v.isMulligan());
        m.put("fin", v.isGameOver()); if (v.isGameOver()) m.put("gana", v.getWinningPlayerName()); m.put("yo", a.yo == null ? -1 : a.yo.getId()); if (g.getDayTime() != null) m.put("dia", g.getDayTime());
        List<Object> js = new ArrayList<>(); List<PlayerView> todos = new ArrayList<>(); for (PlayerView p : v.getPlayers()) todos.add(p);
        for (PlayerView p : todos) {
            Map<String, Object> j = new LinkedHashMap<>(); boolean yo = p.equals(a.yo); j.put("id", p.getId()); j.put("n", p.getName()); j.put("vida", p.getLife()); j.put("ia", p.isAI()); if (p.getHasLost()) j.put("fuera", true); if (p.getHasPriority()) j.put("prio", true);
            Asiento sil = Mesa.deJugador(p); if (sil != null && !sil.conectado()) j.put("ausente", true); if (sil != null && sil.gui != null ? !sil.gui.preguntas.isEmpty() || sil.gui.entrada() != null : p.getHasPriority()) j.put("piensa", true);
            j.put("mano", p.getZoneSize(ZoneType.Hand)); j.put("bib", p.getZoneSize(ZoneType.Library)); j.put("manoVista", zona(p, ZoneType.Hand, g, true));
            List<Object> top = new ArrayList<>(); var lib = p.getLibrary(); if (lib != null && !lib.isEmpty()) { CardView t = lib.get(0); if (g.mayView(t)) top.add(carta(t, g)); } j.put("cima", top);
            j.put("mesa", zona(p, ZoneType.Battlefield, g, false)); j.put("cem", zona(p, ZoneType.Graveyard, g, false)); j.put("exi", zona(p, ZoneType.Exile, g, false)); j.put("mando", zona(p, ZoneType.Command, g, true));
            Map<String, Object> mana = new LinkedHashMap<>(); for (byte b : new byte[]{MagicColor.WHITE, MagicColor.BLUE, MagicColor.BLACK, MagicColor.RED, MagicColor.GREEN, MagicColor.COLORLESS}) { int n = p.getMana(b); if (n > 0) mana.put(b == MagicColor.COLORLESS ? "C" : String.valueOf("WUBRG".charAt(Integer.numberOfTrailingZeros(b & 0xff))), n); } j.put("mana", mana);
            Map<String, Integer> cnt = new LinkedHashMap<>(); if (p.getCounters() != null) p.getCounters().entrySet().forEach(e -> cnt.put(e.getElement().getName(), e.getCount())); j.put("cnt", cnt);
            List<Object> cd = new ArrayList<>(); for (PlayerView o : todos) if (o.getCommanders() != null) for (CardView c : o.getCommanders()) { int d = p.getCommanderDamage(c); if (d > 0) cd.add(Map.of("n", c.getName(), "d", d)); } j.put("dcmd", cd);
            js.add(j);
        }
        m.put("jug", js);
        List<Object> pila = new ArrayList<>(); if (v.getStack() != null) for (StackItemView s : v.getStack()) {
            Map<String, Object> i = new LinkedHashMap<>(); i.put("id", s.getId()); i.put("txt", s.getText()); if (s.isAbility()) { i.put("hab", true); if (a.siempre(s)) i.put("siempre", true); } if (s.getActivatingPlayer() != null) i.put("de", s.getActivatingPlayer().getName()); if (s.getSourceCard() != null) i.put("c", carta(s.getSourceCard(), g));
            List<String> t = new ArrayList<>(); for (StackItemView x = s; x != null; x = x.getSubInstance()) { if (x.getTargetCards() != null) for (CardView c : x.getTargetCards()) t.add(String.valueOf(c.getId())); if (x.getTargetPlayers() != null) for (PlayerView p : x.getTargetPlayers()) t.add("p" + p.getId()); } i.put("obj", t); pila.add(i);
        }
        m.put("pila", pila);
        List<Object> com = new ArrayList<>(); CombatView cv = v.getCombat(); if (cv != null) for (CardView at : cv.getAttackers()) {
            GameEntityView d = cv.getDefender(at); List<Object> bl = new ArrayList<>(); var bs = cv.getBlockers(at); if (bs == null || bs.isEmpty()) bs = cv.getPlannedBlockers(at); if (bs != null) for (CardView b : bs) bl.add(b.getId());
            com.add(Map.of("a", at.getId(), "d", d == null ? "" : (d instanceof PlayerView ? "p" : "") + d.getId(), "dn", d == null ? "" : d.getName(), "b", bl));
        }
        m.put("combate", com);
        m.put("msg", g.vigente() ? g.mensaje : ""); if (g.sobre != null) m.put("sobre", carta(g.sobre, g)); int ent = g.turnoEntrada(); m.put("e", ent); m.put("b", List.of(List.of(g.b1, g.on1 && ent != 0), List.of(g.b2, g.on2 && g.vigente())));
        Selection s = g.getSelection(); Map<String, Object> sl = new LinkedHashMap<>(); sl.put("ok", ids(s.cards())); sl.put("obj", ids(s.targets())); sl.put("sel", ids(s.chosen())); sl.put("act", ids(s.actionable())); m.put("s", sl);
        Asiento.Pregunta p = g.preguntas.peek(); if (p != null) m.put("preg", p.datos);
        List<Object> av = new ArrayList<>(); for (Asiento.Aviso x : g.avisos) av.add(Map.of("n", x.n(), "t", x.texto(), "c", x.cartas())); m.put("av", av);
        m.put("auto", a.autopaso); m.put("pm", a.paradasMias.stream().map(Enum::name).collect(java.util.stream.Collectors.toList())); m.put("pr", a.paradasRival.stream().map(Enum::name).collect(java.util.stream.Collectors.toList()));
        m.put("tipo", g.tipo()); m.put("pasa", a.pasando()); m.put("frena", a.frena); m.put("reglas", a.siempres()); if (g.disparo() != null) m.put("disparo", true); if (g.vidasAntes != null) m.put("antes", g.vidasAntes);
        if (g.entrada() instanceof forge.gamemodes.match.input.InputAttack i && g.vigente()) m.put("defs", defensores(i, s));
        List<Object> log = new ArrayList<>(); GameLog gl = v.getGameLog(); if (gl != null) { List<GameLogEntry> es = gl.getAllEntries(); for (int i = es.size() - 1; i >= 0 && log.size() < 70; i--) { GameLogEntry e = es.get(i); if (interesa(e)) log.add(0, List.of(e.type().name(), frase(e.message()))); } } m.put("log", log);
        return m;
    }
    private static java.lang.reflect.Field campoDef;
    /** A quién se puede atacar: jugadores y planeswalkers. El motor no lo publica, así que se lee de su petición. */
    private static List<Object> defensores(Object entrada, Selection s) {
        List<Object> l = new ArrayList<>(), sel = ids(s.chosen());
        try { if (campoDef == null) { campoDef = entrada.getClass().getDeclaredField("defenders"); campoDef.setAccessible(true); }
            for (Object o : (Iterable<?>) campoDef.get(entrada)) { GameEntityView e = GameEntityView.get((GameEntity) o); boolean j = e instanceof PlayerView; Object id = j ? "p" + e.getId() : (Object) e.getId(); Map<String, Object> m = new LinkedHashMap<>(); m.put("id", String.valueOf(id)); m.put("n", e.getName()); if (j) m.put("vida", ((PlayerView) e).getLife()); if (sel.contains(id)) m.put("sel", true); l.add(m); }
        } catch (ReflectiveOperationException | RuntimeException e) { System.err.println("Sin lista de defensores: " + e); } return l;
    }

    // ---- registro ----
    private static boolean interesa(GameLogEntry e) { return e.type() != GameLogEntryType.MANA && e.type() != GameLogEntryType.PHASE && !(e.type() == GameLogEntryType.STACK_RESOLVE && (!e.message().contains(" - ") || e.message().matches("[^\\n]+ - Criatura [^ ]+ / [^ ]+"))) && !e.message().matches(".* escogió \\{[WUBRGC]\\}"); }
    private static final java.util.regex.Pattern LANZA = java.util.regex.Pattern.compile("^(.+? )(lanza|activa|acciona) (.+?)( con objetivo .*)?$", java.util.regex.Pattern.DOTALL), VIDA = java.util.regex.Pattern.compile("^Life: (.+) (-?\\d+) > (-?\\d+)$"), ZONA = java.util.regex.Pattern.compile("^(.+?) se puso en (\\w+)(?: desde (\\w+))?\\.$");
    /** Deja en castellano corriente lo que el motor apunta a medias en inglés. */
    static String frase(String t) {
        var m = VIDA.matcher(t); if (m.matches()) { int a = Integer.parseInt(m.group(2)), b = Integer.parseInt(m.group(3)); return m.group(1) + (b < a ? " pierde " + (a - b) : " gana " + (b - a)) + " y se queda en " + b + "."; }
        m = ZONA.matcher(t); if (m.matches()) { String z = switch (m.group(2)) { case "Graveyard" -> "va al cementerio"; case "Exile" -> "va al exilio"; case "Hand" -> "vuelve a la mano"; case "Battlefield" -> "entra en la mesa"; case "Library" -> "va a la biblioteca"; case "Command" -> "vuelve a la zona de mando"; default -> null; }; if (z != null) return m.group(1) + " " + z + "."; }
        m = LANZA.matcher(t); if (m.matches()) { Card k = Mesa.db == null ? null : Mesa.db.find(m.group(3).trim()); return m.group(1) + (m.group(2).equals("lanza") ? "lanza " : m.group(2).equals("activa") ? "activa " : "dispara ") + (k == null || k.nameEs.isEmpty() ? m.group(3) : k.nameEs) + (m.group(4) == null ? "" : m.group(4).replaceAll("[\\[\\]]", "")); }
        if (t.contains(" asigna a ")) t = t.replace(" and ", " y "); return t.replaceFirst(" discards (.+)$", " descarta $1");
    }
    /** Lo ocurrido desde que terminó el último turno de ese jugador, separado por turnos. */
    static Object resumen(Asiento a) {
        GameView v = a.gui == null ? null : a.gui.getGameView(); List<Object> turnos = new ArrayList<>(); if (v == null || v.getGameLog() == null || a.yo == null) return Map.of("turnos", turnos);
        List<GameLogEntry> es = new ArrayList<>(v.getGameLog().getAllEntries()); String mio = "(" + a.yo.getName() + ")"; int fin = es.size(), ini = 0; boolean ahora = v.getPlayerTurn() != null && v.getPlayerTurn().equals(a.yo);
        for (int i = es.size() - 1; i >= 0; i--) if (es.get(i).type() == GameLogEntryType.TURN && es.get(i).message().trim().endsWith(mio)) { if (ahora) { fin = i; ahora = false; continue; } for (ini = i + 1; ini < fin && es.get(ini).type() != GameLogEntryType.TURN; ini++) { } break; }
        List<Object> l = null; for (GameLogEntry e : es.subList(Math.min(ini, fin), fin)) {
            if (e.type() == GameLogEntryType.TURN) { String t = e.message(); int k = t.indexOf('('); l = new ArrayList<>(); Map<String, Object> m = new LinkedHashMap<>(); m.put("n", k > 0 ? t.substring(k + 1, t.lastIndexOf(')')) : t); m.put("l", l); turnos.add(m); continue; }
            if (l == null || !interesa(e) || l.size() >= 60) continue; String t = e.message();
            if (switch (e.type()) { case LIFE, LAND, DISCARD, STACK_ADD, PLAYER_CONTROL, GAME_OUTCOME -> true; case ZONE_CHANGE -> t.contains("desde Battlefield"); case COMBAT -> !t.contains(" no bloquea "); default -> false; }) l.add(List.of(e.type().name(), frase(t)));
        }
        while (turnos.size() > 8) turnos.remove(0); return Map.of("turnos", turnos);
    }
    private static List<Object> ids(List<? extends TrackableObject> l) { Set<Object> r = new LinkedHashSet<>(); for (TrackableObject o : l) if (o != null) r.add((o instanceof PlayerView ? "p" : o instanceof StackItemView ? "s" : "") + o.getId()); return new ArrayList<>(r); }
}
