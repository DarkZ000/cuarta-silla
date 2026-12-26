package cuartasilla.movil;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.util.Base64;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import org.json.JSONObject;

/** Busca versiones nuevas en GitHub. Solo acepta las firmadas con la clave del proyecto; además Android exige que el APK lleve la misma firma. */
final class Actualiza {
    interface Fin { void fin(int codigo, String texto); }
    private static final String WEB = "https://github.com/DarkZ000/cuarta-silla/releases", AVISO = "es.cuartasilla.movil.INSTALADO";
    private final Context c; private final File apk; private Fin espera;
    Actualiza(Context c) {
        this.c = c; apk = new File(c.getCacheDir(), "nueva.apk"); IntentFilter f = new IntentFilter(AVISO);
        if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(oye, f, Context.RECEIVER_NOT_EXPORTED); else c.registerReceiver(oye, f);
    }
    void cierra() { c.unregisterReceiver(oye); }

    static int compara(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\."); for (int i = 0; i < Math.max(x.length, y.length); i++) { int d = Integer.compare(i < x.length ? Integer.parseInt(x[i]) : 0, i < y.length ? Integer.parseInt(y[i]) : 0); if (d != 0) return d; } return 0;
    }
    private static byte[] lee(InputStream in) throws IOException { try { java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); byte[] b = new byte[8192]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n); return o.toByteArray(); } finally { in.close(); } }
    static JSONObject comprueba(byte[] json, byte[] firma, byte[] clave) throws Exception {
        Signature s = Signature.getInstance("SHA256withRSA"); s.initVerify(KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.decode(clave, Base64.DEFAULT)))); s.update(json);
        if (!s.verify(Base64.decode(firma, Base64.DEFAULT))) throw new IOException("La actualización no lleva una firma válida. No la he instalado."); JSONObject j = new JSONObject(new String(json, "UTF-8")); if (!j.optString("version").matches("\\d{1,4}(\\.\\d{1,4}){1,3}")) throw new IOException("Aviso de versión ilegible."); return j;
    }
    static String huella(File f) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256"); InputStream in = new FileInputStream(f); try { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) d.update(b, 0, n); } finally { in.close(); }
        StringBuilder s = new StringBuilder(); for (byte x : d.digest()) s.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16)); return s.toString();
    }
    /** Devuelve {} si no hay nada nuevo, o la versión que ha quedado descargada y comprobada. */
    synchronized String busca() throws Exception {
        if (c.getPackageName().endsWith(".pruebas")) return "{}"; // la de pruebas no se cambia por la normal
        String mia = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; Red.Respuesta j = Red.pide(WEB + "/latest/download/version.json", null, null, 20000); if (j.codigo == 404) return "{}"; Red.Respuesta f = Red.pide(WEB + "/latest/download/version.json.sig", null, null, 20000);
        if (j.codigo != 200 || f.codigo != 200) throw new IOException("GitHub ha respondido " + (j.codigo != 200 ? j.codigo : f.codigo) + "."); JSONObject m = comprueba(j.datos, f.datos, lee(c.getAssets().open("web/firma.pub"))); String v = m.getString("version"); if (compara(v, mia) <= 0) { apk.delete(); return "{}"; }
        if (!(apk.isFile() && huella(apk).equals(m.getString("apk")))) {
            HttpURLConnection h = (HttpURLConnection) new URL(WEB + "/download/v" + v + "/CuartaSilla.apk").openConnection(); h.setConnectTimeout(20000); h.setReadTimeout(30000); h.setRequestProperty("User-Agent", Red.UA); File t = new File(apk.getPath() + ".baja");
            try { if (h.getResponseCode() != 200) throw new IOException("GitHub ha respondido " + h.getResponseCode() + "."); InputStream in = h.getInputStream(); OutputStream o = new FileOutputStream(t); try { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n); } finally { o.close(); in.close(); } } finally { h.disconnect(); }
            if (!huella(t).equals(m.getString("apk"))) { t.delete(); throw new IOException("La descarga no coincide con lo publicado. No la he instalado."); } if (!t.renameTo(apk)) throw new IOException("No hay espacio para la actualización.");
        } return new JSONObject().put("version", v).put("notas", m.optString("notas")).toString();
    }

    /** Pide a Android que instale la versión descargada. La primera vez pregunta; después, desde Android 12, puede hacerlo sin más pasos. */
    synchronized void instala(Fin fin) throws Exception {
        if (!apk.isFile()) throw new IOException("Primero hay que descargar la versión nueva."); espera = fin; PackageInstaller i = c.getPackageManager().getPackageInstaller(); PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL); p.setAppPackageName(c.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED); PackageInstaller.Session s = i.openSession(i.createSession(p));
        try {
            InputStream in = new FileInputStream(apk); OutputStream o = s.openWrite("app", 0, apk.length()); try { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n); s.fsync(o); } finally { o.close(); in.close(); }
            s.commit(PendingIntent.getBroadcast(c, 0, new Intent(AVISO).setPackage(c.getPackageName()), PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)).getIntentSender());
        } catch (Exception e) { s.abandon(); throw e; } finally { s.close(); }
    }
    private final BroadcastReceiver oye = new BroadcastReceiver() {
        @Override public void onReceive(Context x, Intent i) {
            int e = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE); if (e == PackageInstaller.STATUS_PENDING_USER_ACTION) { Intent q = i.getParcelableExtra(Intent.EXTRA_INTENT); if (q != null) c.startActivity(q); return; }
            Fin f = espera; espera = null; if (f == null) return; if (e == PackageInstaller.STATUS_SUCCESS) f.fin(200, ""); else if (e == PackageInstaller.STATUS_FAILURE_ABORTED) f.fin(400, "Instalación cancelada."); else f.fin(400, "Android no ha podido instalarla: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        }
    };
}
