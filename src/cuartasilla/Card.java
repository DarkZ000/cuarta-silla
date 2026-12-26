package cuartasilla;

import java.util.*;

/** Una carta, leída del guion con el que Forge aplica sus reglas. */
final class Card {
    String name = "", front = "", cost = "", type = "", pt = "", text = "", nameEs = "", typeEs = "", textEs = "";
    String layout = "", set = "", num = "", setName = "";
    int cmc, colors, ci, limit = 1;
    boolean paper, canCommand, partner, background, choosesBackground, doctor, companion, noMaxSize;
    String partnerWith = "", partnerType = "";
    List<String> exempt = new ArrayList<>(); // cartas que este comandante permite fuera de su identidad
    boolean extraColor;
    List<String> faces = new ArrayList<>();
    String haystack = "", nameKey = "", nameKeyEs = "";

    boolean is(String t) { return (" " + type.replace("//", " ") + " ").contains(" " + t + " "); }
    /** Tipo de la cara principal: es el que cuenta para agrupar. */
    boolean frontIs(String t) { return (" " + type.split(" // ")[0] + " ").contains(" " + t + " "); }
    boolean basic() { return frontIs("Basic") && frontIs("Land"); }
    int power() { try { return Integer.parseInt(pt.split("/")[0]); } catch (Exception e) { return -1; } }

    String group() {
        for (String t : List.of("Land", "Creature", "Planeswalker", "Battle", "Instant", "Sorcery", "Artifact", "Enchantment"))
            if (frontIs(t)) return t;
        return "Other";
    }

    static String letters(int mask) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 5; i++) if ((mask & (1 << i)) != 0) b.append("WUBRG".charAt(i));
        return b.toString();
    }
    static int mask(String s) { int m = 0; for (char c : s.toCharArray()) { int i = "WUBRG".indexOf(c); if (i >= 0) m |= 1 << i; } return m; }

    Map<String, Object> json(boolean full) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name); m.put("es", nameEs); m.put("cost", cost); m.put("type", type); m.put("pt", pt);
        m.put("cmc", cmc); m.put("ci", letters(ci)); m.put("colors", letters(colors)); m.put("group", group());
        m.put("commander", canCommand); m.put("set", set); m.put("num", num); m.put("limit", limit); m.put("basic", basic());
        if (full) { m.put("text", text); m.put("textEs", textEs); m.put("typeEs", typeEs); m.put("setName", setName); m.put("double", layout.matches("DoubleFaced|Modal|Meld")); }
        return m;
    }
}
