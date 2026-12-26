package cuartasilla;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Utilidades que comparten el launcher, la mesa y el motor del móvil. Solo usa funciones que existen en Android 8. */
final class Comun {
    static final String UA = "CuartaSilla/0.5 (Commander personal)";
    static int entero(String s) { try { return s == null ? 0 : Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return 0; } }
    static String stem(Path p) { return p.getFileName().toString().replaceAll("\\.dck$", ""); }
    static String texto(Path p) throws IOException { return new String(Files.readAllBytes(p), StandardCharsets.UTF_8); }
    static byte[] todo(InputStream in) throws IOException { return hasta(in, Integer.MAX_VALUE); }
    static byte[] hasta(InputStream in, int max) throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n; while (o.size() < max && (n = in.read(b, 0, Math.min(b.length, max - o.size()))) > 0) o.write(b, 0, n); return o.toByteArray(); }
    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16)); return s.toString(); }
    /** Ajuste del proceso de la mesa: variable de entorno en el ordenador, propiedad en el móvil. */
    static String ajuste(String n) { String s = System.getenv(n); return s != null ? s : System.getProperty(n); }
    static Map<String, String> query(String raw) {
        Map<String, String> m = new HashMap<>(); if (raw == null) return m;
        try { for (String p : raw.split("&")) { int e = p.indexOf('='); if (e > 0) m.put(URLDecoder.decode(p.substring(0, e), "UTF-8"), URLDecoder.decode(p.substring(e + 1), "UTF-8")); } } catch (UnsupportedEncodingException e) { throw new IllegalStateException(e); } return m;
    }
    /** Direcciones IPv4 de este equipo, primero las de redes privadas como Tailscale. */
    static List<Map<String, Object>> direcciones() throws SocketException {
        List<Map<String, Object>> l = new ArrayList<>();
        for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!n.isUp() || n.isLoopback() || n.getName().matches("(docker|br-|veth|virbr|vbox).*")) continue;
            for (InetAddress a : Collections.list(n.getInetAddresses())) if (a instanceof Inet4Address && !a.isLinkLocalAddress()) {
                byte[] x = a.getAddress(); int f = x[0] & 255, s = x[1] & 255;
                boolean vpn = f == 100 && s >= 64 && s < 128 || n.getName().matches("(?i)(tailscale|zt|wg|tun|ham).*") || String.valueOf(n.getDisplayName()).matches("(?i).*(tailscale|zerotier|wireguard|hamachi|radmin).*");
                Map<String, Object> m = new HashMap<>(); m.put("ip", a.getHostAddress()); m.put("kind", vpn ? "vpn" : "lan"); m.put("name", n.getName()); l.add(m);
            }
        }
        l.sort((a, b) -> Boolean.compare(b.get("kind").equals("vpn"), a.get("kind").equals("vpn"))); return l;
    }
    /** IPv4 de red privada: las únicas direcciones que se aceptan de lo que anuncia otra mesa. */
    static boolean privada(String ip) {
        if (!ip.matches("\\d{1,3}(\\.\\d{1,3}){3}")) return false; String[] p = ip.split("\\."); int a = entero(p[0]), b = entero(p[1]); for (String x : p) if (entero(x) > 255) return false;
        return a == 10 || a == 172 && b >= 16 && b < 32 || a == 192 && b == 168 || a == 100 && b >= 64 && b < 128 || a == 25 || a == 26;
    }
    private Comun() { }
}
