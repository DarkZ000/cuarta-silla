package cuartasilla;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Convierte los datos de Forge en el fichero de cartas que lleva la app del móvil. Uso: Exportar <res de Forge> <destino> */
public final class Exportar {
    static void pon(Map<String, Object> m, String k, Object v) { if (v != null && !"".equals(v) && !Integer.valueOf(0).equals(v) && !Boolean.FALSE.equals(v)) m.put(k, v); }
    static int bits(boolean... b) { int n = 0; for (int i = 0; i < b.length; i++) if (b[i]) n |= 1 << i; return n; }
    public static void main(String[] a) throws Exception {
        CardDb db = CardDb.load(Path.of(a[0])); List<String> eds = new ArrayList<>(); List<Object> cs = new ArrayList<>(); Map<Card, Integer> pos = new IdentityHashMap<>();
        for (Card c : db.cards) {
            pos.put(c, cs.size()); Map<String, Object> m = new LinkedHashMap<>(); pon(m, "n", c.name); if (!c.front.equals(c.name)) m.put("f", c.front); pon(m, "c", c.cost); pon(m, "t", c.type); pon(m, "p", c.pt); pon(m, "x", c.text);
            pon(m, "ne", c.nameEs); pon(m, "te", c.typeEs); pon(m, "xe", c.textEs); pon(m, "s", c.set); pon(m, "u", c.num); if (!c.setName.isEmpty()) { int i = eds.indexOf(c.setName); if (i < 0) { i = eds.size(); eds.add(c.setName); } m.put("e", i); }
            pon(m, "m", c.cmc); pon(m, "k", c.colors); pon(m, "i", c.ci); if (c.limit != 1) m.put("l", c.limit); pon(m, "d", c.layout.matches("DoubleFaced|Modal|Meld"));
            pon(m, "b", bits(c.paper, c.canCommand, c.partner, c.background, c.choosesBackground, c.doctor, c.companion, c.noMaxSize, c.extraColor)); pon(m, "pw", c.partnerWith); pon(m, "pt", c.partnerType); if (!c.exempt.isEmpty()) m.put("ex", c.exempt); cs.add(m);
        }
        // El índice se reconstruye en el móvil con los nombres; aquí solo van las entradas que no salgan de ahí
        Map<String, Card> d = new HashMap<>(); for (Card c : db.cards) d.put(c.nameKey, c); for (Card c : db.cards) if (!c.nameKeyEs.isEmpty()) d.putIfAbsent(c.nameKeyEs, c);
        Map<String, Object> otros = new TreeMap<>(); db.index.forEach((k, v) -> { if (v != null && d.get(k) != v && pos.containsKey(v)) otros.put(k, pos.get(v)); });
        Map<String, Object> r = new LinkedHashMap<>(); r.put("ediciones", eds); r.put("cartas", cs); r.put("otros", otros); List<Object> co = new ArrayList<>(); for (String[] x : db.combos) co.add(List.of(x[0], x[1])); r.put("combos", co); r.put("baneadas", db.forgeBanned);
        Files.write(Path.of(a[1]), Json.write(r).getBytes(StandardCharsets.UTF_8)); System.out.println(cs.size() + " cartas, " + otros.size() + " nombres alternativos");
    }
}
