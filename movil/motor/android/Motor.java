package cuartasilla.movil;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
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

/**
 * El motor de reglas dentro del móvil. Vive en un proceso propio, para tener su memoria y poder cerrarlo sin tocar la app.
 * Contra bots dura lo que la app. Con una mesa para amigos sigue vivo en segundo plano, con un aviso fijo a la vista.
 */
public final class Motor extends Service {
    private static final String CIERRA = "cierra", CANAL = "mesa";
    private boolean empezado, amigos; private PowerManager.WakeLock despierto; private ConnectivityManager.NetworkCallback red;

    @Override public IBinder onBind(Intent i) { if (i.getStringExtra("codigo") != null && i.getStringExtra("llave") == null) empieza(i); return new Binder(); }
    @Override public int onStartCommand(Intent i, int f, int n) {
        if (i == null) { stopSelf(); return START_NOT_STICKY; } if (CIERRA.equals(i.getAction())) { termina(); return START_NOT_STICKY; }
        amigos = true; fijo("Preparando la mesa"); empieza(i); return START_NOT_STICKY;
    }
    private void empieza(final Intent i) {
        if (empezado) return; empezado = true; if (amigos) { despierta(); escribe("puente.txt", "Conectando con el puente…"); } new Thread(null, new Runnable() { @Override public void run() { arranca(i); } }, "motor", 8 << 20).start();
    }
    /** Cerrar a propósito: se avisa al grupo, se apunta para que la app no lo tome por un fallo y se acaba. */
    private void termina() {
        escribe("motor.txt", "CERRADA"); new Thread(new Runnable() { @Override public void run() { try { cuartasilla.Arranque.cierra(); } catch (Throwable ignored) { } stopForeground(true); stopSelf(); Process.killProcess(Process.myPid()); } }).start();
    }
    @Override public void onDestroy() { super.onDestroy(); Process.killProcess(Process.myPid()); }

    // ---- seguir vivo con la pantalla apagada ----
    private void fijo(String t) {
        NotificationManager m = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE); m.createNotificationChannel(new NotificationChannel(CANAL, "Mesa abierta", NotificationManager.IMPORTANCE_LOW));
        PendingIntent abre = PendingIntent.getActivity(this, 1, new Intent(this, Principal.class).setAction(Intent.ACTION_MAIN), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT), cierra = PendingIntent.getService(this, 2, new Intent(this, Motor.class).setAction(CIERRA), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(this, CANAL).setSmallIcon(getResources().getIdentifier("icono_frente", "drawable", getPackageName())).setContentTitle("Tu mesa está abierta").setContentText(t).setContentIntent(abre).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).addAction(new Notification.Action.Builder(null, "Cerrar la mesa", cierra).build()).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE); else startForeground(1, n);
    }
    private void despierta() {
        despierto = ((PowerManager) getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CuartaSilla:mesa"); despierto.acquire(8 * 3600_000L);
        red = new ConnectivityManager.NetworkCallback() { @Override public void onAvailable(Network n) { new Thread(new Runnable() { @Override public void run() { cuartasilla.Arranque.hayRed(); } }).start(); } }; try { ((ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE)).registerDefaultNetworkCallback(red); } catch (RuntimeException ignored) { }
    }

    private void estado(String s) { Log.i("CuartaSilla", s); escribe("motor.txt", s); }
    private synchronized void escribe(String n, String s) { try { File t = new File(getFilesDir(), n + ".tmp"); OutputStream o = new FileOutputStream(t); try { o.write(s.getBytes("UTF-8")); } finally { o.close(); } t.renameTo(new File(getFilesDir(), n)); } catch (IOException ignored) { } }
    private void arranca(Intent i) {
        try {
            long t = System.currentTimeMillis(); File base = getNoBackupFilesDir(), f = new File(base, "forge"), hecho = new File(f, "version"), casa = new File(base, "motor"); casa.mkdirs(); long v = getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime;
            if (!hecho.isFile() || hecho.lastModified() / 1000 != v / 1000) { borra(f); desempaqueta(f); new FileOutputStream(hecho).close(); hecho.setLastModified(v); } estado("Arrancando el motor"); Log.i("CuartaSilla", "datos listos en " + (System.currentTimeMillis() - t) + " ms; memoria máxima " + (Runtime.getRuntime().maxMemory() >> 20) + " MB");
            if (amigos) cuartasilla.Arranque.conAmigos(f.getPath(), casa.getPath(), 36743, i.getStringExtra("codigo"), i.getStringExtra("clave"), i.getStringExtra("llave"), i.getStringExtra("ficha"), new cuartasilla.Tunel.Aviso() { @Override public void dice(String s) { Log.i("CuartaSilla", "puente: " + s); escribe("puente.txt", s); fijo(s.equals("ok") ? "Tus amigos ya pueden entrar" : s); } });
            else cuartasilla.Arranque.mesa(f.getPath(), casa.getPath(), 36743, i.getStringExtra("codigo"), i.getStringExtra("clave"), i.getIntExtra("rivales", 3));
            Log.i("CuartaSilla", "motor listo en " + (System.currentTimeMillis() - t) + " ms"); estado("Motor listo");
        } catch (Throwable e) { Log.e("CuartaSilla", "El motor no arranca", e); estado("ERROR " + e); }
    }
    private void desempaqueta(File d) throws IOException {
        ZipInputStream z = new ZipInputStream(new BufferedInputStream(getAssets().open("datos.zip"), 1 << 16)); String raiz = d.getCanonicalPath() + File.separator; byte[] b = new byte[1 << 16]; int n = 0;
        try { for (ZipEntry e; (e = z.getNextEntry()) != null; ) { File f = new File(d, e.getName()); if (!f.getCanonicalPath().startsWith(raiz)) throw new IOException("Ruta no válida"); f.getParentFile().mkdirs(); OutputStream o = new FileOutputStream(f); try { int c; while ((c = z.read(b)) > 0) o.write(b, 0, c); } finally { o.close(); } if (++n % 100 == 0) estado("Preparando las reglas por primera vez (" + n + " ficheros)"); } } finally { z.close(); }
    }
    private static void borra(File f) { File[] l = f.listFiles(); if (l != null) for (File x : l) borra(x); f.delete(); }
}
