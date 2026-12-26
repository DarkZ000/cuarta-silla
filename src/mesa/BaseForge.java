package cuartasilla;

import forge.gamemodes.match.HostedMatch;
import forge.gui.download.GuiDownloadService;
import forge.gui.interfaces.*;
import forge.item.PaperCard;
import forge.localinstance.skin.*;
import forge.sound.*;
import forge.util.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Lo mínimo que el motor de Forge espera de una interfaz, sin ventanas. */
final class BaseForge implements IGuiBase {
    private volatile Thread edtThread; private final String assets, version;
    private final ExecutorService edt = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "interfaz"); t.setDaemon(true); edtThread = t; return t; });
    BaseForge(String assets, String version) { this.assets = assets; this.version = version; }

    private static Runnable safe(Runnable r) { return () -> { try { r.run(); } catch (Throwable t) { t.printStackTrace(); } }; }
    public boolean isRunningOnDesktop() { return true; }
    public boolean isLibgdxPort() { return false; }
    public String getCurrentVersion() { return version; }
    public String getUserAgent() { return Forge.UA; }
    public void invokeInEdtNow(Runnable r) { r.run(); }
    public void invokeInEdtLater(Runnable r) { edt.execute(safe(r)); }
    public void invokeInEdtAndWait(Runnable r) {
        if (isGuiThread()) { r.run(); return; }
        try { edt.submit(safe(r)).get(); } catch (InterruptedException | ExecutionException e) { throw new RuntimeException(e); }
    }
    public void runBackgroundTask(String m, Runnable r) { Thread t = new Thread(safe(r), "Game tarea"); t.setDaemon(true); t.start(); }
    public boolean isGuiThread() { return Thread.currentThread() == edtThread; }
    public String getAssetsDir() { return assets; }
    public ImageFetcher getImageFetcher() { return null; }
    public ISkinImage getSkinIcon(FSkinProp p) { return null; }
    public ISkinImage getUnskinnedIcon(String p) { return null; }
    public ISkinImage getCardArt(PaperCard c, boolean b) { return null; }
    public ISkinImage createLayeredImage(PaperCard c, FSkinProp b, String o, float f) { return null; }
    public void clearImageCache() { }
    public String encodeSymbols(String s, boolean b) { return s; }
    public int getAvatarCount() { return 1; }
    public int getSleevesCount() { return 1; }
    public float getScreenScale() { return 1f; }
    public void preventSystemSleep(boolean b) { }
    public void download(GuiDownloadService s, Consumer<Boolean> c) { c.accept(false); }
    public void copyToClipboard(String s) { }
    public void browseToUrl(String u) { }
    public void showCardList(String t, String m, List<PaperCard> l) { }
    public boolean showBoxedProduct(String t, String m, List<PaperCard> l) { return false; }
    public void showBugReportDialog(String t, String x, boolean b) { System.err.println("[Forge] " + t + "\n" + x); Mesa.averia(x); }
    public void showImageDialog(ISkinImage i, String m, String t) { }
    public int showOptionDialog(String m, String t, FSkinProp i, List<String> o, int d) { System.err.println("[Forge] " + t + ": " + m); return -1; }
    public String showInputDialog(String m, String t, FSkinProp i, String v, List<String> o, boolean n) { return v != null ? v : o != null && !o.isEmpty() ? o.get(0) : n ? "0" : ""; }
    public String showFileDialog(String t, String d) { return null; }
    public File getSaveFile(File f) { return null; }
    public <T> List<T> order(String t, String p, int a, int b, List<T> s, List<T> d) { return s; }
    public <T> List<T> getChoices(String m, int min, int max, Collection<T> c, Collection<T> s, FSerializableFunction<T, String> d) { return new ArrayList<>(c).subList(0, Math.max(0, Math.min(min, c.size()))); }
    public PaperCard chooseCard(String t, String m, List<PaperCard> l) { return l.get(0); }
    public boolean isSupportedAudioFormat(File f) { return false; }
    public IAudioClip createAudioClip(String f) { return null; }
    public IAudioMusic createAudioMusic(String f) { return null; }
    public void startAltSoundSystem(String f, boolean b) { }
    public void showSpellShop() { }
    public void showBazaar() { }
    public IGuiGame getNewGuiGame() { return new Asiento.Gui(null); }
    public HostedMatch hostMatch() { return new HostedMatch(); }
    public org.jupnp.UpnpServiceConfiguration getUpnpPlatformService() { return null; }
    /** Los jugadores actúan desde sus propios hilos, igual que en una partida en red de Forge. */
    public boolean hasNetGame() { return true; }
}
