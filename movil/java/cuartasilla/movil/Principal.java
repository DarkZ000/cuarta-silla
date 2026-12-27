package cuartasilla.movil;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * Dos páginas superpuestas: «casa» (mazos, incluida en la app) y «mesa» (la partida, que sirve quien la crea).
 * Solo «casa» puede llamar a la parte nativa; la mesa es una página de fuera y no recibe ningún permiso.
 */
public final class Principal extends Activity {
    /** Una mesa: en el ordenador de un amigo, o a través del puente de internet. */
    private static final String SITIO = "(http://[A-Za-z0-9.-]+:\\d{1,5}|https://[A-Za-z0-9.-]+/[A-Z0-9]{6,12})/";
    /** El servicio de cuentas del grupo. */
    private static final String NUBE = "https://jugar\\.cuartasilla\\.workers\\.dev";
    private static final String CASA = "https://casa.cuartasilla/";
    private WebView casa, mesa; private FrameLayout marco; private Imagenes imagenes; private Actualiza actualiza; private boolean lista; private volatile String compartido = "";
    private ValueCallback<Uri[]> fichero; private final ExecutorService hilos = Executors.newCachedThreadPool();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); imagenes = new Imagenes(getCacheDir()); actualiza = new Actualiza(this); marco = new FrameLayout(this); setContentView(marco);
        casa = pagina(); casa.addJavascriptInterface(new Nativo(), "Nativo"); casa.setWebViewClient(new Casa());
        casa.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> c, FileChooserParams p) {
                if (fichero != null) fichero.onReceiveValue(null); fichero = c;
                try { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1); return true; } catch (RuntimeException e) { fichero = null; return false; }
            }
        });
        lee(getIntent()); casa.loadUrl(CASA + "index.html");
    }
    // ---- Motor de reglas dentro del móvil (solo en la versión que lo lleva) ----
    private ServiceConnection motor;
    private Intent motor() { return new Intent().setClassName(this, "cuartasilla.movil.Motor"); }
    private boolean llevaMotor() { return getPackageManager().resolveService(motor(), 0) != null; }
    private void paraMotor() { if (motor != null) { unbindService(motor); motor = null; } }
    private void sigue(Intent i, int modo) {
        motor = new ServiceConnection() { @Override public void onServiceConnected(ComponentName n, IBinder b) { } @Override public void onServiceDisconnected(ComponentName n) { /* sin esto, Android lo volvería a arrancar solo */ if (motor == this) paraMotor(); js("Movil.motorCaido()"); } };
        bindService(i, motor, modo | Context.BIND_IMPORTANT);
    }
    private WebView pagina() {
        WebView w = new WebView(this); w.setBackgroundColor(0xff12352c); WebSettings s = w.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setTextZoom(100);
        marco.addView(w, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); return w;
    }

    // ---- Texto compartido desde otra app (una lista de Moxfield, un enlace de mesa) ----
    private void lee(Intent i) { if (i != null && Intent.ACTION_SEND.equals(i.getAction())) { CharSequence t = i.getCharSequenceExtra(Intent.EXTRA_TEXT); if (t != null) compartido = t.toString(); i.setAction(Intent.ACTION_MAIN); }
        // La versión de pruebas se puede manejar desde fuera para comprobarla sin nadie delante
        else if (i != null && getPackageName().endsWith(".pruebas") && i.getStringExtra("prueba") != null) { compartido = "@prueba " + i.getStringExtra("prueba"); i.removeExtra("prueba"); } }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); lee(i); if (!compartido.isEmpty()) { verCasa(); if (lista) js("Movil.mira()"); } }
    @Override protected void onActivityResult(int q, int r, Intent d) {
        super.onActivityResult(q, r, d); if (q != 1 || fichero == null) return; fichero.onReceiveValue(r == RESULT_OK && d != null && d.getData() != null ? new Uri[]{d.getData()} : null); fichero = null;
    }

    /** Entrega a la página la respuesta de una petición. */
    private void contesta(int id, int c, String t) { final String s = "Movil.vuelta(" + id + "," + c + "," + JSONObject.quote(t).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029") + ")"; runOnUiThread(new Runnable() { @Override public void run() { if (!isDestroyed()) js(s); } }); }
    private void js(String s) { casa.evaluateJavascript(s, null); }
    private boolean enMesa() { return mesa != null && mesa.getVisibility() == View.VISIBLE; }
    private void verCasa() { if (mesa != null) mesa.setVisibility(View.GONE); casa.setVisibility(View.VISIBLE); getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); if (lista) js("Movil.vuelve()"); }
    private void verMesa() { mesa.setVisibility(View.VISIBLE); casa.setVisibility(View.GONE); mesa.requestFocus(); getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }
    private void quitaMesa() { if (mesa == null) return; WebView m = mesa; verCasa(); mesa = null; marco.removeView(m); m.destroy(); js("Movil.vuelve()"); }

    /** Atrás: en la partida cierra lo que haya abierto o vuelve a los mazos sin abandonar; en los mazos retrocede y, al final, sale. */
    @Override public void onBackPressed() {
        final boolean m = enMesa(); (m ? mesa : casa).evaluateJavascript("typeof atras==='function'&&!!atras()", new ValueCallback<String>() {
            @Override public void onReceiveValue(String v) { if ("true".equals(v)) return; if (m) verCasa(); else moveTaskToBack(true); }
        });
    }
    @Override protected void onDestroy() { hilos.shutdownNow(); imagenes.cierra(); actualiza.cierra(); paraMotor(); marco.removeAllViews(); if (mesa != null) mesa.destroy(); casa.destroy(); super.onDestroy(); }

    private boolean fuera(Uri u) { try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (RuntimeException ignored) { } return true; }
    private static WebResourceResponse nada(int c, String t) { return new WebResourceResponse("text/plain", "utf-8", c, t, Collections.<String, String>emptyMap(), new ByteArrayInputStream(new byte[0])); }

    /** Sirve los ficheros de la app y las imágenes de cartas guardadas en el móvil. */
    private final class Casa extends WebViewClient {
        @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            Uri u = r.getUrl(); if (!u.toString().startsWith(CASA)) return nada(403, "No"); String p = u.getPath() == null ? "" : u.getPath().substring(1);
            if (p.equals("img")) { try { byte[] b = imagenes.carta(u.getQueryParameter("set"), u.getQueryParameter("num"), "1".equals(u.getQueryParameter("back"))); return b == null ? nada(404, "No hay") : foto(b); } catch (Exception e) { return nada(503, "Luego"); } }
            if (!p.matches("[A-Za-z0-9-]+\\.(html|css|js|json|woff2|svg)")) return nada(404, "No existe");
            String t = p.endsWith("html") ? "text/html" : p.endsWith("css") ? "text/css" : p.endsWith("js") ? "text/javascript" : p.endsWith("json") ? "application/json" : p.endsWith("svg") ? "image/svg+xml" : "font/woff2";
            Map<String, String> h = new HashMap<>(); h.put("Cache-Control", "no-store");
            try { return new WebResourceResponse(t, p.endsWith("woff2") ? null : "utf-8", 200, "OK", h, getAssets().open("web/" + p)); } catch (IOException e) { return nada(404, "No existe"); }
        }
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !r.getUrl().toString().startsWith(CASA) && fuera(r.getUrl()); }
        @Override public void onPageFinished(WebView v, String u) { lista = true; }
    }
    private static WebResourceResponse foto(byte[] b) { Map<String, String> h = new HashMap<>(); h.put("Cache-Control", "max-age=86400"); return new WebResourceResponse("image/jpeg", null, 200, "OK", h, new ByteArrayInputStream(b)); }

    private final class Mesa extends WebViewClient {
        private final String sitio; Mesa(Uri u) { sitio = u.getScheme() + "://" + u.getEncodedAuthority() + "/"; }
        @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            Uri u = r.getUrl(); if (!u.toString().startsWith(sitio) || !String.valueOf(u.getPath()).endsWith("/img")) return null;
            // Las imágenes ya guardadas en el móvil no se piden al ordenador de quien crea la mesa
            if (sitio.startsWith("http://127.0.0.1:")) try { byte[] b = imagenes.carta(u.getQueryParameter("set"), u.getQueryParameter("num"), "1".equals(u.getQueryParameter("back"))); return b == null ? nada(404, "No hay") : foto(b); } catch (Exception e) { return nada(503, "Luego"); }
            byte[] b = imagenes.guardada(u.getQueryParameter("set"), u.getQueryParameter("num"), "1".equals(u.getQueryParameter("back"))); return b == null ? null : foto(b);
        }
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !r.getUrl().toString().startsWith(sitio) && fuera(r.getUrl()); }
        @Override public void onReceivedError(final WebView v, WebResourceRequest r, WebResourceError e) { if (r.isForMainFrame() && v == mesa) { quitaMesa(); js("Movil.sinMesa()"); } }
        /** Si Android mata la página por falta de memoria, se vuelve a los mazos en vez de cerrarse la app. */
        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { if (v == mesa) { quitaMesa(); js("Movil.sinMesa()"); } return v != casa; }
    }

    /** Lo que la página de la app puede pedir a Android. */
    public final class Nativo {
        /** GET solo a Scryfall y Archidekt; POST solo a una mesa. Contesta con Movil.vuelta(id, código, texto). */
        @JavascriptInterface public void pide(final int id, final String url, final String ficha, final String cuerpo) {
            hilos.execute(new Runnable() { @Override public void run() {
                int c = 0; String t = ""; boolean post = cuerpo != null && !cuerpo.isEmpty();
                try { if (post ? !url.matches(SITIO + "api/(entrar|accion|hola)") && !url.matches(NUBE + "/api/[a-z]+") : !url.matches("https://(api\\.scryfall\\.com|archidekt\\.com)/.*")) throw new IOException("Dirección no permitida"); Red.Respuesta r = Red.pide(url, ficha, post ? cuerpo : null, url.endsWith("/api/hola") ? 5000 : post ? 12000 : 20000); c = r.codigo; t = r.texto(); } catch (IOException e) { t = String.valueOf(e.getMessage()); }
                contesta(id, c, t);
            } });
        }
        @JavascriptInterface public void actualiza(final int id) {
            hilos.execute(new Runnable() { @Override public void run() { try { contesta(id, 200, actualiza.busca()); } catch (java.net.UnknownHostException e) { contesta(id, 0, "No hay conexión con GitHub."); } catch (Exception e) { contesta(id, 0, String.valueOf(e.getMessage())); } } });
        }
        @JavascriptInterface public void instala(final int id) {
            hilos.execute(new Runnable() { @Override public void run() { try { actualiza.instala(new Actualiza.Fin() { @Override public void fin(int c, String t) { contesta(id, c, t); } }); } catch (Exception e) { contesta(id, 400, String.valueOf(e.getMessage())); } } });
        }
        @JavascriptInterface public void abreMesa(final String url) {
            runOnUiThread(new Runnable() { @Override public void run() { if (!url.matches(SITIO + ".*")) return; if (mesa != null) quitaMesa(); mesa = pagina(); mesa.setWebViewClient(new Mesa(Uri.parse(url))); mesa.setWebChromeClient(new WebChromeClient()); mesa.loadUrl(url); verMesa(); } });
        }
        @JavascriptInterface public boolean llevaMotor() { return Principal.this.llevaMotor(); }
        @JavascriptInterface public void arrancaMotor(final String codigo, final String clave, final int rivales) {
            runOnUiThread(new Runnable() { @Override public void run() {
                paraMotor(); new File(getFilesDir(), "motor.txt").delete(); sigue(motor().putExtra("codigo", codigo).putExtra("clave", clave).putExtra("rivales", rivales), Context.BIND_AUTO_CREATE);
            } });
        }
        /** Mi mesa para jugar con amigos: sigue viva aunque se cambie de app o se apague la pantalla. */
        @JavascriptInterface public void abreMotor(final String codigo, final String clave, final String llave, final String ficha) {
            runOnUiThread(new Runnable() { @Override public void run() {
                paraMotor(); new File(getFilesDir(), "motor.txt").delete(); new File(getFilesDir(), "puente.txt").delete(); if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
                try { startForegroundService(motor().putExtra("codigo", codigo).putExtra("clave", clave).putExtra("llave", llave).putExtra("ficha", ficha)); sigue(motor(), 0); } catch (RuntimeException e) { js("aviso('Android no deja abrir la mesa ahora. Vuelve a probar.')"); }
            } });
        }
        /** Al volver a abrir la app con la mesa ya en marcha. */
        @JavascriptInterface public void sigueMotor() { runOnUiThread(new Runnable() { @Override public void run() { if (motor == null) sigue(motor(), 0); } }); }
        @JavascriptInterface public void cierraMotor() { runOnUiThread(new Runnable() { @Override public void run() { try { startService(motor().setAction("cierra")); } catch (RuntimeException ignored) { } } }); }
        @JavascriptInterface public String estadoPuente() { return texto("puente.txt"); }
        @JavascriptInterface public void paraMotor() { runOnUiThread(new Runnable() { @Override public void run() { Principal.this.paraMotor(); } }); }
        @JavascriptInterface public String estadoMotor() { return texto("motor.txt"); }
        private String texto(String f) {
            try { FileInputStream in = new FileInputStream(new File(getFilesDir(), f)); try { byte[] b = new byte[2000]; int n = in.read(b); return n <= 0 ? "" : new String(b, 0, n, "UTF-8"); } finally { in.close(); } } catch (IOException e) { return ""; }
        }
        @JavascriptInterface public void vuelveMesa() { runOnUiThread(new Runnable() { @Override public void run() { if (mesa != null) verMesa(); } }); }
        @JavascriptInterface public void dejaMesa() { runOnUiThread(new Runnable() { @Override public void run() { quitaMesa(); } }); }
        @JavascriptInterface public boolean enMesa() { WebView m = mesa; return m != null && m.getVisibility() == View.VISIBLE; }
        @JavascriptInterface public boolean hayMesa() { return mesa != null; }
        @JavascriptInterface public String compartido() { String t = compartido; compartido = ""; return t; }
        @JavascriptInterface public void copia(final String t) { runOnUiThread(new Runnable() { @Override public void run() { ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Cuarta Silla", t)); } }); }
        @JavascriptInterface public void comparte(final String t, final String titulo) { runOnUiThread(new Runnable() { @Override public void run() { startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, titulo).putExtra(Intent.EXTRA_TEXT, t), titulo)); } }); }
    }
}
