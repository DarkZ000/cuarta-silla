package cuartasilla;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Abre el paquete de Forge (.tar.bz2) sin ayuda del sistema: Java no trae ninguno de los dos formatos y el «tar» de
 * algunos Windows no sabe abrir bzip2.
 */
final class Paquete {
    private Paquete() { }

    /** Descomprime en una carpeta que ya existe. No deja escribir fuera de ella. */
    static void abre(InputStream bz2, Path a) throws IOException {
        Path raiz = a.toAbsolutePath().normalize(); byte[] h = new byte[512], b = new byte[1 << 16]; String largo = null; boolean algo = false;
        try (InputStream in = new BufferedInputStream(new Bz2(bz2), 1 << 16)) {
            while (true) {
                int l = in.readNBytes(h, 0, 512); if (l == 0 && algo) break; if (l < 512) throw new EOFException("El paquete está incompleto."); boolean vacio = true; for (byte x : h) if (x != 0) { vacio = false; break; } if (vacio) break;
                int suma = 0; for (int i = 0; i < 512; i++) suma += i >= 148 && i < 156 ? 32 : h[i] & 255; if (suma != numero(h, 148, 8)) throw new IOException("El paquete está dañado."); algo = true;
                long n = numero(h, 124, 12); char t = (char) (h[156] & 255); String nombre = texto(h, 0, 100);
                if (t == 'L' || t == 'x') { // el nombre del siguiente no cabía en su sitio
                    if (n > 1 << 20) throw new IOException("El paquete está dañado."); byte[] d = entero(in, (int) n); salta(in, (512 - n % 512) % 512); if (t == 'L') largo = texto(d, 0, d.length); else { String p = pax(d); if (p != null) largo = p; } continue;
                }
                if (largo != null) nombre = largo; else if (texto(h, 257, 5).equals("ustar") && h[262] == 0 && h[345] != 0) nombre = texto(h, 345, 155) + "/" + nombre; largo = null;
                Path p; try { p = raiz.resolve(nombre).normalize(); } catch (InvalidPathException e) { salta(in, (n + 511) / 512 * 512); continue; /* un nombre que este sistema no admite: mejor sin ese fichero que sin Forge */ } if (!p.startsWith(raiz)) throw new IOException("El paquete intenta escribir fuera de su carpeta.");
                if (t == '5') Files.createDirectories(p);
                else if (t == '0' || t == 0 || t == '7') { Files.createDirectories(p.getParent()); long q = n; try (OutputStream o = Files.newOutputStream(p)) { while (q > 0) { int c = in.read(b, 0, (int) Math.min(b.length, q)); if (c < 0) throw new EOFException("El paquete está incompleto."); o.write(b, 0, c); q -= c; } } n %= 512; salta(in, (512 - n) % 512); continue; }
                salta(in, (n + 511) / 512 * 512); // enlaces y demás: Forge no los necesita
            }
            // Leer hasta el final comprueba también la última parte
            while (in.read(b) > 0) { }
        }
    }
    private static String texto(byte[] b, int i, int n) { int f = i; while (f < i + n && b[f] != 0) f++; return new String(b, i, f - i, StandardCharsets.UTF_8); }
    private static long numero(byte[] b, int i, int n) throws IOException {
        if ((b[i] & 128) != 0) { long v = b[i] & 127; for (int j = 1; j < n; j++) v = v << 8 | b[i + j] & 255; if (v < 0) throw new IOException("El paquete está dañado."); return v; }
        String s = texto(b, i, n).trim(); try { return s.isEmpty() ? 0 : Long.parseLong(s, 8); } catch (NumberFormatException e) { throw new IOException("El paquete está dañado."); }
    }
    private static byte[] entero(InputStream in, int n) throws IOException { byte[] d = in.readNBytes(n); if (d.length < n) throw new EOFException("El paquete está incompleto."); return d; }
    private static void salta(InputStream in, long n) throws IOException { in.skipNBytes(n); }
    /** Registros «longitud clave=valor». Solo interesa el nombre. */
    private static String pax(byte[] d) throws IOException {
        String r = null; try { for (int i = 0; i < d.length; ) { int e = i; while (d[e] != ' ') e++; int n = Integer.parseInt(new String(d, i, e - i, StandardCharsets.US_ASCII)); if (n <= e - i) throw new IOException("El paquete está dañado."); String s = new String(d, e + 1, i + n - e - 2, StandardCharsets.UTF_8); if (s.startsWith("path=")) r = s.substring(5); i += n; } }
        catch (RuntimeException e) { throw new IOException("El paquete está dañado."); } return r;
    }

    /** Lector de bzip2. */
    static final class Bz2 extends InputStream {
        private static final int[] CRC = new int[256]; static { for (int i = 0; i < 256; i++) { int c = i << 24; for (int j = 0; j < 8; j++) c = c < 0 ? c << 1 ^ 0x04c11db7 : c << 1; CRC[i] = c; } }
        private final InputStream in; private final byte[] buf = new byte[1 << 16]; private int pos, fin; private long bits; private int hay;
        private int[] tt; private int max, quedan, sig, repite, igual, ultimo = -1, crc, esperado, total; private boolean acabado;
        Bz2(InputStream in) throws IOException { this.in = in; if (!cabecera()) throw malo(); }
        private static IOException malo() { return new IOException("La descarga está dañada. Vuelve a intentarlo."); }
        private int octeto() throws IOException { if (pos == fin) { fin = in.read(buf); pos = 0; if (fin <= 0) { fin = 0; return -1; } } return buf[pos++] & 255; }
        private int lee(int n) throws IOException { while (hay < n) { int b = octeto(); if (b < 0) throw new EOFException("La descarga está incompleta. Vuelve a intentarlo."); bits = bits << 8 | b; hay += 8; } hay -= n; return (int) (bits >>> hay & (1L << n) - 1); }
        private boolean cabecera() throws IOException { hay -= hay % 8; int a = hay > 0 ? lee(8) : octeto(); if (a < 0) return false; if (a != 'B' || lee(8) != 'Z' || lee(8) != 'h') throw malo(); int k = lee(8) - '0'; if (k < 1 || k > 9) throw malo(); if (max != k * 100_000) { max = k * 100_000; tt = new int[max]; } total = 0; return true; }

        private boolean bloque() throws IOException {
            while (true) {
                int a = lee(24), b = lee(24); if (a == 0x177245 && b == 0x385090) { int c = lee(16) << 16 | lee(16); if (c != total) throw malo(); if (!cabecera()) return false; continue; }
                if (a != 0x314159 || b != 0x265359) throw malo(); break;
            }
            esperado = lee(16) << 16 | lee(16); if (lee(1) != 0) throw malo(); int orig = lee(24);
            byte[] sim = new byte[256]; int ns = 0, zonas = lee(16); for (int i = 0; i < 16; i++) if ((zonas >> 15 - i & 1) != 0) { int z = lee(16); for (int j = 0; j < 16; j++) if ((z >> 15 - j & 1) != 0) sim[ns++] = (byte) (i * 16 + j); } if (ns == 0) throw malo();
            int alfa = ns + 2, nt = lee(3), nsel = lee(15); if (nt < 2 || nt > 6 || nsel < 1) throw malo(); byte[] sel = new byte[nsel], mtf = {0, 1, 2, 3, 4, 5};
            for (int i = 0; i < nsel; i++) { int j = 0; while (lee(1) != 0) if (++j >= nt) throw malo(); byte v = mtf[j]; System.arraycopy(mtf, 0, mtf, 1, j); mtf[0] = sel[i] = v; }
            int[][] lim = new int[nt][22], base = new int[nt][22], perm = new int[nt][alfa];
            for (int t = 0; t < nt; t++) {
                int[] l = new int[alfa], cu = new int[22]; int v = lee(5); for (int i = 0; i < alfa; i++) { while (true) { if (v < 1 || v > 20) throw malo(); if (lee(1) == 0) break; v += lee(1) == 0 ? 1 : -1; } l[i] = v; cu[v]++; }
                int p = 0; for (int n = 1; n <= 20; n++) for (int i = 0; i < alfa; i++) if (l[i] == n) perm[t][p++] = i;
                int cod = 0, ix = 0; for (int n = 1; n <= 20; n++) { base[t][n] = ix - cod; cod += cu[n]; ix += cu[n]; lim[t][n] = cod - 1; cod <<= 1; }
            }
            int[] cuenta = new int[256]; byte[] s = Arrays.copyOf(sim, 256); int n = 0, g = -1, resto = 0, t = 0, racha = 0, peso = 1;
            while (true) {
                if (resto == 0) { if (++g >= nsel) throw malo(); t = sel[g]; resto = 50; } resto--;
                int l = 1, c = lee(1); while (c > lim[t][l]) { if (++l > 20) throw malo(); c = c << 1 | lee(1); } int ix = c + base[t][l]; if (ix < 0 || ix >= alfa) throw malo(); int x = perm[t][ix];
                if (x <= 1) { if (peso > max) throw malo(); racha += peso << x; peso <<= 1; continue; }
                if (racha > 0) { if (racha > max - n) throw malo(); int y = s[0] & 255; cuenta[y] += racha; while (racha-- > 0) tt[n++] = y; } racha = 0; peso = 1;
                if (x == alfa - 1) break; if (n >= max) throw malo(); byte y = s[x - 1]; System.arraycopy(s, 0, s, 1, x - 1); s[0] = y; cuenta[y & 255]++; tt[n++] = y & 255;
            }
            if (orig >= n) throw malo(); int ac = 0; for (int i = 0; i < 256; i++) { int c = cuenta[i]; cuenta[i] = ac; ac += c; } for (int i = 0; i < n; i++) tt[cuenta[tt[i] & 255]++] |= i << 8;
            sig = tt[orig] >>> 8; quedan = n; repite = igual = 0; ultimo = -1; crc = -1; return true;
        }
        private int uno() { int e = tt[sig]; sig = e >>> 8; quedan--; return e & 255; }
        @Override public int read(byte[] b, int o, int n) throws IOException {
            if (n == 0) return 0; int h = 0;
            while (h < n) {
                if (repite > 0) { repite--; }
                else {
                    while (quedan == 0) { if (acabado) return h == 0 ? -1 : h; if (ultimo >= 0) { if (~crc != esperado) throw malo(); total = (total << 1 | total >>> 31) ^ esperado; ultimo = -1; } if (!bloque()) { acabado = true; return h == 0 ? -1 : h; } }
                    int x = uno(); if (x == ultimo) { if (++igual == 4) { if (quedan == 0) throw malo(); repite = uno(); igual = 0; b[o + h++] = (byte) x; crc = crc << 8 ^ CRC[(crc >>> 24 ^ x) & 255]; continue; } } else { ultimo = x; igual = 1; }
                }
                b[o + h++] = (byte) ultimo; crc = crc << 8 ^ CRC[(crc >>> 24 ^ ultimo) & 255];
            }
            return h;
        }
        @Override public int read() throws IOException { byte[] b = new byte[1]; return read(b, 0, 1) < 0 ? -1 : b[0] & 255; }
        @Override public void close() throws IOException { in.close(); }
    }
}
