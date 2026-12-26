package cuartasilla;

import java.util.*;
import java.util.stream.*;

/** Reglas de construcción de Commander y orientación de bracket. */
final class Rules {
    String date = "", origin = "";
    final Set<String> banned = new HashSet<>(), gameChangers = new HashSet<>(), fastMana = new HashSet<>();
    List<String> bannedNames = new ArrayList<>();

    static Rules load(Map<String, Object> j, List<String> forgeBanned) {
        Rules r = new Rules();
        r.date = Json.str(j.get("fecha")); r.origin = Json.str(j.get("origen"));
        List<String> full = Json.strings(j.get("baneadas"));
        if (!full.isEmpty()) r.bannedNames = full;
        else { Set<String> un = Json.strings(j.get("desbaneadas")).stream().map(CardDb::key).collect(Collectors.toSet()); r.bannedNames = forgeBanned.stream().filter(n -> !un.contains(CardDb.key(n))).collect(java.util.stream.Collectors.toList()); }
        for (String n : r.bannedNames) r.banned.add(CardDb.key(n));
        for (String n : Json.strings(j.get("gameChangers"))) r.gameChangers.add(CardDb.key(n.split(" // ")[0]));
        for (String n : Json.strings(j.get("manaRapido"))) r.fastMana.add(CardDb.key(n));
        return r;
    }

    /** Devuelve null si la pareja (o el comandante único) es válida, o el motivo. */
    static String validCommanders(List<Card> c) {
        if (c.isEmpty()) return "Falta elegir comandante.";
        if (c.stream().anyMatch(java.util.Objects::isNull)) return "No reconozco ese comandante.";
        if (c.size() > 2) return "Un mazo puede tener como mucho dos comandantes.";
        for (Card x : c) if (!x.canCommand) return x.name + " no puede ser comandante.";
        Card a = c.get(0);
        if (c.size() == 1) return a.background ? a.name + " es un Trasfondo: necesita un comandante que lo permita." : null;
        Card b = c.get(1);
        boolean ok = a.partner && b.partner || a.name.equals(b.partnerWith) && b.name.equals(a.partnerWith)
                || !a.partnerType.isEmpty() && a.partnerType.equals(b.partnerType)
                || a.choosesBackground && b.background || b.choosesBackground && a.background
                || a.doctor && b.companion || b.doctor && a.companion;
        return ok ? null : a.name + " y " + b.name + " no pueden ser comandantes a la vez.";
    }

    static boolean matches(Card c, String filter) {
        for (String p : filter.split("\\.")) {
            boolean ok = switch (p) {
                case "Permanent" -> !c.frontIs("Instant") && !c.frontIs("Sorcery");
                default -> p.startsWith("cmcGE") ? c.cmc >= Integer.parseInt(p.substring(5)) : p.startsWith("powerGE") ? c.power() >= Integer.parseInt(p.substring(7)) : c.frontIs(p);
            };
            if (!ok) return false;
        }
        return true;
    }

    Map<String, Object> analyze(Deck d, CardDb db) {
        List<Map<String, Object>> issues = new ArrayList<>();
        Map<String, Object> cards = new LinkedHashMap<>();
        List<Card> cmd = d.commander.keySet().stream().map(db::find).collect(java.util.stream.Collectors.toList());
        String cp = validCommanders(cmd); if (cp != null) issue(issues, "error", cp, List.of());
        int ci = 0; Set<String> exempt = new HashSet<>(); boolean noMax = false, extra = false;
        for (Card c : cmd) if (c != null) { ci |= c.ci; exempt.addAll(c.exempt); noMax |= c.noMaxSize; extra |= c.extraColor; }
        int total = d.commander.size() + d.main.values().stream().mapToInt(x -> x).sum();
        if (total < 100) issue(issues, "error", (total == 99 ? "Falta 1 carta" : "Faltan " + (100 - total) + " cartas") + " para llegar a 100.", List.of());
        else if (total > 100 && !noMax) issue(issues, "error", (total == 101 ? "Sobra 1 carta" : "Sobran " + (total - 100) + " cartas") + ": el mazo tiene " + total + ".", List.of());
        List<String> dup = new ArrayList<>(), off = new ArrayList<>(), ban = new ArrayList<>(), digital = new ArrayList<>(), missing = new ArrayList<>(), gc = new ArrayList<>(), fast = new ArrayList<>();
        Map<String, Integer> all = new LinkedHashMap<>(); d.commander.forEach((k, v) -> all.merge(k, v, Integer::sum)); d.main.forEach((k, v) -> all.merge(k, v, Integer::sum));
        int lands = 0, spells = 0, cmcSum = 0; int[] curve = new int[8]; Map<String, Integer> pips = new LinkedHashMap<>(), src = new LinkedHashMap<>(), groups = new LinkedHashMap<>();
        for (char x : "WUBRG".toCharArray()) { pips.put("" + x, 0); src.put("" + x, 0); }
        for (var e : all.entrySet()) {
            Card c = db.find(e.getKey()); int n = e.getValue();
            if (c == null) { missing.add(e.getKey()); continue; }
            Map<String, Object> cj = c.json(false); String fk = CardDb.key(c.front);
            boolean isGc = gameChangers.contains(fk); cj.put("gc", isGc); cards.put(c.name, cj);
            if (n > c.limit) dup.add(c.name);
            if (cp == null && (c.ci & ~ci) != 0 && exempt.stream().noneMatch(f -> matches(c, f)) && !(extra && (c.frontIs("Instant") || c.frontIs("Sorcery")))) off.add(c.name);
            if (banned.contains(c.nameKey) || banned.contains(fk)) ban.add(c.name); else if (!c.paper) digital.add(c.name);
            if (isGc) { gc.add(c.name); if (fastMana.contains(fk)) fast.add(c.name); }
            groups.merge(c.group(), n, Integer::sum);
            if (c.frontIs("Land")) lands += n; else { spells += n; cmcSum += c.cmc * n; curve[Math.min(7, c.cmc)] += n; }
            for (char x : c.cost.toCharArray()) if (pips.containsKey("" + x)) pips.merge("" + x, n, Integer::sum);
            for (char x : "WUBRG".toCharArray()) if (produces(c, x)) src.merge("" + x, n, Integer::sum);
        }
        for (String n : d.side.keySet()) { Card c = db.find(n); if (c != null) cards.putIfAbsent(c.name, c.json(false)); }
        issue(issues, "error", "Baneadas en Commander", ban); issue(issues, "error", "Fuera de la identidad de color", off);
        issue(issues, "error", "Más copias de las permitidas", dup); issue(issues, "error", "No están en esta versión de Forge", missing);
        issue(issues, "warn", "Solo digitales, de playtest o de broma: acordadlo en la mesa", digital);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("legal", issues.stream().noneMatch(i -> i.get("level").equals("error"))); r.put("issues", issues); r.put("cards", cards);
        r.put("total", total); r.put("ci", Card.letters(ci)); r.put("lands", lands); r.put("avg", spells == 0 ? 0 : Math.round(cmcSum * 100.0 / spells) / 100.0);
        r.put("curve", Arrays.stream(curve).boxed().collect(java.util.stream.Collectors.toList())); r.put("pips", pips); r.put("sources", src); r.put("groups", groups);
        r.put("gameChangers", gc); r.put("fastMana", fast);
        List<String> combos = db.combos.stream().filter(p -> all.containsKey(p[0]) && all.containsKey(p[1])).map(p -> p[0] + " + " + p[1]).distinct().collect(java.util.stream.Collectors.toList());
        r.put("combos", combos);
        r.put("bracket", combos.isEmpty() && gc.isEmpty() ? "1–2" : combos.isEmpty() && gc.size() <= 3 && fast.isEmpty() ? "3" : gc.size() <= 6 && fast.size() <= 3 ? "4" : "5");
        return r;
    }
    private static boolean produces(Card c, char x) {
        if (c.text.matches("(?s).*[Aa]dd[^.\\n]*(any color|any one color|any type|chosen color|any combination of colors).*")) return true;
        return java.util.regex.Pattern.compile("[Aa]dd[^.\\n]*\\{" + x + "\\}").matcher(c.text).find()
            || c.frontIs("Land") && c.frontIs(switch (x) { case 'W' -> "Plains"; case 'U' -> "Island"; case 'B' -> "Swamp"; case 'R' -> "Mountain"; default -> "Forest"; });
    }
    private static void issue(List<Map<String, Object>> l, String level, String text, List<String> cards) {
        if (cards.isEmpty() && !text.matches("(?s).*[.!]$")) return;
        l.add(Map.of("level", level, "text", text, "cards", cards));
    }
}
