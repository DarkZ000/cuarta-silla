package cuartasilla;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;
import java.util.stream.*;
import java.util.zip.*;

/** Base de cartas construida con los datos de la propia instalación de Forge: lo que aparece aquí se puede jugar. */
final class CardDb {
    final List<Card> cards = new ArrayList<>();
    final Map<String, Card> index = new HashMap<>();
    /** Combos de dos cartas que Forge usa para estimar el bracket. */
    final List<String[]> combos = new ArrayList<>();
    private final Map<String, Card> variants = new HashMap<>();
    final List<String> forgeBanned = new ArrayList<>();
    private static final Pattern EDITION_LINE = Pattern.compile("^(\\S+) ([A-Z]) ([^@$|{]+?)\\s*(?:[@$|{].*)?$");
    private static final Pattern FLAVOR = Pattern.compile("\"flavorName\": *\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final Set<String> NOT_PLAYABLE = Set.of("Vanguard", "Scheme", "Plane", "Phenomenon", "Conspiracy", "Dungeon", "Attraction", "Contraption", "Stickers", "Hero_Card");

    static String key(String s) {
        String n = Normalizer.normalize(s.replace("Æ", "Ae").replace("æ", "ae").replace("ø", "o").replace("Ø", "O").replace("ß", "ss"), Normalizer.Form.NFD);
        StringBuilder b = new StringBuilder(n.length());
        for (int i = 0; i < n.length(); i++) { char c = Character.toLowerCase(n.charAt(i)); if (Character.isLetterOrDigit(c)) b.append(c); }
        return b.toString();
    }

    static CardDb load(Path res) throws IOException {
        CardDb db = new CardDb();
        Path dir = res.resolve("cardsfolder"), zip = dir.resolve("cardsfolder.zip");
        if (Files.isRegularFile(zip)) {
            try (ZipFile z = new ZipFile(zip.toFile(), StandardCharsets.UTF_8)) {
                for (ZipEntry e : (Iterable<ZipEntry>) z.stream().map(x -> (ZipEntry) x)::iterator)
                    if (e.getName().endsWith(".txt") && !e.getName().contains("rebalanced/"))
                        try (InputStream in = z.getInputStream(e)) { db.add(new String(Comun.todo(in), StandardCharsets.UTF_8)); }
            }
        } else {
            List<Path> files;
            try (Stream<Path> w = Files.walk(dir.toRealPath())) { files = w.filter(p -> p.toString().endsWith(".txt") && !p.toString().contains("rebalanced")).collect(java.util.stream.Collectors.toList()); }
            for (Path p : files) db.add(Comun.texto(p));
        }
        if (db.cards.isEmpty()) throw new IOException("la carpeta de Forge no contiene cartas.");
        for (Card c : db.cards) db.index.put(key(c.name), c);
        for (Card c : db.cards) db.index.putIfAbsent(key(c.front), c);
        for (Card c : db.cards) if (c.faces.size() > 1) db.index.putIfAbsent(key(String.join("", c.faces)), c);
        db.variants.forEach(db.index::putIfAbsent);
        db.editions(res.resolve("editions"));
        db.spanish(res.resolve("languages/cardnames-es-ES.txt"));
        for (Card c : db.cards) for (String f : c.faces) db.index.putIfAbsent(key(f), c);
        for (Card c : db.cards) {
            c.nameKey = key(c.name); c.nameKeyEs = key(c.nameEs);
            c.haystack = plain(c.name + "\n" + c.nameEs + "\n" + c.type + "\n" + c.typeEs + "\n" + c.text + "\n" + c.textEs);
        }
        db.cards.sort(Comparator.comparing(c -> c.name));
        Path fmt = res.resolve("formats/Casual/Commander.txt");
        if (Files.exists(fmt)) for (String l : Files.readAllLines(fmt))
            if (l.startsWith("Banned:")) for (String n : l.substring(7).split(";")) if (!n.isBlank()) db.forgeBanned.add(n.trim());
        Path cb = res.resolve("lists/commander-bracket-combos.txt");
        if (Files.exists(cb)) for (String l : Files.readAllLines(cb)) {
            String[] a = l.split("\\s*\\|\\s*"); if (a.length != 3 || l.startsWith("#")) continue;
            Card x = db.find(a[1]), y = db.find(a[2]); if (x != null && y != null) db.combos.add(new String[]{x.name, y.name});
        }
        return db;
    }

    static String plain(String s) { return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replace('’', '\''); }

    private void add(String script) {
        Card c = new Card();
        List<String> types = new ArrayList<>(), costs = new ArrayList<>(), pts = new ArrayList<>(), texts = new ArrayList<>();
        String name = null, cost = "", type = "", pt = "", oracle = "";
        int colors = 0; boolean first = true, allColors = false;
        List<int[]> faceBits = new ArrayList<>();
        for (String line : (script.replace("\r", "") + "\nALTERNATE\n").split("\n")) {
            boolean end = line.equals("ALTERNATE") || line.startsWith("SPECIALIZE:");
            if (end) {
                if (name == null) continue;
                int mana = Card.mask(cost.replaceAll("no cost", ""));
                int col = colors | mana;
                c.faces.add(name); types.add(type); costs.add(cost); pts.add(pt); texts.add(oracle);
                int id = allColors ? 31 : col | identity(oracle);
                if (c.faces.size() <= 2 || !c.layout.equals("Specialize")) faceBits.add(new int[]{col, id, cmc(cost)});
                name = null; cost = type = pt = oracle = ""; colors = 0; allColors = false; first = false;
                continue;
            }
            int p = line.indexOf(':'); if (p < 0) continue;
            String k = line.substring(0, p), v = line.substring(p + 1).trim();
            switch (k) {
                case "Name" -> name = v;
                case "ManaCost" -> cost = v.equals("no cost") ? "" : v;
                case "Types" -> type = v;
                case "PT" -> pt = v;
                case "Loyalty" -> pt = v;
                case "Oracle" -> oracle = v.replace("\\n", "\n");
                case "Colors" -> { for (String x : v.toLowerCase().split(",")) colors |= switch (x.trim()) { case "white" -> 1; case "blue" -> 2; case "black" -> 4; case "red" -> 8; case "green" -> 16; case "all" -> 31; default -> 0; }; }
                case "Variant" -> { int f = v.indexOf("FlavorName:"); if (f >= 0) variants.put(key(v.substring(f + 11)), c); }
                case "AlternateMode" -> c.layout = v;
                case "S" -> { if (v.contains("CharacteristicDefining$ True") && v.contains("SetColor$ All")) allColors = true; }
                case "K" -> { if (first) keyword(c, v); }
                case "DeckRule" -> {
                    if (v.startsWith("Size:") && v.contains("Unlimited")) c.noMaxSize = true;
                    if (v.contains("AllowedAdditionalColor$")) c.extraColor = true;
                    Matcher m = Pattern.compile("Exempt\\$ ([^|]+)").matcher(v);
                    if (m.find()) for (String e : m.group(1).trim().split(",")) c.exempt.add(e.trim());
                }
                default -> { }
            }
        }
        if (c.faces.isEmpty()) return;
        for (String t : types.get(0).split(" ")) if (NOT_PLAYABLE.contains(t)) return;
        boolean split = c.layout.equals("Split");
        c.front = c.faces.get(0);
        c.name = split && c.faces.size() > 1 ? c.faces.get(0) + " // " + c.faces.get(1) : c.front;
        if (c.layout.equals("Specialize")) { types = types.subList(0, 1); costs = costs.subList(0, 1); pts = pts.subList(0, 1); texts = texts.subList(0, 1); }
        c.type = String.join(" // ", types); c.cost = costs.stream().filter(x -> !x.isEmpty()).collect(Collectors.joining(" // "));
        c.pt = pts.stream().filter(x -> !x.isEmpty()).collect(Collectors.joining(" // "));
        c.text = String.join("\n——\n", texts).replace("CARDNAME", c.front);
        c.colors = split && faceBits.size() > 1 ? faceBits.get(0)[0] | faceBits.get(1)[0] : faceBits.get(0)[0];
        c.cmc = split && faceBits.size() > 1 ? faceBits.get(0)[2] + faceBits.get(1)[2] : faceBits.get(0)[2];
        for (int i = 0; i < Math.min(2, faceBits.size()); i++) c.ci |= faceBits.get(i)[1];
        if (c.basic()) c.limit = 9999;
        String t = " " + types.get(0) + " ";
        boolean legend = t.contains(" Legendary ");
        c.background = t.contains(" Background ");
        c.doctor = legend && t.contains(" Time Lord ") && t.contains(" Doctor ");
        c.canCommand = texts.get(0).contains("can be your commander") || c.background
                || legend && (t.contains(" Creature ") || t.contains(" Vehicle ") || t.contains(" Spacecraft ") && !pts.get(0).isEmpty());
        cards.add(c);
    }

    private static void keyword(Card c, String v) {
        if (v.startsWith("A deck can have any number of cards named")) c.limit = 9999;
        else if (v.startsWith("DeckLimit:")) { try { c.limit = Integer.parseInt(v.split(":")[1]); } catch (Exception ignored) { } }
        else if (v.equals("Partner")) c.partner = true;
        else if (v.startsWith("Partner with:")) c.partnerWith = v.split(":")[1];
        else if (v.startsWith("Partner:")) c.partnerType = v.substring(8);
        else if (v.equals("Choose a Background")) c.choosesBackground = true;
        else if (v.equals("Doctor's companion")) c.companion = true;
    }

    /** Símbolos de maná del texto, sin contar el recordatorio entre paréntesis (salvo que sea el único texto). */
    static int identity(String o) {
        int m = 0; boolean rem = false, sym = false;
        for (int i = 0; i < o.length(); i++) {
            char c = o.charAt(i);
            if (c == '(') rem = i > 0; else if (c == ')') rem = false; else if (c == '{') sym = true; else if (c == '}') sym = false;
            else if (sym && !rem) { int x = "WUBRG".indexOf(c); if (x >= 0) m |= 1 << x; }
        }
        return m;
    }
    static int cmc(String cost) {
        int n = 0;
        for (String t : cost.split(" ")) {
            if (t.isEmpty() || t.equals("X")) continue;
            if (t.matches("\\d+")) n += Integer.parseInt(t); else if (t.matches(".*2.*")) n += 2; else n += 1;
        }
        return n;
    }

    private void editions(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) return;
        record Ed(String date, int rank, String type, String code, String name, List<String> lines) { }
        List<Ed> eds = new ArrayList<>(); List<Path> files;
        try (Stream<Path> l = Files.list(dir)) { files = l.filter(p -> p.toString().endsWith(".txt")).collect(java.util.stream.Collectors.toList()); }
        for (Path p : files) {
            List<String> ls = Files.readAllLines(p);
            Map<String, String> m = new HashMap<>();
            for (String l : ls) { if (l.startsWith("[") && !l.equals("[metadata]")) break; int e = l.indexOf('='); if (e > 0) m.putIfAbsent(l.substring(0, e), l.substring(e + 1).trim()); }
            String type = m.getOrDefault("Type", "Other");
            int rank; rank = switch (type) { case "Expansion", "Core", "Commander", "Draft", "Multiplayer", "Starter" -> 3; case "Duel_Deck", "Boxed_Set", "Other", "Collector_Edition" -> 2; case "Promo", "Reprint", "Funny" -> 1; default -> 0; };
            // Las ediciones aún sin publicar casi nunca tienen imagen
            if (m.getOrDefault("Date", "0").compareTo(java.time.LocalDate.now().toString()) > 0) rank = 0;
            eds.add(new Ed(m.getOrDefault("Date", "0"), rank, type, m.getOrDefault("ScryfallCode", m.getOrDefault("Code", "")), m.getOrDefault("Name", ""), ls));
        }
        eds.sort(Comparator.comparingInt(Ed::rank).thenComparing(Ed::date));
        Map<String, String> aliases = new LinkedHashMap<>();
        for (Ed e : eds) {
            String section = "";
            Set<Card> done = new HashSet<>();
            for (String l : e.lines) {
                if (l.startsWith("[")) { section = l.toLowerCase(); continue; }
                if (section.equals("[tokens]") || section.isEmpty() || section.equals("[metadata]")) continue;
                Matcher m = EDITION_LINE.matcher(l); if (!m.matches()) continue;
                Card c = index.get(key(m.group(3))); if (c == null) continue;
                Matcher f = FLAVOR.matcher(l); if (f.find()) aliases.put(key(f.group(1)), c.name);
                boolean acorn = e.code.equals("MBC") && m.group(1).matches("6[1-9]|70");
                if (!e.type.equals("Online") && !acorn && (!e.type.equals("Funny") || section.equals("[eternal]"))) c.paper = true;
                if (done.add(c) && !e.code.isEmpty() && m.group(1).matches("[A-Za-z0-9★†-]+")) { c.set = e.code.toLowerCase(); c.num = m.group(1); c.setName = e.name; }
            }
        }
        aliases.forEach((k, v) -> index.putIfAbsent(k, index.get(key(v))));
    }

    private void spanish(Path p) throws IOException {
        if (!Files.exists(p)) return;
        Map<String, String[]> es = new HashMap<>();
        for (String l : Files.readAllLines(p)) { String[] a = l.split("\\|", 4); if (a.length == 4) es.put(a[0], a); }
        for (Card c : cards) {
            List<String> n = new ArrayList<>(), t = new ArrayList<>(), x = new ArrayList<>();
            for (String f : c.faces) { String[] a = es.get(f); if (a != null) { n.add(a[1]); t.add(a[2]); x.add(a[3].replace("\\n", "\n")); } }
            if (n.isEmpty() || n.size() != c.faces.size()) continue;
            c.nameEs = c.layout.equals("Split") ? String.join(" // ", n) : n.get(0);
            c.typeEs = String.join(" // ", t); c.textEs = String.join("\n——\n", x);
        }
        for (Card c : cards) if (!c.nameEs.isEmpty()) index.putIfAbsent(key(c.nameEs), c);
    }

    java.util.function.Function<String, String> porEdicion() { Map<String, String> m = new HashMap<>(); for (Card c : cards) m.put(c.set + "/" + c.num.toLowerCase(Locale.ROOT), c.name); return m::get; }

    Card find(String name) {
        Card c = index.get(key(name));
        if (c == null && name.contains("/")) c = index.get(key(name.split("/")[0]));
        return c;
    }

    /** Sugerencia para un nombre que no se reconoce (erratas). */
    Card near(String name) {
        String k = key(name); if (k.length() < 4) return null;
        int best = Math.max(1, k.length() / 6) + 1; Card r = null;
        for (Card c : cards) for (String o : new String[]{c.nameKey, c.nameKeyEs}) {
            if (o.isEmpty() || Math.abs(o.length() - k.length()) >= best) continue;
            int d = distance(k, o, best); if (d < best) { best = d; r = c; }
        }
        return r;
    }
    private static int distance(String a, String b, int max) {
        int[] p = new int[b.length() + 1], q = new int[b.length() + 1];
        for (int j = 0; j < p.length; j++) p[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            q[0] = i; int low = i;
            for (int j = 1; j <= b.length(); j++) { q[j] = Math.min(Math.min(q[j - 1], p[j]) + 1, p[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1)); low = Math.min(low, q[j]); }
            if (low >= max) return max; int[] t = p; p = q; q = t;
        }
        return p[b.length()];
    }

    List<Card> search(Map<String, String> q, Set<String> banned, int limit) {
        String text = q.getOrDefault("q", "").trim(), tk = key(text);
        String[] words = plain(text).split("\\s+");
        String type = q.getOrDefault("type", ""), ci = q.get("ci"), cmc = q.getOrDefault("cmc", ""), rules = plain(q.getOrDefault("rules", "").trim());
        boolean cmd = "1".equals(q.get("commander"));
        int mask = ci == null ? 31 : Card.mask(ci);
        List<Card> r = new ArrayList<>(); Map<Card, Integer> score = new IdentityHashMap<>();
        for (Card c : cards) {
            if (!c.paper || banned.contains(c.nameKey) || (c.ci & ~mask) != 0 || cmd && !c.canCommand) continue;
            if (!type.isEmpty() && !c.is(type)) continue;
            if (!cmc.isEmpty() && (cmc.endsWith("+") ? c.cmc < Integer.parseInt(cmc.replace("+", "")) : c.cmc != Integer.parseInt(cmc))) continue;
            if (!rules.isEmpty() && !c.haystack.contains(rules)) continue;
            int s = 0;
            if (!text.isEmpty()) {
                if (c.nameKey.equals(tk) || c.nameKeyEs.equals(tk)) s = 5;
                else if (!tk.isEmpty() && (c.nameKey.startsWith(tk) || c.nameKeyEs.startsWith(tk))) s = 4;
                else if (!tk.isEmpty() && (c.nameKey.contains(tk) || c.nameKeyEs.contains(tk))) s = 3;
                else { boolean all = true; for (String w : words) if (!c.haystack.contains(w)) { all = false; break; } if (all) s = 1; }
                if (s == 0) continue;
            }
            score.put(c, s); r.add(c);
        }
        r.sort(Comparator.comparingInt((Card c) -> -score.get(c)).thenComparing(c -> c.name));
        return r.size() > limit ? r.subList(0, limit) : r;
    }
}
