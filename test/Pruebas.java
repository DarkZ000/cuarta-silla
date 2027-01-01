package cuartasilla;
import java.nio.file.*; import java.util.*; import java.util.stream.*;
public class Pruebas {
    static int bad = 0;
    static void eq(String n, Object a, Object b) { boolean ok = Objects.equals(a, b); if (!ok) { bad++; System.out.println("FALLO " + n + ": esperaba " + b + ", salió " + a); } else System.out.println("ok    " + n); }
    static int n(Deck d) { return d.main.values().stream().mapToInt(x -> x).sum(); }
    public static void main(String[] a) throws Exception {
        Path res = Path.of(a[0]); long t = System.nanoTime(); CardDb db = CardDb.load(res);
        System.out.println(db.cards.size() + " cartas (" + db.cards.stream().filter(c -> c.paper).count() + " en papel) en " + (System.nanoTime() - t) / 1000000 + " ms; sin imagen: " + db.cards.stream().filter(c -> c.paper && c.set.isEmpty()).count() + "; con español: " + db.cards.stream().filter(c -> c.paper && !c.nameEs.isEmpty()).count());
        Rules r = Rules.load(Json.obj(Json.parse(Files.readString(Path.of("web/reglas.json")))), db.forgeBanned);
        eq("game changers existen", Json.strings(Json.obj(Json.parse(Files.readString(Path.of("web/reglas.json")))).get("gameChangers")).stream().filter(x -> db.find(x) == null).toList(), List.of());
        eq("n game changers", r.gameChangers.size(), 59);
        eq("Griselbrand permitida", r.banned.contains("griselbrand"), false); eq("Black Lotus baneada", r.banned.contains("blacklotus"), true);
        eq("identidad Atraxa", Card.letters(db.find("Atraxa, Praetors' Voice").ci), "WUBG");
        eq("identidad Kenrith", Card.letters(db.find("Kenrith, the Returned King").ci), "WUBRG");
        eq("identidad Bosque", Card.letters(db.find("Forest").ci), "G"); eq("identidad Command Tower", db.find("Command Tower").ci, 0);
        eq("Extort híbrido en recordatorio (Crypt Ghast)", Card.letters(db.find("Crypt Ghast").ci), "B");
        eq("cmc Spectral Procession", db.find("Spectral Procession").cmc, 6); eq("cmc Fire // Ice", db.find("Fire // Ice").cmc, 4); eq("cmc Dismember", db.find("Dismember").cmc, 3);
        eq("español", db.find("Anillo solar").name, "Sol Ring"); eq("sin acentos", db.find("Lim-Dul's Vault").name, "Lim-Dûl's Vault");
        eq("doble cara", db.find("Fable of the Mirror-Breaker // Reflection of Kiki-Jiki").name, "Fable of the Mirror-Breaker");
        eq("barra simple", db.find("Fire/Ice").name, "Fire // Ice"); eq("errata", db.near("Swords to Plowshres").name, "Swords to Plowshares");
        eq("comandante no criatura", db.find("Daretti, Scrap Savant").canCommand, true); eq("Sol Ring no manda", db.find("Sol Ring").canCommand, false);
        eq("partner", Rules.validCommanders(List.of(db.find("Thrasios, Triton Hero"), db.find("Tymna the Weaver"))), null);
        eq("partner with", Rules.validCommanders(List.of(db.find("Pir, Imaginative Rascal"), db.find("Toothy, Imaginary Friend"))), null);
        eq("background", Rules.validCommanders(List.of(db.find("Wilson, Refined Grizzly"), db.find("Raised by Giants"))), null);
        eq("doctor", Rules.validCommanders(List.of(db.find("The Tenth Doctor"), db.find("Rose Tyler"))), null);
        eq("pareja mala", Rules.validCommanders(List.of(db.find("Thrasios, Triton Hero"), db.find("Atraxa, Praetors' Voice"))) != null, true);
        // El paquete de Forge se abre sin el «tar» del sistema, que en algunos Windows no sabe de bzip2
        byte[] paq = Base64.getDecoder().decode("QlpoOTFBWSZTWWmExNoABqF/jOmYAEBAAf+ABAAEpHJEnkAgAAgAgAgwANlsEpEAAAGg0AA2qgAAAAAACqQppoAaAADTJphad5NLU3KFUQZ64EKqt9m9RoGpjpMmVwWEhHchERFAlOFD4TKa7/spRjVsUCDFAIaaNbKCFcFMKOK1WguwtJh58ygnLopE7AyCqSEAc4spIQBYCQB9klm4wCQRHQxXXUExkPVVstB8Li8yH5I9l78WMG1nEfxdyRThQkGmExNo"); Path pd = Files.createTempDirectory("paquete");
        Paquete.abre(new java.io.ByteArrayInputStream(paq), pd); eq("paquete", Files.readString(pd.resolve("res/b.txt")), "aaaaab".repeat(500)); paq[paq.length / 2] ^= 4; String pe = ""; try { Paquete.abre(new java.io.ByteArrayInputStream(paq), pd); } catch (java.io.IOException e) { pe = e.getMessage(); } eq("paquete dañado", pe.contains("dañad"), true);
        // Formatos de importación
        String[][] f = {
          {"Moxfield", "1 Atraxa, Praetors' Voice (2X2) 190 *F*\n1 Sol Ring (CMM) 410\n1 Fire // Ice (MH2) 290\n10 Forest (UNF) 239\n\nSIDEBOARD:\n1 Duress (M21) 96"},
          {"Archidekt", "1x Atraxa, Praetors' Voice (2x2) 190 [Commander{top}]\n1x Sol Ring (cmm) 410 [Ramp] ^Have,#37d67a^\n1x Fire // Ice (mh2) 290 [Removal,Draw]\n10x Forest (unf) 239 [Land]\n1x Duress (m21) 96 [Sideboard]\n1x Opt (xln) 65 [Maybeboard{noDeck}{noPrice},Draw]"},
          {"Arena", "About\nName Prueba\n\nCommander\n1 Atraxa, Praetors' Voice (2X2) 190\n\nDeck\n1 Sol Ring (CMM) 410\n1 Fire // Ice (MH2) 290\n10 Forest (UNF) 239\n\nSideboard\n1 Duress (M21) 96"},
          {"TappedOut", "1x Atraxa, Praetors' Voice *CMDR*\n1x Sol Ring #Ramp\n1x Fire / Ice\n10x Forest\n\nSideboard:\n1x Duress"},
          {"MTGO texto", "1 Sol Ring\n1 Fire/Ice\n10 Forest\n\nCommander\n1 Atraxa, Praetors' Voice\n\nSideboard\n1 Duress"},
          {"Forge", "[metadata]\nName=Prueba\n[Commander]\n1 Atraxa, Praetors' Voice|2X2|1\n[Main]\n1 Sol Ring|CMM\n1 Fire // Ice\n10 Forest|UNF|2\n[Sideboard]\n1 Duress"},
          {"Por tipos", "Commander (1)\n1 Atraxa, Praetors' Voice\nArtifacts (1)\n1 Sol Ring\nInstants (1)\n1 Fire // Ice\nLands (10)\n10 Forest\nSideboard (1)\n1 Duress"},
          {"Windows CRLF", "Commander\r\n1 Atraxa, Praetors\u2019 Voice\r\n\r\nDeck\r\n1 Sol Ring\r\n1 Fire // Ice\r\n10 Forest\r\nSideboard\r\n1 Duress\r\n"},
          {"MTGO xml", "<?xml version=\"1.0\"?><Deck><Cards CatID=\"1\" Quantity=\"1\" Sideboard=\"false\" Name=\"Sol Ring\" /><Cards CatID=\"2\" Quantity=\"1\" Sideboard=\"false\" Name=\"Fire/Ice\" /><Cards CatID=\"2\" Quantity=\"10\" Sideboard=\"false\" Name=\"Forest\" /><Cards CatID=\"3\" Quantity=\"1\" Sideboard=\"true\" Name=\"Atraxa, Praetors&apos; Voice\" /></Deck>"}};
        for (String[] x : f) { Deck d = Deck.parse(x[1], db); boolean xml = x[0].contains("xml") ; 
            if (x[0].equals("Moxfield")) { eq(x[0], n(d) + d.commander.size() + "|" + d.side.keySet() + d.unknown, "13|[Duress][]"); continue; }
            eq(x[0], d.commander.keySet() + "|" + d.main + "|" + d.side.keySet() + d.unknown, "[Atraxa, Praetors' Voice]|{Sol Ring=1, Fire // Ice=1, Forest=10}|" + (xml ? "[]" : "[Duress]") + "[]"); }
        // Mazo de 100 de Moxfield sin marcar comandante: lo propone y avisa
        Deck g = Deck.parse("1 Atraxa, Praetors' Voice (2X2) 190\n1 Sol Ring\n98 Forest\n", db); eq("propone comandante", g.commander.keySet() + "" + g.guessed, "[Atraxa, Praetors' Voice]true"); eq("legal 100", r.analyze(g, db).get("legal"), true);
        // Archidekt por API
        Deck ar = App.archidekt(Json.obj(Json.parse("{\"name\":\"Mi/mazo; =1\",\"categories\":[{\"name\":\"Quizá\",\"includedInDeck\":false}],\"cards\":[{\"quantity\":1,\"categories\":[\"Commander\"],\"card\":{\"oracleCard\":{\"name\":\"Atraxa, Praetors' Voice\"}}},{\"quantity\":3,\"categories\":[],\"card\":{\"oracleCard\":{\"name\":\"Forest\"}}},{\"quantity\":1,\"categories\":[\"Quizá\"],\"card\":{\"oracleCard\":{\"name\":\"Opt\"}}}]}")), db);
        eq("Archidekt API", ar.commander.keySet() + "" + ar.main + ar.name, "[Atraxa, Praetors' Voice]{Forest=3}Mi mazo 1");
        // Ida y vuelta por el formato de Forge
        Deck rt = Deck.fromForge(g.toForge(), "x", db); eq("ida y vuelta .dck", rt.commander + "" + rt.main, g.commander + "" + g.main);
        // Paquete de instalación con los nombres y la estructura de la versión 2.0.16
        Map<String, Object> rel = Json.obj(Json.parse("{\"tag_name\":\"forge-2.0.16\",\"assets\":[{\"name\":\"build.txt\"},{\"name\":\"forge-installer-2.0.16.jar\",\"size\":1},{\"name\":\"forge-installer-2.0.16.tar.bz2\",\"size\":301074823,\"digest\":\"sha256:abc\",\"browser_download_url\":\"https://github.com/Card-Forge/forge/releases/download/forge-2.0.16/forge-installer-2.0.16.tar.bz2\"}]}"));
        eq("elige paquete", Forge.pick(rel).get("file") + "|" + Forge.pick(rel).get("version") + "|" + Forge.pick(rel).get("sha"), "forge-installer-2.0.16.tar.bz2|2.0.16|abc");
        if (a.length > 1) { Path to = Files.createTempDirectory("inst"); Paquete.abre(Files.newInputStream(Path.of(a[1])), to); eq("descomprime", Forge.valid(to), true);
            CardDb z = CardDb.load(to.resolve("res")); eq("lee cardsfolder.zip", z.cards.size(), db.cards.size());
            Forge fo = new Forge(Files.createTempDirectory("casa")); fo.dir = to; eq("versión", fo.version(), "2.0.16");
            eq("sincroniza baneadas", fo.syncBans(r) + "" + fo.syncBans(r), "truefalse"); CardDb z2 = CardDb.load(to.resolve("res")); eq("Forge queda al día", z2.forgeBanned.contains("Griselbrand") + "" + z2.forgeBanned.contains("Black Lotus"), "falsetrue"); }
        // Todos los preconstruidos de Commander que trae Forge deben salir legales
        List<Path> pre; try (Stream<Path> w = Files.walk(res.resolve("quest/commanderprecons"))) { pre = w.filter(p -> p.toString().endsWith(".dck")).toList(); }
        int ok = 0; for (Path p : pre) { Deck d = Deck.fromForge(Files.readString(p), Comun.stem(p), db); Map<String, Object> x = r.analyze(d, db); if (Boolean.TRUE.equals(x.get("legal")) && d.unknown.isEmpty()) ok++; else System.out.println("  precon " + p.getFileName() + " " + x.get("issues") + d.unknown); }
        System.out.println("Preconstruidos legales: " + ok + "/" + pre.size()); System.out.println(bad == 0 ? "TODO BIEN" : bad + " FALLOS"); System.exit(bad);
    }
}
