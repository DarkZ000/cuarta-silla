package cuartasilla;

import java.util.*;

/** Lector y escritor JSON mínimo, para no depender de librerías externas. */
final class Json {
    private final String s; private int i;
    private Json(String s) { this.s = s; }

    static Object parse(String t) {
        Json j = new Json(t); Object v = j.value(); j.ws();
        if (j.i != t.length()) throw j.err();
        return v;
    }
    @SuppressWarnings("unchecked") static Map<String, Object> obj(Object o) { return o instanceof Map ? (Map<String, Object>) o : Map.of(); }
    @SuppressWarnings("unchecked") static List<Object> arr(Object o) { return o instanceof List ? (List<Object>) o : List.of(); }
    static String str(Object o) { return o == null ? "" : String.valueOf(o); }
    static int num(Object o, int d) { return o instanceof Number n ? n.intValue() : d; }
    static List<String> strings(Object o) { List<String> r = new ArrayList<>(); for (Object x : arr(o)) r.add(str(x)); return r; }

    private IllegalArgumentException err() { return new IllegalArgumentException("JSON no válido en la posición " + i); }
    private void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
    private Object value() {
        ws(); if (i >= s.length()) throw err();
        char c = s.charAt(i);
        if (c == '{') {
            Map<String, Object> m = new LinkedHashMap<>(); i++; ws();
            if (peek('}')) return m;
            do { ws(); String k = string(); ws(); need(':'); m.put(k, value()); ws(); } while (peek(','));
            need('}'); return m;
        }
        if (c == '[') {
            List<Object> l = new ArrayList<>(); i++; ws();
            if (peek(']')) return l;
            do { l.add(value()); ws(); } while (peek(','));
            need(']'); return l;
        }
        if (c == '"') return string();
        if (s.startsWith("true", i)) { i += 4; return true; }
        if (s.startsWith("false", i)) { i += 5; return false; }
        if (s.startsWith("null", i)) { i += 4; return null; }
        int st = i; while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
        if (st == i) throw err();
        double d = Double.parseDouble(s.substring(st, i));
        if (d == Math.rint(d) && Math.abs(d) < 9e15) return (long) d;
        return d;
    }
    private boolean peek(char c) { if (i < s.length() && s.charAt(i) == c) { i++; return true; } return false; }
    private void need(char c) { if (!peek(c)) throw err(); }
    private String string() {
        need('"'); StringBuilder b = new StringBuilder();
        while (true) {
            if (i >= s.length()) throw err();
            char c = s.charAt(i++);
            if (c == '"') return b.toString();
            if (c != '\\') { b.append(c); continue; }
            char e = s.charAt(i++);
            switch (e) {
                case 'n' -> b.append('\n'); case 't' -> b.append('\t'); case 'r' -> b.append('\r');
                case 'b' -> b.append('\b'); case 'f' -> b.append('\f');
                case 'u' -> { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                default -> b.append(e);
            }
        }
    }

    static String write(Object o) { StringBuilder b = new StringBuilder(); write(o, b); return b.toString(); }
    private static void write(Object o, StringBuilder b) {
        if (o == null || o instanceof Number || o instanceof Boolean) b.append(o);
        else if (o instanceof Map<?, ?> m) {
            b.append('{'); boolean f = true;
            for (var e : m.entrySet()) { if (!f) b.append(','); f = false; write(String.valueOf(e.getKey()), b); b.append(':'); write(e.getValue(), b); }
            b.append('}');
        } else if (o instanceof Collection<?> c) {
            b.append('['); boolean f = true;
            for (Object x : c) { if (!f) b.append(','); f = false; write(x, b); }
            b.append(']');
        } else {
            b.append('"');
            for (char c : o.toString().toCharArray()) switch (c) {
                case '"' -> b.append("\\\""); case '\\' -> b.append("\\\\"); case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r"); case '\t' -> b.append("\\t"); case '<' -> b.append("\\u003c");
                default -> { if (c < 32 || c == 0x2028 || c == 0x2029) b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
            }
            b.append('"');
        }
    }
}
