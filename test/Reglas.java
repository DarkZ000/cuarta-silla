package cuartasilla;

import forge.game.*;
import forge.game.card.*;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.*;
import forge.game.zone.ZoneType;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import java.util.stream.*;

/** Situaciones concretas jugadas a través de la mesa (los mismos clics y preguntas que el navegador) y comparadas con el reglamento. */
public class Reglas {
    static List<Asiento> S = new ArrayList<>(); static int ok = 0; static List<String> mal = new ArrayList<>(); static String caso = ""; static StringBuilder traza = new StringBuilder();
    static final class Fallo extends RuntimeException { Fallo(String m) { super(m); } }

    // ---- lo que ve y hace un jugador ----
    static Map<String, Object> ve(int i) { for (int n = 0; ; n++) try { return Vista.estado(S.get(i)); } catch (RuntimeException e) { if (n > 40) throw e; duerme(25); } }
    static void duerme(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { throw new RuntimeException(e); } }
    static void hasta(String que, BooleanSupplier c) { hasta(que, c, 9000); }
    static void hasta(String que, BooleanSupplier c, long ms) { long t = System.currentTimeMillis() + ms; while (true) { boolean b = false; try { b = c.getAsBoolean(); } catch (RuntimeException ignored) { } if (b) return; if (System.currentTimeMillis() > t) throw new Fallo("no ocurrió: " + que + " · " + foto()); duerme(20); } }
    static String foto() { StringBuilder b = new StringBuilder(fase() + " turno de " + J(juego().getPhaseHandler().getPlayerTurn())); for (int i = 0; i < S.size(); i++) { Map<String, Object> v = ve(i); Map<String, Object> p = Json.obj(v.get("preg")); b.append(" | ").append(i).append(": e=").append(v.get("e")).append(" «").append(String.valueOf(v.get("msg")).replace("\n", " / ")).append("»").append(p.isEmpty() ? "" : " PREG " + p.get("tipo") + " «" + p.get("titulo") + "» " + textos(p)); } return b.toString(); }
    static Game juego() { return Mesa.partida.getGame(); }
    static PhaseType fase() { return juego().getPhaseHandler().getPhase(); }
    static int J(Player p) { for (int i = 0; i < S.size(); i++) if (p != null && p.getView().equals(S.get(i).yo)) return i; return -1; }
    static Player P(int i) { for (Player p : juego().getRegisteredPlayers()) if (p.getView().equals(S.get(i).yo)) return p; throw new Fallo("sin jugador " + i); }
    static void haz(int i, Object... kv) { Map<String, Object> m = new HashMap<>(); for (int k = 0; k < kv.length; k += 2) m.put((String) kv[k], kv[k + 1]); try { Mesa.accion(S.get(i), m); } catch (Mesa.No e) { throw new Fallo(e.getMessage()); } catch (Exception e) { throw new RuntimeException(e); } }
    static boolean toca(int i) { return Json.num(ve(i).get("e"), 0) != 0 && S.get(i).gui.preguntas.isEmpty(); }
    static String msg(int i) { return String.valueOf(ve(i).get("msg")); }
    static boolean prio(int i) { return toca(i) && msg(i).startsWith("Prioridad:"); }
    static void espera(int i) { hasta("prioridad de " + i, () -> prio(i)); }
    static void pulsa(int i) { hasta("botón de " + i, () -> toca(i)); haz(i, "tipo", "ok", "e", ve(i).get("e")); duerme(60); }
    static void cancela(int i) { hasta("botón de " + i, () -> toca(i)); haz(i, "tipo", "no", "e", ve(i).get("e")); duerme(60); }
    static void clic(int i, Card c) { haz(i, "tipo", "carta", "id", (long) c.getId()); duerme(130); }
    static void clicJ(int i, int j) { haz(i, "tipo", "jugador", "id", (long) P(j).getId()); duerme(100); }
    static Card en(int i, ZoneType z, String n) { for (Card c : P(i).getCardsIn(z)) if (c.getName().equals(n) || c.getName().startsWith(n + " //")) return c; throw new Fallo(n + " no está en " + z + " de " + i + ": " + P(i).getCardsIn(z)); }
    static int cuenta(int i, ZoneType z, String n) { int k = 0; for (Card c : P(i).getCardsIn(z)) if (c.getName().equals(n)) k++; return k; }
    static Card campo(int i, String n) { return en(i, ZoneType.Battlefield, n); }
    static Card mano(int i, String n) { return en(i, ZoneType.Hand, n); }
    static boolean hay(int i, ZoneType z, String n) { return cuenta(i, z, n) > 0; }

    // ---- preguntas ----
    static List<String> textos(Map<String, Object> p) { List<String> l = new ArrayList<>(); for (Object o : Json.arr(p.get("opciones"))) { Map<String, Object> m = Json.obj(o), c = Json.obj(m.get("c")); l.add(c.isEmpty() ? Json.str(m.get("t")) : Json.str(c.get("n"))); } for (Object o : Json.arr(p.get("botones"))) l.add(String.valueOf(o)); return l; }
    static Map<String, Object> preg(int i) { hasta("pregunta a " + i, () -> !S.get(i).gui.preguntas.isEmpty()); return S.get(i).gui.preguntas.peek().datos; }
    static boolean hayPreg(int i) { duerme(150); return !S.get(i).gui.preguntas.isEmpty(); }
    static void resp(int i, Object v) { Asiento.Pregunta p = S.get(i).gui.preguntas.peek(); traza.append("   ").append(i).append(" «").append(p.datos.get("titulo")).append("» ").append(textos(p.datos)).append(" → ").append(v).append('\n'); haz(i, "tipo", "respuesta", "id", p.id, "valor", v); duerme(90); }
    static void elige(int i, String... n) { Map<String, Object> p = preg(i); List<String> t = textos(p); List<Object> r = new ArrayList<>(); for (String x : n) { int k = -1; for (int j = 0; j < t.size(); j++) if (!r.contains((long) j) && (t.get(j).equals(x) || t.get(j).contains(x))) { k = j; break; } if (k < 0) throw new Fallo("«" + x + "» no está entre " + t + " («" + p.get("titulo") + "»)"); r.add((long) k); } resp(i, p.get("tipo").equals("botones") ? r.get(0) : r); }
    /** Sí/no venga como pregunta emergente o como botones de la barra. */
    static void sino(int i, boolean si) { hasta("sí/no de " + i, () -> !S.get(i).gui.preguntas.isEmpty() || toca(i) && !msg(i).startsWith("Prioridad:")); if (!S.get(i).gui.preguntas.isEmpty()) resp(i, si ? 0L : 1L); else { traza.append("   ").append(i).append(" «").append(msg(i).replace("\n", " / ")).append("» → ").append(si).append('\n'); if (si) pulsa(i); else cancela(i); } }

    // ---- jugadas ----
    static void lanza(int i, String n) { lanza(i, mano(i, n)); }
    static void lanza(int i, Card c) { espera(i); clic(i, c); }
    static void paga(int i) { hasta("pago de " + i, () -> msg(i).contains("Paga el coste")); hasta("auto", () -> { if (!msg(i).contains("Paga el coste")) return true; if (toca(i) && Boolean.TRUE.equals(Json.arr(Json.arr(ve(i).get("b")).get(0)).get(1))) { pulsa(i); duerme(150); } return !msg(i).contains("Paga el coste"); }); duerme(80); }
    static void objetivo(int i, Card c) { hasta("elegir objetivo", () -> { Map<String, Object> s = Json.obj(ve(i).get("s")); return Json.arr(s.get("ok")).contains(c.getId() + "") || Json.arr(s.get("obj")).contains(c.getId() + "") || Json.arr(s.get("ok")).contains(c.getId()) || Json.arr(s.get("obj")).contains(c.getId()); }); clic(i, c); fijaObj(i); }
    static void objetivoJ(int i, int j) { hasta("elegir jugador", () -> Json.arr(Json.obj(ve(i).get("s")).get("obj")).contains("p" + P(j).getId())); clicJ(i, j); fijaObj(i); }
    static void fijaObj(int i) { duerme(100); if (toca(i) && !msg(i).startsWith("Prioridad:") && !msg(i).contains("Paga el coste") && msg(i).matches("(?s).*([Oo]bjetivo|[Ss]elecciona).*") && Boolean.TRUE.equals(Json.arr(Json.arr(ve(i).get("b")).get(0)).get(1))) pulsa(i); }
    /** Todos pasan hasta que la pila se vacía. */
    static void resuelve() { hasta("resolver la pila", () -> { if (juego().getStack().isEmpty() && !juego().getStack().isResolving()) return true; if (S.stream().anyMatch(a -> !a.gui.preguntas.isEmpty())) return true; for (int i = 0; i < S.size(); i++) if (prio(i)) { pulsa(i); break; } else if (toca(i) && !msg(i).startsWith("Prioridad:")) return true; return false; }, 15000); duerme(250); }
    /** Todos pasan hasta llegar a una fase del turno de alguien. */
    static void avanza(int de, PhaseType f) { hasta("llegar a " + f + " de " + de, () -> { if (J(juego().getPhaseHandler().getPlayerTurn()) == de && fase() == f && (f.name().startsWith("COMBAT_DECLARE") ? S.stream().anyMatch(a -> toca(S.indexOf(a))) : juego().getStack().isEmpty() && (prio(de) || f == PhaseType.CLEANUP))) return true; for (int i = 0; i < S.size(); i++) if (toca(i)) { String m = msg(i); if (m.startsWith("Prioridad:") || m.contains("atacar") || m.contains("bloquear")) { pulsa(i); return false; } } return false; }, 25000); duerme(100); }

    /** Sigue la jugada hasta que se cumple algo: paga, pasa y contesta. En las preguntas elige la primera opción que contenga alguno de los textos; si ninguna, la primera obligatoria. */
    static void sigue(BooleanSupplier fin, int objetivo, String... prefiere) {
        hasta("terminar la jugada", () -> { if (fin.getAsBoolean()) return true;
            for (int i = 0; i < S.size(); i++) {
                if (!S.get(i).gui.preguntas.isEmpty()) { Map<String, Object> p = preg(i); List<String> t = textos(p); String tipo = Json.str(p.get("tipo")); int q = -1; for (String x : prefiere) for (int j = 0; j < t.size() && q < 0; j++) if (t.get(j).toLowerCase().contains(x.toLowerCase())) q = j;
                    if (tipo.equals("botones")) resp(i, (long) Math.max(0, q)); else if (tipo.equals("texto")) resp(i, prefiere.length > 0 ? prefiere[0] : "1"); else if (tipo.equals("reparto")) { List<Object> v = new ArrayList<>(); for (Object o : Json.arr(p.get("opciones"))) v.add(Json.obj(o).get("ini")); resp(i, v); }
                    else { int min = Json.num(p.get("min"), 0); List<Object> v = new ArrayList<>(); if (q >= 0) v.add((long) q); for (int j = 0; v.size() < min; j++) if (!v.contains((long) j)) v.add((long) j); resp(i, v); } return false; }
                if (!toca(i)) continue; String m = msg(i);
                if (m.contains("Paga el coste")) { paga(i); return false; }
                if (m.startsWith("Prioridad:")) { if (!juego().getStack().isEmpty()) { pulsa(i); return false; } continue; }
                if (m.contains("atacar") || m.contains("bloquear")) continue;
                List<Object> o = Json.arr(Json.obj(ve(i).get("s")).get("obj")), k = Json.arr(Json.obj(ve(i).get("s")).get("ok")); traza.append("   ").append(i).append(" barra «").append(m.replace("\n", " / ")).append("» ").append(ve(i).get("b")).append(o).append(k).append('\n');
                if (objetivo >= 0 && o.contains("p" + P(objetivo).getId())) { clicJ(i, objetivo); fijaObj(i); return false; }
                boolean b1 = Boolean.TRUE.equals(Json.arr(Json.arr(ve(i).get("b")).get(0)).get(1)); if (b1) pulsa(i); else if (!o.isEmpty() || !k.isEmpty()) { List<Object> ya = Json.arr(Json.obj(ve(i).get("s")).get("sel")); String x = (o.isEmpty() ? k : o).stream().map(String::valueOf).filter(y -> ya.stream().noneMatch(z -> y.equals(String.valueOf(z)))).findFirst().orElseThrow(); if (x.startsWith("p")) haz(i, "tipo", "jugador", "id", Long.parseLong(x.substring(1))); else haz(i, "tipo", x.startsWith("s") ? "pila" : "carta", "id", Long.parseLong(x.replace("s", ""))); duerme(150); fijaObj(i); } return false;
            } return false; }, 15000); duerme(250);
    }
    static boolean quieto(int i) { return juego().getStack().isEmpty() && prio(i); }
    static void mesa(int n, String estado) { mesa(n, estado, false); }
    static void mesa(int n, String estado, boolean auto) {
        Mesa.otra(); while (Mesa.sillas.size() > n) Mesa.sillas.remove(Mesa.sillas.size() - 1);
        while (Mesa.sillas.size() < n) { Map<String, Object> m = new HashMap<>(Map.of("nombre", "J" + Mesa.sillas.size(), "codigo", "abcd")); if (Mesa.sillas.isEmpty()) m.put("clave", "jefe"); Mesa.entrar(m, "x"); }
        S = new ArrayList<>(Mesa.sillas); String l = "Commander\n1 Isamaru, Hound of Konda\n\nDeck\n99 Plains"; String lc = CMD == null ? l : CMD;
        for (Asiento a : S) { Mesa.poner(a, Deck.parse(a == S.get(0) ? lc : l, Mesa.db)); a.listo = true; a.autopaso = auto; a.paradasMias.addAll(EnumSet.allOf(PhaseType.class)); a.paradasRival.addAll(EnumSet.allOf(PhaseType.class)); }
        Mesa.empezar(); inicio(); if (estado == null) return;
        espera(primero()); GameState g = new GameState(); List<String> ls = new ArrayList<>(); // el estado se escribe por silla y el motor ordena por turno
        List<Player> ord = juego().getPlayers(); for (String x : ("turn=9\nactivephase=MAIN1\nactiveplayer=p0\nremovesummoningsickness=true\n" + estado).split("\n")) { x = x.trim(); if (x.isEmpty()) continue; java.util.regex.Matcher m = java.util.regex.Pattern.compile("p(\\d)(?=[a-z]*=|$)").matcher(x); ls.add(m.replaceAll(r -> "p" + ord.indexOf(P(Integer.parseInt(r.group(1)))))); }
        for (int i = 0; i < n; i++) { String pre = "p" + ord.indexOf(P(i)); for (String z : List.of("hand", "battlefield", "graveyard", "exile", "library")) if (ls.stream().noneMatch(x -> x.startsWith(pre + z + "="))) if (z.equals("library")) ls.add(pre + "library=Plains;Plains;Plains;Plains;Plains;Plains;Plains;Plains;Plains;Plains;Plains;Plains"); else ls.add(pre + z + "="); if (ls.stream().noneMatch(x -> x.startsWith(pre + "life="))) ls.add(pre + "life=40"); }
        g.parse(ls); g.applyToGame(juego()); duerme(300); for (Asiento a : S) for (var c : a.gui.getOriginalGameControllers()) ((forge.player.PlayerControllerHuman) c).getInputQueue(); refresca(primero());
    }
    static String registro() { StringBuilder b = new StringBuilder("   ESTADO "); try { b.append(foto()); for (var s : juego().getStack()) b.append("\n   PILA ").append(s); var l = juego().getGameLog().getLogEntries(null); for (int i = Math.min(14, l.size()) - 1; i >= 0; i--) b.append("\n   LOG ").append(String.valueOf(l.get(i)).replace("\n", " / ")); } catch (RuntimeException e) { b.append(e); } return b.append("\n").toString(); }
    static String CMD = null; static int prim;
    static int primero() { return prim; }
    static void refresca(int i) { if (prio(i) && J(juego().getPhaseHandler().getPlayerTurn()) != i) pulsa(i); }
    static void inicio() { // sorteo y manos
        prim = -1; hasta("empezar", () -> { for (int i = 0; i < S.size(); i++) if (!S.get(i).gui.preguntas.isEmpty()) resp(i, List.of(0L)); else if (toca(i)) { if (msg(i).contains("Toca su nombre")) { clicJ(i, 0); } else if (msg(i).contains("jugar primero o ceder")) { if (i == 0) pulsa(i); else cancela(i); } else if (msg(i).contains("mulligan") && !MULL) { pulsa(i); } } return juego().getPhaseHandler().getPhase() != null && !juego().getView().isMulligan() && (prim = J(juego().getPhaseHandler().getPlayerTurn())) >= 0 && prio(prim) || MULL && S.stream().allMatch(a -> true) && IntStream.range(0, S.size()).anyMatch(i -> msg(i).contains("mulligan")); }, 30000);
    }
    static boolean MULL = false;

    static void es(String que, Object sale, Object debe) { if (!Objects.equals(sale, debe)) throw new Fallo(que + ": salió " + sale + ", debía ser " + debe); }
    static void si(String que, boolean b) { if (!b) throw new Fallo(que); }
    interface Prueba { void run() throws Exception; }
    static String FILTRO = "";
    static void prueba(String regla, String nombre, Prueba p) {
        if (!FILTRO.isEmpty() && !(regla + " " + nombre).matches("(?i).*(" + FILTRO + ").*")) return; caso = nombre; traza.setLength(0); CMD = null; MULL = false; long t = System.currentTimeMillis();
        try { p.run(); ok++; System.out.println("ok    " + regla + "  " + nombre + "  (" + (System.currentTimeMillis() - t) + " ms)"); }
        catch (Throwable e) { mal.add(regla + " " + nombre); System.out.println("FALLA " + regla + "  " + nombre + "\n      " + (e instanceof Fallo ? e.getMessage() : e.toString() + " " + Arrays.stream(e.getStackTrace()).limit(4).map(String::valueOf).collect(Collectors.joining(" < "))) + "\n" + traza + registro()); }
        System.out.flush();
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 1) FILTRO = a[1]; Path casa = Files.createTempDirectory("reglas"); System.setProperty("mesa.suelta", "true");
        Mesa.main(new String[]{a[0], casa.toString(), "36877"}); if (!Mesa.averia.isEmpty()) throw new IllegalStateException(Mesa.averia);
        Casos.todos(); System.out.println("\n" + ok + " bien, " + mal.size() + " mal"); mal.forEach(m -> System.out.println("  - " + m)); System.exit(mal.size());
    }
}
