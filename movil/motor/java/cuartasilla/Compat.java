package cuartasilla;
import java.util.function.Predicate;
/** Funciones de Java que Android no tuvo hasta versiones recientes. */
public final class Compat { public static <T> Predicate<T> not(Predicate<? super T> p) { return x -> !p.test(x); } private Compat() { } }
