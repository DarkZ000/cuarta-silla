package cuartasilla.movil;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Process;
import android.util.Log;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** El motor de reglas dentro del móvil. Vive en un proceso propio, para tener su memoria y poder cerrarlo sin tocar la app. */
public final class Motor extends Service {
    private boolean empezado;
    @Override public IBinder onBind(final Intent i) {
        if (!empezado) { empezado = true; Thread t = new Thread(null, new Runnable() { @Override public void run() { arranca(i); } }, "motor", 8 << 20); t.start(); } return new Binder();
    }
    @Override public void onDestroy() { super.onDestroy(); Process.killProcess(Process.myPid()); }

    private void estado(String s) { Log.i("CuartaSilla", s); try { File t = new File(getFilesDir(), "motor.tmp"); OutputStream o = new FileOutputStream(t); try { o.write(s.getBytes("UTF-8")); } finally { o.close(); } t.renameTo(new File(getFilesDir(), "motor.txt")); } catch (IOException ignored) { } }
    private void arranca(Intent i) {
        try {
            long t = System.currentTimeMillis(); File base = getNoBackupFilesDir(), f = new File(base, "forge"), hecho = new File(f, "version"), casa = new File(base, "motor"); casa.mkdirs(); long v = getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime;
            if (!hecho.isFile() || hecho.lastModified() / 1000 != v / 1000) { borra(f); desempaqueta(f); new FileOutputStream(hecho).close(); hecho.setLastModified(v); } estado("Arrancando el motor"); Log.i("CuartaSilla", "datos listos en " + (System.currentTimeMillis() - t) + " ms; memoria máxima " + (Runtime.getRuntime().maxMemory() >> 20) + " MB");
            cuartasilla.Arranque.mesa(f.getPath(), casa.getPath(), 36743, i.getStringExtra("codigo"), i.getStringExtra("clave"), i.getIntExtra("rivales", 3)); Log.i("CuartaSilla", "motor listo en " + (System.currentTimeMillis() - t) + " ms"); estado("Motor listo");
        } catch (Throwable e) { Log.e("CuartaSilla", "El motor no arranca", e); estado("ERROR " + e); }
    }
    private void desempaqueta(File d) throws IOException {
        ZipInputStream z = new ZipInputStream(new BufferedInputStream(getAssets().open("datos.zip"), 1 << 16)); String raiz = d.getCanonicalPath() + File.separator; byte[] b = new byte[1 << 16]; int n = 0;
        try { for (ZipEntry e; (e = z.getNextEntry()) != null; ) { File f = new File(d, e.getName()); if (!f.getCanonicalPath().startsWith(raiz)) throw new IOException("Ruta no válida"); f.getParentFile().mkdirs(); OutputStream o = new FileOutputStream(f); try { int c; while ((c = z.read(b)) > 0) o.write(b, 0, c); } finally { o.close(); } if (++n % 100 == 0) estado("Preparando las reglas por primera vez (" + n + " ficheros)"); } } finally { z.close(); }
    }
    private static void borra(File f) { File[] l = f.listFiles(); if (l != null) for (File x : l) borra(x); f.delete(); }
}
