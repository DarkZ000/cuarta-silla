package cuartasilla;

import java.util.*;
import java.util.regex.*;

/** Mazo y lectura de listas en los formatos de las webs más usadas. */
final class Deck {
    String name = "Mazo sin nombre", source = "";
    final Map<String, Integer> commander = new LinkedHashMap<>(), main = new LinkedHashMap<>(), side = new LinkedHashMap<>();
    final List<Map<String, Object>> unknown = new ArrayList<>();
    boolean guessed;

    Map<String, Object> json() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name); m.put("source", source); m.put("commander", new ArrayList<>(commander.keySet()));
        m.put("main", main); m.put("side", side); m.put("unknown", unknown); m.put("guessed", guessed);
        return m;
    }
    static Deck of(Map<String, Object> j) {
        Deck d = new Deck();
        d.name = cleanName(Json.str(j.get("name"))); d.source = Json.str(j.get("source")).replaceAll("[\\r\\n]", "");
        for (String s : Json.strings(j.get("commander"))) d.commander.put(oneLine(s), 1);
        Json.obj(j.get("main")).forEach((k, v) -> { int n = Json.num(v, 0); if (n > 0) d.main.put(oneLine(k), Math.min(n, 999)); });
        Json.obj(j.get("side")).forEach((k, v) -> { int n = Json.num(v, 0); if (n > 0) d.side.put(oneLine(k), Math.min(n, 999)); });
        return d;
    }
    private static String oneLine(String s) { return s.replaceAll("[\\r\\n]", " ").trim(); }
    /** Forge separa sus preferencias con «=» y «;» y usa el nombre como fichero: se quitan los caracteres conflictivos. */
    static String cleanName(String s) {
        s = s.replaceAll("[\\\\/:*?\"<>|;=\\p{Cntrl}]", " ").replaceAll("\\s+", " ").trim().replaceAll("^\\.+|\\.+$", "").trim();
        if (s.length() > 80) s = s.substring(0, 80).trim();
        if (s.matches("(?i)(con|prn|aux|nul|com\\d|lpt\\d)")) s = "Mazo " + s;
        return s.isEmpty() ? "Mazo sin nombre" : s;
    }

    private static final Pattern LINE = Pattern.compile("^(?:SB:\\s*)?(\\d+)\\s*[xX]?\\s+(.+)$");
    private static final Pattern XML = Pattern.compile("<Cards\\b[^>]*>");

    private static String section(String l) {
        String s = l.trim().replaceAll("^(//|#+|\\[)\\s*", "").replaceAll("[\\]:]+\\s*$", "").replaceAll("\\s*\\(\\d+\\)\\s*$", "").replaceAll(":$", "").trim().toLowerCase();
        return switch (s) {
            case "commander", "commanders", "comandante", "comandantes", "command zone" -> "c";
            case "deck", "main", "mainboard", "main deck", "maindeck", "mazo", "principal" -> "m";
            case "sideboard", "side", "banquillo" -> "s";
            case "maybeboard", "considering", "maybe", "tokens", "token", "metadata", "about", "stickers", "attractions", "planes", "schemes", "avatar" -> "x";
            // Grupos por tipo (Archidekt, TappedOut, listas copiadas de la web)
            case "creatures", "creature", "instants", "instant", "sorceries", "sorcery", "artifacts", "artifact", "enchantments", "enchantment",
                 "planeswalkers", "planeswalker", "lands", "land", "battles", "battle", "criaturas", "tierras", "instantáneos", "conjuros", "artefactos", "encantamientos" -> "m";
            default -> null;
        };
    }

    static Deck parse(String text, CardDb db) {
        Deck d = new Deck();
        text = text.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n').replace('\u00a0', ' ');
        if (text.contains("<Cards ")) { d.xml(text, db); d.guess(db, List.of()); return d; }
        String sec = "m"; boolean explicit = false;
        List<List<String>> blocks = new ArrayList<>(); blocks.add(new ArrayList<>());
        for (String raw : text.split("\n")) {
            String l = raw.trim();
            if (l.isEmpty()) { if (!blocks.get(blocks.size() - 1).isEmpty()) blocks.add(new ArrayList<>()); continue; }
            Matcher nm = Pattern.compile("^Name(?:=|\\s+)(.+)$").matcher(l);
            if (sec.equals("x") && nm.matches()) { d.name = cleanName(nm.group(1)); continue; }
            Matcher lm = LINE.matcher(l);
            String s = lm.matches() ? null : section(l);
            if (s != null) { sec = s; if (s.equals("c")) explicit = true; if (!blocks.get(blocks.size() - 1).isEmpty()) blocks.add(new ArrayList<>()); continue; }
            if (l.startsWith("//") || l.startsWith("#") || sec.equals("x")) continue;
            boolean cm = false; String where = sec;
            if (l.regionMatches(true, 0, "CMDR:", 0, 5)) { cm = true; l = l.substring(5).trim(); }
            if (l.startsWith("SB:")) where = "s";
            int n = 1; String name = l; Matcher m = LINE.matcher(l);
            if (m.matches()) { n = Integer.parseInt(m.group(1).length() > 3 ? "999" : m.group(1)); name = m.group(2); }
            if (name.matches("(?i).*\\*CMDR\\*.*|.*\\[Commander[^\\]]*\\].*|.*#!?Commander\\b.*")) cm = true;
            if (name.matches("(?i).*\\[(Maybeboard|Considering)[^\\]]*\\].*")) continue;
            if (name.matches("(?i).*\\[Sideboard[^\\]]*\\].*")) where = "s";
            Card c = lookup(name, db);
            if (c == null) { d.miss(n, strip(name), db); continue; }
            if (cm) explicit = true;
            Map<String, Integer> to = cm || where.equals("c") ? d.commander : where.equals("s") ? d.side : d.main;
            if (to == d.commander) to.put(c.name, 1); else to.merge(c.name, n, Integer::sum);
            if (to != d.commander) blocks.get(blocks.size() - 1).add(c.name);
        }
        if (!explicit || d.commander.isEmpty()) d.guess(db, blocks);
        // Algunas webs repiten el comandante dentro del mazo
        for (String c : d.commander.keySet()) d.main.computeIfPresent(c, (k, v) -> v > 1 ? v - 1 : null);
        return d;
    }

    private static Card lookup(String raw, CardDb db) {
        Card c = db.find(raw.trim()); if (c != null) return c;
        return db.find(strip(raw));
    }
    /** Quita edición, número, acabado, etiquetas y categorías: «(CMM) 410 *F* [Ramp] ^Have,#fff^ #tag». */
    static String strip(String s) {
        int bar = s.indexOf('|'); if (bar > 0) s = s.substring(0, bar);
        s = s.replaceAll("\\^[^^]*\\^", " ").replaceAll("\\*[A-Za-z]+\\*", " ").replaceAll("\\s#!?\\S.*$", " ")
             .replaceAll("\\s\\[[^\\]]*\\]", " ").replaceAll("\\s<[^>]*>", " ").replaceAll("\\s+\\([A-Za-z0-9_]{2,7}\\)(\\s+\\S+)?\\s*$", " ").trim();
        return s;
    }

    private void miss(int n, String name, CardDb db) {
        Card near = db.near(name);
        Map<String, Object> u = new LinkedHashMap<>(); u.put("n", n); u.put("name", name); u.put("near", near == null ? null : near.name);
        unknown.add(u);
    }

    private void xml(String t, CardDb db) {
        Matcher m = XML.matcher(t);
        while (m.find()) {
            String e = m.group(); int n = Integer.parseInt(attr(e, "Quantity").replaceAll("\\D", "").isEmpty() ? "1" : attr(e, "Quantity").replaceAll("\\D", ""));
            String name = attr(e, "Name"); boolean s = attr(e, "Sideboard").equalsIgnoreCase("true");
            Card c = lookup(name, db); if (c == null) { miss(n, name, db); continue; }
            (s ? side : main).merge(c.name, n, Integer::sum);
        }
    }
    private static String attr(String e, String a) {
        Matcher m = Pattern.compile("\\b" + a + "=\"([^\"]*)\"").matcher(e);
        return m.find() ? m.group(1).replace("&apos;", "'").replace("&#39;", "'").replace("&quot;", "\"").replace("&amp;", "&") : "";
    }

    /** Si la lista no marca comandante, se prueba con el bloque suelto o el banquillo de 1 o 2 cartas, y se avisa. */
    private void guess(CardDb db, List<List<String>> blocks) {
        if (!commander.isEmpty()) return;
        List<List<String>> tries = new ArrayList<>();
        if (!side.isEmpty()) tries.add(new ArrayList<>(side.keySet()));
        List<List<String>> full = blocks.stream().filter(b -> !b.isEmpty()).collect(java.util.stream.Collectors.toList());
        if (full.size() > 1) { tries.add(full.get(full.size() - 1)); tries.add(full.get(0)); }
        for (List<String> t : tries) if (t.size() <= 2 && Rules.validCommanders(t.stream().map(db::find).collect(java.util.stream.Collectors.toList())) == null) { take(t); return; }
        if (!main.isEmpty()) {
            String f = main.keySet().iterator().next(); Card c = db.find(f);
            int total = main.values().stream().mapToInt(x -> x).sum();
            if (c != null && c.canCommand && !c.background && total >= 95) take(List.of(f));
        }
    }
    private void take(List<String> t) { for (String n : t) { commander.put(n, 1); main.remove(n); side.remove(n); } guessed = true; }

    // ---- Formato .dck de Forge ----
    String toForge() {
        StringBuilder b = new StringBuilder("[metadata]\nName=" + name + "\nDeck Type=Commander\n");
        if (!source.isEmpty()) b.append("Source URL=").append(source).append('\n');
        part(b, "Commander", commander); part(b, "Main", main); part(b, "Sideboard", side);
        return b.toString();
    }
    private static void part(StringBuilder b, String t, Map<String, Integer> m) {
        if (m.isEmpty()) return; b.append('[').append(t).append("]\n"); m.forEach((k, v) -> b.append(v).append(' ').append(k).append('\n'));
    }
    static Deck fromForge(String text, String fallback, CardDb db) {
        Deck d = parse(text, db); if (d.name.equals("Mazo sin nombre")) d.name = fallback;
        Matcher u = Pattern.compile("(?m)^Source URL=(.*)$").matcher(text); if (u.find()) d.source = u.group(1).trim();
        return d;
    }
}
