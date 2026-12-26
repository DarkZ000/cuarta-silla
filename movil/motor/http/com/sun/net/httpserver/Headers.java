package com.sun.net.httpserver;

import java.util.*;

/** Cabeceras HTTP sin distinguir mayúsculas. */
public class Headers {
    final Map<String, List<String>> m = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    public String getFirst(String k) { List<String> l = m.get(k); return l == null || l.isEmpty() ? null : l.get(0); }
    public void set(String k, String v) { m.put(k, new ArrayList<>(Collections.singletonList(v))); }
    public void add(String k, String v) { List<String> l = m.get(k); if (l == null) set(k, v); else l.add(v); }
    public boolean containsKey(Object k) { return m.containsKey(String.valueOf(k)); }
}
