package cuartasilla;

import java.nio.file.Path;
import java.util.*;
import java.util.function.Function;

/** En el móvil las imágenes las baja y guarda la propia app; el motor no se ocupa de ellas. */
final class Imagenes {
    static final class Luego extends Exception { Luego() { super("La imagen todavía no está."); } }
    volatile Function<String, String> nombres = x -> null;
    Imagenes(Path dir) { }
    void adelanta(Collection<Card> cs) { }
    String enlace(Map<String, String> q) throws Luego { return null; }
    byte[] card(Map<String, String> q) throws Luego { return null; }
}
