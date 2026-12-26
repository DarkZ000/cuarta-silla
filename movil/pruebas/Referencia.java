package cuartasilla;
import java.nio.file.*; import java.util.*;
/** Resultados del launcher con los que se compara la app. */
public class Referencia {
    public static void main(String[] a) throws Exception {
        CardDb db = CardDb.load(Path.of(a[0])); Rules r = Rules.load(Json.obj(Json.parse(Files.readString(Path.of(a[1])))), db.forgeBanned); List<Object> out = new ArrayList<>();
        List<Object> casos = Json.arr(Json.parse(Files.readString(Path.of(a[2]))));
        for (Object o : casos) { Map<String, Object> c = Json.obj(o); Object v; switch (Json.str(c.get("op"))) {
            case "mazo" -> { Deck d = Deck.parse(Json.str(c.get("t")), db); Map<String, Object> m = new LinkedHashMap<>(d.json()); m.put("an", r.analyze(d, db)); v = m; }
            case "busca" -> { Map<String, String> q = new HashMap<>(); Json.obj(c.get("q")).forEach((k, x) -> q.put(k, Json.str(x))); v = db.search(q, r.banned, 80).stream().map(x -> x.name).toList(); }
            default -> { Card x = db.find(Json.str(c.get("t"))); v = x == null ? "" : Json.write(x.json(true)); } } out.add(v); }
        Files.writeString(Path.of(a[3]), Json.write(out));
    }
}
