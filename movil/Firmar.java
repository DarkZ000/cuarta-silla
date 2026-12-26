import com.android.apksig.*;
import java.io.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;

/** Alinea, firma y comprueba el APK. Uso: Firmar <entrada> <firma.p12> <salida> */
public class Firmar {
    public static void main(String[] a) throws Exception {
        KeyStore k = KeyStore.getInstance("PKCS12"); char[] c = "cuartasilla".toCharArray(); try (InputStream in = new FileInputStream(a[1])) { k.load(in, c); }
        File alineado = File.createTempFile("alineado", ".apk"); alinea(new File(a[0]), alineado);
        ApkSigner.SignerConfig f = new ApkSigner.SignerConfig.Builder("cuartasilla", (PrivateKey) k.getKey("cuartasilla", c), List.of((X509Certificate) k.getCertificate("cuartasilla"))).build();
        new ApkSigner.Builder(List.of(f)).setInputApk(alineado).setOutputApk(new File(a[2])).setMinSdkVersion(26).setV1SigningEnabled(true).setV2SigningEnabled(true).setV3SigningEnabled(true).build().sign(); alineado.delete();
        ApkVerifier.Result r = new ApkVerifier.Builder(new File(a[2])).setMinCheckedPlatformVersion(26).build().verify(); if (!r.isVerified()) throw new Exception("Firma no válida: " + r.getErrors()); System.out.println("Firmado y verificado (v2 " + r.isVerifiedUsingV2Scheme() + ", v3 " + r.isVerifiedUsingV3Scheme() + "): " + a[2]);
    }
    /** resources.arsc tiene que ir sin comprimir y alineado a 4 bytes (lo exige Android 11 y posteriores). */
    static void alinea(File de, File a) throws IOException {
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(de); CuentaBytes o = new CuentaBytes(new BufferedOutputStream(new FileOutputStream(a))); java.util.zip.ZipOutputStream s = new java.util.zip.ZipOutputStream(o)) {
            for (var it = z.entries(); it.hasMoreElements(); ) {
                var e = it.nextElement(); byte[] b = z.getInputStream(e).readAllBytes(); var n = new java.util.zip.ZipEntry(e.getName()); n.setTime(315619200000L);
                if (e.getName().equals("resources.arsc") || e.getName().endsWith(".woff2") || e.getName().endsWith(".png")) {
                    var crc = new java.util.zip.CRC32(); crc.update(b); n.setMethod(java.util.zip.ZipEntry.STORED); n.setSize(b.length); n.setCompressedSize(b.length); n.setCrc(crc.getValue());
                    s.flush(); long pos = o.n + 30 + e.getName().getBytes("UTF-8").length; int f = (int) ((4 - pos % 4) % 4); if (f > 0) n.setExtra(relleno(f));
                } else n.setMethod(java.util.zip.ZipEntry.DEFLATED);
                s.putNextEntry(n); s.write(b); s.closeEntry();
            }
        }
    }
    static byte[] relleno(int f) { while (f < 4) f += 4; byte[] x = new byte[f]; x[0] = 0x35; x[1] = (byte) 0xd9; x[2] = (byte) (f - 4); return x; }
    static class CuentaBytes extends FilterOutputStream { long n; CuentaBytes(OutputStream o) { super(o); } public void write(int b) throws IOException { out.write(b); n++; } public void write(byte[] b, int i, int l) throws IOException { out.write(b, i, l); n += l; } }
}
