package cuartasilla;

import forge.LobbyPlayer;
import forge.ai.*;
import forge.deck.CardPool;
import forge.game.*;
import forge.game.card.*;
import forge.game.event.GameEvent;
import forge.game.phase.PhaseType;
import forge.game.player.*;
import forge.game.spellability.*;
import forge.gamemodes.match.*;
import forge.interfaces.IGameController;
import forge.item.*;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.localinstance.skin.FSkinProp;
import forge.trackable.*;
import forge.util.*;
import java.util.*;
import java.util.concurrent.*;

/** Una silla de la mesa: su ficha de acceso, su mazo y, durante la partida, su puente con el motor. */
final class Asiento {
    final int id; final String ficha; volatile String nombre; volatile boolean ia, listo, anfitrion; volatile Deck mazo; volatile List<Deck> mios = List.of(); volatile Map<String, Object> analisis;
    volatile long visto = System.currentTimeMillis(); volatile Gui gui;
    volatile PlayerView yo; volatile boolean autopaso = true;
    final Set<PhaseType> paradasMias = EnumSet.of(PhaseType.MAIN1, PhaseType.COMBAT_DECLARE_BLOCKERS, PhaseType.MAIN2);
    final Set<PhaseType> paradasRival = EnumSet.of(PhaseType.COMBAT_DECLARE_ATTACKERS, PhaseType.COMBAT_DECLARE_BLOCKERS, PhaseType.END_OF_TURN);
    /** Las órdenes de cada jugador van en su hilo: si una abre una pregunta, solo espera él. */
    final ExecutorService manos;
    Asiento(int id, String ficha, String nombre) {
        this.id = id; this.ficha = ficha; this.nombre = nombre;
        manos = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "jugador-" + id); t.setDaemon(true); return t; });
    }
    // ---- menos pausas ----
    /** Si mientras pasa hasta su turno quiere que se le pare también cuando un rival lance algo. */
    volatile boolean frena;
    private forge.player.PlayerControllerHuman motor() { Gui g = gui; return g != null && g.getGameController() instanceof forge.player.PlayerControllerHuman h ? h : null; }
    boolean siempre(StackItemView s) { var h = motor(); return h != null && s.getKey() != null && h.getYieldController().shouldAutoYield(s.getKey()); }
    String pasando() { var h = motor(); if (h == null) return ""; var y = h.getYieldController(); return y.getAutoPassUntilMarker() != null ? "turno" : y.autoPassUntilEndOfTurn() ? "fin" : ""; }
    int siempres() { var h = motor(); if (h == null) return 0; int n = 0; for (String x : h.getYieldController().getAutoYields()) n++; for (var x : h.getYieldController().getAutoTriggers()) n++; return n; }
    void preferencias() {
        var h = motor(); if (h == null) return; var y = h.getYieldController();
        y.setPref(FPref.YIELD_INTERRUPT_ON_ATTACKERS, "true"); y.setPref(FPref.YIELD_INTERRUPT_ON_TARGETING, "true"); y.setPref(FPref.YIELD_INTERRUPT_ON_MASS_REMOVAL, "true"); y.setPref(FPref.YIELD_INTERRUPT_ON_OPPONENT_SPELL, String.valueOf(frena));
    }
    void hastaMiTurno(boolean on) {
        var h = motor(); if (h == null || yo == null) return; if (!on) { h.getYieldController().clearActiveYieldAndDispatch(); return; }
        h.applyYieldUpdate(new YieldUpdate.SetMarker(yo, PhaseType.UPKEEP, YieldController.isPriorityAtOrPastMarker(gui.getGameView(), yo, PhaseType.UPKEEP)));
    }
    void pasaSiempre(StackItemView s, boolean on) { var h = motor(); if (h != null && s.getKey() != null) h.setShouldAutoYield(s.getKey(), on, h.getYieldController().isAbilityScope()); }
    void disparo(boolean si) { var h = motor(); StackItemView s = gui == null ? null : gui.disparo(); if (h != null && s != null) h.setTriggerDecision(s.getKey(), si ? forge.player.AutoYieldStore.TriggerDecision.ACCEPT : forge.player.AutoYieldStore.TriggerDecision.DECLINE, h.getYieldController().isAbilityScope()); }
    void olvida() {
        var h = motor(); if (h == null) return; var y = h.getYieldController(); List<String> l = new ArrayList<>(), d = new ArrayList<>(); y.getAutoYields().forEach(l::add); y.getAutoTriggers().forEach(e -> d.add(e.getKey()));
        for (String k : l) y.setShouldAutoYield(k, false, y.isAbilityScope()); for (String k : d) y.setTriggerDecision(k, forge.player.AutoYieldStore.TriggerDecision.ASK, y.isAbilityScope());
    }
    boolean conectado() { return ia || System.currentTimeMillis() - visto < 40_000; }

    /** Pregunta del motor que espera respuesta del navegador. */
    static final class Pregunta {
        final String id = Long.toHexString(ThreadLocalRandom.current().nextLong()); final Map<String, Object> datos = new LinkedHashMap<>(); final CompletableFuture<Object> r = new CompletableFuture<>();
        List<?> opciones = List.of();
        Pregunta(String tipo, String titulo) { datos.put("id", id); datos.put("tipo", tipo); datos.put("titulo", titulo); }
    }
    record Aviso(long n, String texto, List<Object> cartas) { }

    static final class Gui extends AbstractGuiGame {
        final Asiento a; volatile String mensaje = "", b1 = "", b2 = ""; volatile boolean on1, on2, cerrada; volatile CardView sobre;
        final Deque<Pregunta> preguntas = new ConcurrentLinkedDeque<>(); final Deque<Aviso> avisos = new ConcurrentLinkedDeque<>(); private static long serie;
        Gui(Asiento a) { this.a = a; setNetGame(); }
        private void cambio() { Mesa.cambio(); }
        private volatile Object entradaMsg;
        /** Petición del motor que espera a este jugador, o null si no le toca. */
        Object entrada() {
            if (!(getGameController() instanceof forge.player.PlayerControllerHuman h)) return null; var i = h.getInputQueue().getInput();
            return i == null || i instanceof forge.gamemodes.match.input.InputLockUI ? null : i;
        }
        /** Qué clase de decisión espera el motor, para que la mesa ponga nombres claros a los botones. */
        String tipo() {
            Object i = entrada(); if (i == null || i != entradaMsg) return ""; String n = i.getClass().getSimpleName();
            return n.startsWith("InputPassPriority") ? "prioridad" : n.startsWith("InputAttack") ? "ataque" : n.startsWith("InputBlock") ? "bloqueo" : n.startsWith("InputPayMana") ? "pago" : n.startsWith("InputSelectTargets") ? "objetivo" : n.equals("InputConfirm") ? "confirma" : n.contains("Mulligan") ? "mulligan" : "elige";
        }
        /** La habilidad disparada opcional por la que se le está preguntando, o null. */
        StackItemView disparo() { if (!tipo().equals("confirma") || a.yo == null) return null; StackItemView s = getGameView().peekStack(); return s != null && s.isOptionalTrigger() && a.yo.equals(s.getActivatingPlayer()) && s.getKey() != null ? s : null; }
        volatile Map<String, Integer> vidasAntes; private boolean eraMio;
        private void cambiaTurno() {
            var v = getGameView(); if (a == null || a.yo == null || v == null || v.getPlayerTurn() == null) return; boolean mio = v.getPlayerTurn().equals(a.yo);
            if (eraMio && !mio) { Map<String, Integer> m = new LinkedHashMap<>(); for (PlayerView p : v.getPlayers()) m.put(String.valueOf(p.getId()), p.getLife()); vidasAntes = m; } eraMio = mio;
        }
        boolean vigente() { Object i = entrada(); return i == entradaMsg; }
        /** Identifica lo que hay en pantalla: un clic tardío no puede contestar a la petición siguiente. */
        int turnoEntrada() { Object i = entrada(); return i == null || i != entradaMsg ? 0 : System.identityHashCode(i); }

        // ---- preguntas ----
        Object ask(Pregunta p, Object porDefecto) {
            if (cerrada || a == null) return porDefecto;
            preguntas.add(p); cambio();
            try { Object o = p.r.get(); return o == null ? porDefecto : o; }
            catch (InterruptedException | ExecutionException | CancellationException e) { return porDefecto; }
            finally { preguntas.remove(p); cambio(); }
        }
        void cerrar() { cerrada = true; for (Pregunta p : preguntas) p.r.complete(null); }

        private Map<String, Object> opcion(Object o, String texto) {
            Map<String, Object> m = new LinkedHashMap<>();
            CardView c = o instanceof CardView cv ? cv : o instanceof SpellAbilityView sv ? null : o instanceof StackItemView si ? si.getSourceCard() : o instanceof PaperCard pc ? CardView.getCardForUi(pc) : null;
            m.put("t", texto); if (o instanceof PlayerView pv) m.put("p", pv.getId());
            if (c != null) m.put("c", o instanceof PaperCard ? Vista.papel(c) : Vista.carta(c, this)); return m;
        }
        private static String corto(String s) { return s == null ? "" : traduce(s.trim()); }
        /** Frases que el motor trae solo en inglés. */
        static String traduce(String s) {
            int z = s.indexOf(": If a commander is in a graveyard or in exile"); if (z > 0) { var c = Mesa.db == null ? null : Mesa.db.find(s.substring(0, z)); return "¿Devuelves a " + (c == null || c.nameEs.isEmpty() ? s.substring(0, z) : c.nameEs) + " a la zona de mando?"; }
            if (s.startsWith("Attack declaration invalid")) return "Ese ataque no vale. Seguramente alguna de tus criaturas está obligada a atacar, o a atacar a otro jugador. Prueba con «Atacar con todo».";
            s = s.replace("(Haz clic en el retrato)", "Toca su nombre.").replaceAll("\\b(atacar|bloquear) a(?=\\p{Lu})", "$1 a ");
            if (!s.startsWith("You have multiple legendary")) return s; String q = "\n\nElige cuál se queda en la mesa. Las demás van al cementerio.";
            var m = java.util.regex.Pattern.compile("named \"([^\"]+)\"").matcher(s); if (!m.find()) return "Tienes varios permanentes legendarios con el mismo nombre." + q;
            var k = Mesa.db == null ? null : Mesa.db.find(m.group(1)); return "Tienes más de un permanente legendario llamado " + (k == null || k.nameEs.isEmpty() ? m.group(1) : k.nameEs) + "." + q;
        }
        <T> List<T> elegir(String titulo, String extra, int min, int max, List<T> ops, List<T> sel, boolean orden, FSerializableFunction<T, String> d, CardView ref) { return elegir(titulo, extra, min, max, ops, sel, orden, d, ref, null); }
        <T> List<T> elegir(String titulo, String extra, int min, int max, List<T> ops, List<T> sel, boolean orden, FSerializableFunction<T, String> d, CardView ref, DelayedReveal todo) {
            Pregunta p = new Pregunta(orden ? "orden" : "lista", corto(titulo)); p.opciones = ops;
            List<Object> l = new ArrayList<>(); for (T o : ops) l.add(opcion(o, corto(d != null ? d.apply(o) : String.valueOf(o))));
            p.datos.put("extra", corto(extra)); p.datos.put("min", min); p.datos.put("max", max); p.datos.put("opciones", l); if (ref != null) p.datos.put("carta", Vista.carta(ref, this));
            // Al buscar o mirar una zona se ven todas las cartas, no solo las elegibles
            if (todo != null) { List<Object> v = new ArrayList<>(); for (CardView c : todo.getCards()) if (!ops.contains(c)) v.add(Vista.carta(c, this)); if (!v.isEmpty()) p.datos.put("ver", v); }
            List<Integer> s = new ArrayList<>(); if (sel != null) for (T t : sel) { int i = ops.indexOf(t); if (i >= 0) s.add(i); } p.datos.put("sel", s);
            List<T> def = new ArrayList<>(ops.subList(0, Math.max(0, Math.min(min, ops.size()))));
            Object r = ask(p, null); if (r == null) return def;
            List<T> out = new ArrayList<>(); Set<Integer> usados = new HashSet<>();
            for (Object x : Json.arr(r)) { int i = Json.num(x, -1); if (i >= 0 && i < ops.size() && usados.add(i)) out.add(ops.get(i)); }
            return out.size() < min || out.size() > max ? def : out;
        }
        public <T> List<T> getChoices(String m, int min, int max, List<T> ch, List<T> sel, FSerializableFunction<T, String> d) {
            if (ch == null || ch.isEmpty()) return new ArrayList<>();
            if (min < 0 || max < 0) { List<Object> l = new ArrayList<>(); for (T o : ch) l.add(opcion(o, corto(d != null ? d.apply(o) : String.valueOf(o)))); avisa(corto(m), l); return new ArrayList<>(ch); }
            return elegir(m, "", min, Math.min(max, ch.size()), ch, sel, false, d, null);
        }
        public <T> OrderResult<T> order(String t, String top, int rMin, int rMax, List<T> src, List<T> dst, CardView ref, boolean side, boolean rem) {
            List<T> all = new ArrayList<>(); if (src != null) all.addAll(src); List<T> pre = dst == null ? new ArrayList<>() : new ArrayList<>(dst); all.addAll(pre);
            int n = all.size(); if (n == 0) return new OrderResult<>(all, false);
            int min = rMax < 0 ? 0 : Math.max(0, n - rMax), max = rMin < 0 ? n : Math.max(min, Math.min(n, n - rMin));
            if (min == n && n == 1) return new OrderResult<>(all, false);
            return new OrderResult<>(elegir(t, top, min, max, all, min == n ? all : pre, true, null, ref), false);
        }
        void avisa(String t, List<Object> cartas) { if (t == null || t.isBlank() || t.startsWith("La IA no puede jugar")) return; String x = traduce(t); synchronized (Gui.class) { avisos.add(new Aviso(++serie, x, cartas)); while (avisos.size() > 12) avisos.poll(); } cambio(); }

        public boolean showConfirmDialog(String m, String t, String si, String no, boolean d) { return botones(m, t, List.of(si, no), d ? 0 : 1, null) == 0; }
        public int showOptionDialog(String m, String t, FSkinProp i, List<String> o, int d) { return botones(m, t, o, d, null); }
        public boolean confirm(CardView c, String q, boolean d, List<String> o) { return botones(q, "", o == null || o.size() < 2 ? List.of("Sí", "No") : o, d ? 0 : 1, c) == 0; }
        private int botones(String m, String t, List<String> o, int d, CardView c) {
            Pregunta p = new Pregunta("botones", corto(m)); p.datos.put("extra", corto(t)); p.datos.put("botones", o); p.datos.put("sel", d); if (c != null) p.datos.put("carta", Vista.carta(c, this));
            int r = Json.num(ask(p, (long) d), d); return r >= 0 && r < o.size() ? r : d;
        }
        public String showInputDialog(String m, String t, FSkinProp i, String v, List<String> o, boolean num) {
            if (o != null && !o.isEmpty()) { List<String> r = elegir(m, t, 1, 1, o, null, false, null, null); return r.get(0); }
            Pregunta p = new Pregunta("texto", corto(m)); p.datos.put("extra", corto(t)); p.datos.put("valor", v == null ? "" : v); p.datos.put("numero", num);
            String r = Json.str(ask(p, v == null ? "" : v)); return num && !r.matches("-?\\d{1,9}") ? null : r;
        }
        @SuppressWarnings("unchecked")
        private Map<Object, Integer> repartir(String t, CardView fuente, List<Object> a, Map<Object, Integer> tope, Map<Object, Integer> inicial, int total, boolean uno, boolean toqueMortal) {
            Pregunta p = new Pregunta("reparto", t); List<Object> l = new ArrayList<>();
            for (Object o : a) { Map<String, Object> m = opcion(o, String.valueOf(o)); m.put("max", tope == null ? total : Math.min(total, tope.getOrDefault(o, total))); m.put("ini", inicial.getOrDefault(o, 0)); if (o instanceof CardView c) m.put("letal", letal(c, toqueMortal)); l.add(m); }
            p.datos.put("opciones", l); p.datos.put("total", total); p.datos.put("min", uno ? 1 : 0); if (fuente != null) p.datos.put("carta", Vista.carta(fuente, this));
            Object r = ask(p, null); if (r == null) return inicial;
            Map<Object, Integer> out = new LinkedHashMap<>(); int s = 0; List<Object> v = Json.arr(r);
            for (int i = 0; i < a.size(); i++) { int n = Math.max(0, i < v.size() ? Json.num(v.get(i), 0) : 0); if (uno && n < 1 || tope != null && n > tope.getOrDefault(a.get(i), total)) return inicial; out.put(a.get(i), n); s += n; }
            return s == total ? out : inicial;
        }
        private static int letal(CardView c, boolean toqueMortal) {
            if (c.getCurrentState().isPlaneswalker()) try { return Integer.parseInt(c.getCurrentState().getLoyalty()); } catch (NumberFormatException e) { return 0; }
            int n = Math.max(0, c.getLethalDamage()); return toqueMortal ? Math.min(1, n) : n;
        }
        public Map<CardView, Integer> assignCombatDamage(CardView at, List<CardView> bl, int dmg, GameEntityView def, boolean over, boolean skip) {
            Map<CardView, Integer> res = new HashMap<>(); if (dmg <= 0) return res;
            if (!over && !bl.isEmpty() && !at.getCurrentState().hasDeathtouch() && bl.get(0).getLethalDamage() >= dmg) { res.put(bl.get(0), dmg); return res; }
            boolean dt = at.getCurrentState().hasDeathtouch(), divide = over && at.getCurrentState().hasDivideDamage(), arrolla = at.getCurrentState().hasTrample();
            List<Object> l = new ArrayList<>(bl); Object D = def != null && (arrolla || divide) || bl.isEmpty() ? "Defensor: " + (def == null ? "" : def.getName()) : null; if (D != null) l.add(D);
            Map<Object, Integer> ini = new LinkedHashMap<>(); int left = dmg;
            for (CardView b : bl) { int n = Math.min(left, letal(b, dt)); ini.put(b, n); left -= n; }
            if (left > 0) ini.merge(D != null ? D : bl.get(bl.size() - 1), left, Integer::sum);
            Map<Object, Integer> r = ini;
            while (l.size() > 1) {
                r = repartir("Reparte " + dmg + " de daño de " + at.getName(), at, l, null, ini, dmg, false, dt); if (D == null || divide || cerrada || r.getOrDefault(D, 0) == 0) break;
                boolean ok = true; for (CardView b : bl) if (r.getOrDefault(b, 0) < letal(b, dt)) ok = false; // 702.19b
                if (ok || r == ini) break; avisa("Antes de pasar daño al defensor hay que asignar daño letal a cada bloqueadora.", List.of());
            }
            r.forEach((k, n) -> { if (n > 0) res.put(k instanceof CardView c ? c : null, n); }); return res;
        }
        public Map<Object, Integer> assignGenericAmount(CardView f, Map<Object, Integer> tg, int amount, boolean uno, String label) {
            if (amount <= 0) return new HashMap<>(); List<Object> l = new ArrayList<>(tg.keySet()); Map<Object, Integer> ini = new LinkedHashMap<>(); int left = amount;
            for (Object o : l) { int n = uno ? 1 : 0; ini.put(o, n); left -= n; }
            for (Object o : l) { int n = Math.min(left, tg.get(o) - ini.get(o)); if (n > 0) { ini.merge(o, n, Integer::sum); left -= n; } }
            return l.size() == 1 ? ini : repartir("Reparte " + amount + " de " + label, f, l, tg, ini, amount, uno, false);
        }
        private static String coste(forge.game.cost.Cost c) {
            List<String> l = new ArrayList<>(); boolean mas = c.getCostParts().size() > 1;
            for (forge.game.cost.CostPart p : c.getCostParts()) {
                String cl = p.getClass().getSimpleName(), n = p.getAmount(), q = p.getTypeDescription(); if (cl.equals("CostPartMana")) { String k = p.toString(); if (!(k.equals("{0}") && mas)) l.add(k); continue; } if (cl.equals("CostPayLife")) { l.add("pagar " + n + (n.equals("1") ? " vida" : " vidas")); continue; }
                if (cl.equals("CostTap")) { l.add("girarla"); continue; }
                String v = switch (cl) { case "CostExile", "CostExileFromHand", "CostExileFromGrave" -> "exiliar"; case "CostDiscard" -> "descartar"; case "CostSacrifice" -> "sacrificar"; case "CostTapType" -> "girar"; case "CostReturn" -> "devolver a la mano"; case "CostReveal" -> "revelar"; default -> null; };
                if (v == null) { l.add(p.toString()); continue; } String t = q != null && !q.isEmpty() ? q : p.getType() == null ? "" : p.getType();
                String[][] tr = {{"White", "blanca"}, {"Blue", "azul"}, {"Black", "negra"}, {"Red", "roja"}, {"Green", "verde"}}; String es = null; for (String[] x : tr) if (t.matches("(?i)(another )?(Card\\." + x[0] + "(\\+Other)?|" + x[0] + " card)")) es = "carta " + x[1];
                if (es == null) es = switch (t) { case "Creature" -> "criatura"; case "Land" -> "tierra"; case "Artifact" -> "artefacto"; case "Card" -> "carta"; case "CARDNAME" -> "esta carta"; default -> t; }; l.add(es.equals("esta carta") ? v + " " + es : v + " " + (n.equals("1") && !es.equals(t) ? es.equals("artefacto") ? "un" : "una" : n) + " " + es);
            }
            return String.join(", ", l);
        }
        /** Con varias formas de jugar lo mismo, el texto no basta para distinguirlas: se añade el coste de cada una. */
        private FSerializableFunction<SpellAbilityView, String> conCoste(List<SpellAbilityView> l) {
            Map<SpellAbilityView, String> m = new HashMap<>();
            if (l.size() > 1) try {
                var f = forge.player.PlayerControllerHuman.class.getDeclaredField("spellViewCache"); f.setAccessible(true); Map<?, ?> c = (Map<?, ?>) f.get(getGameController());
                for (SpellAbilityView v : l) if (c != null && c.get(v) instanceof SpellAbility sa && !sa.isLandAbility() && sa.getPayCosts() != null) { String k = coste(sa.getPayCosts()); if (!k.isEmpty()) m.put(v, k); }
            } catch (ReflectiveOperationException | RuntimeException e) { System.err.println("Sin costes: " + e); }
            return v -> v + (m.containsKey(v) && !String.valueOf(v).contains(m.get(v)) ? "\nCoste: " + m.get(v) : "");
        }
        public SpellAbilityView getAbilityToPlay(CardView h, List<SpellAbilityView> ab, ITriggerEvent e) {
            if (ab.isEmpty()) return null;
            // Sin clic es el motor quien pone algo en la pila (disparadas, copias, efectos que lanzan): no se filtra, o se perdería
            if (e == null) { if (ab.size() == 1) return ab.get(0); List<SpellAbilityView> r = elegir("Elige cómo jugar " + h.getName(), "", 0, 1, ab, null, false, conCoste(ab), h); return r.isEmpty() ? null : r.get(0); }
            if (ab.size() == 1 && !ab.get(0).promptIfOnlyPossibleAbility()) return ab.get(0).canPlay() ? ab.get(0) : null;
            List<SpellAbilityView> ok = ab.stream().filter(SpellAbilityView::canPlay).collect(java.util.stream.Collectors.toList()); if (ok.isEmpty()) return null;
            List<SpellAbilityView> r = elegir("¿Qué quieres hacer con " + h.getName() + "?", "", 0, 1, ok, null, false, conCoste(ok), h); return r.isEmpty() ? null : r.get(0);
        }
        public GameEntityView chooseSingleEntityForEffect(String t, List<? extends GameEntityView> o, DelayedReveal d, boolean opt) {
            if (o == null || o.isEmpty()) return null; if (o.size() == 1 && !opt) return o.get(0);
            List<GameEntityView> l = new ArrayList<>(o), r = elegir(t, "", opt ? 0 : 1, 1, l, null, false, null, null, d); return r.isEmpty() ? null : r.get(0);
        }
        public List<GameEntityView> chooseEntitiesForEffect(String t, List<? extends GameEntityView> o, int min, int max, DelayedReveal d) { return o == null || o.isEmpty() ? new ArrayList<>() : elegir(t, "", Math.max(0, min), Math.min(max, o.size()), new ArrayList<GameEntityView>(o), null, false, null, null, d); }
        public List<CardView> manipulateCardList(String t, Iterable<CardView> cards, Iterable<CardView> mov, boolean top, boolean bottom, boolean any) {
            List<CardView> m = new ArrayList<>(), resto = new ArrayList<>(), fondo = new ArrayList<>(); for (CardView c : mov) m.add(c); for (CardView c : cards) if (!m.contains(c)) resto.add(c);
            if (bottom) fondo = top ? elegir(t, "Elige las que van al fondo", 0, m.size(), m, null, true, null, null) : new ArrayList<>(m);
            m.removeAll(fondo); if (m.size() > 1) m = elegir(t, "Ordena las que se quedan arriba", m.size(), m.size(), m, m, true, null, null);
            List<CardView> out = new ArrayList<>(m); out.addAll(resto); out.addAll(fondo); return out;
        }
        public List<PaperCard> sideboard(CardPool s, CardPool m, String t) { return null; }

        // ---- lo que el motor va contando ----
        public void showPromptMessage(PlayerView p, String m, CardView c) { entradaMsg = entrada(); mensaje = traduce(m == null ? "" : m); sobre = c; cambio(); }
        public void showPromptMessageNoCancel(PlayerView p, String m) { mensaje = m; cambio(); }
        public void updateButtons(PlayerView p, String l1, String l2, boolean e1, boolean e2, boolean f) { b1 = l1; b2 = l2; on1 = e1; on2 = e2; cambio();
            // Primer mulligan gratis: no hay nada que devolver, así que no se pregunta
            if (e1 && !e2 && entrada() instanceof forge.gamemodes.match.input.InputLondonMulligan i && i.getSelectedCards().isEmpty()) a.manos.execute(() -> { if (entrada() == i) getGameController().selectButtonOk(); });
        }
        public void setSelection(Selection s) { super.setSelection(s); cambio(); }
        public void message(String m, String t) { avisa(m, List.of()); }
        public void showErrorDialog(String m, String t) { avisa(m, List.of()); }
        public void flashIncorrectAction() { avisa("Ahora no se puede. Lo que brilla en dorado es lo que puedes usar.", List.of()); }
        public void notifyStackAddition(forge.game.event.GameEventSpellAbilityCast e) { cambio(); }
        public void updatePhase(boolean s) { cambio(); } public void updateTurn(PlayerView p) { cambiaTurno(); cambio(); } public void updateStack() { cambio(); } public void showCombat() { cambio(); }
        public void updateZones(Iterable<forge.player.PlayerZoneUpdate> z) { cambio(); } public void updateCards(Iterable<CardView> c) { cambio(); } public void refreshField() { cambio(); }
        public void updateLives(Iterable<PlayerView> l) { cambio(); } public void updateManaPool(Iterable<PlayerView> l) { cambio(); } public void updatePlayerControl() { cambio(); }
        protected void updateCurrentPlayer(PlayerView p) { cambio(); }
        public boolean isUiSetToSkipPhase(PlayerView turno, PhaseType f) { return a == null || !(turno.equals(a.yo) ? a.paradasMias : a.paradasRival).contains(f); }
        public void openView(TrackableCollection<PlayerView> mios) { if (a != null && mios != null) for (PlayerView p : mios) a.yo = p; cambio(); }
        public void finishGame() { cerrar(); Mesa.fin(); }
        public void alertUser() { } public void setPanelSelection(CardView c) { } public void setCard(CardView c) { } public void setPlayerAvatar(LobbyPlayer p, IHasIcon i) { }
    }
}
