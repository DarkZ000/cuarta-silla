package cuartasilla;

/** Puerta de entrada al motor desde la app de Android. */
public final class Arranque {
    /** forge: carpeta que contiene «res»; casa: carpeta para los datos del motor. */
    public static void mesa(String forge, String casa, int puerto, String codigo, String clave, int rivales) throws Exception {
        System.setProperty("user.home", casa); System.setProperty("mesa.ligera", "true"); System.setProperty("mesa.suelta", "true"); System.setProperty("mesa.local", "true"); System.setProperty("mesa.version", "2.0.16");
        System.setProperty("MESA_CODIGO", codigo); System.setProperty("MESA_CLAVE", clave); System.setProperty("MESA_PRACTICA", String.valueOf(rivales)); if (System.getProperty("java.io.tmpdir") == null) System.setProperty("java.io.tmpdir", casa);
        Mesa.main(new String[]{forge, casa, String.valueOf(puerto)});
    }
    private static Tunel tunel;
    /** Una mesa para jugar con amigos: la misma, sin rivales de serie y unida al puente de internet. */
    public static void conAmigos(String forge, String casa, int puerto, String codigo, String clave, String llave, String ficha, Tunel.Aviso aviso) throws Exception {
        String mesas = System.getProperty("cuartasilla.mesas", "https://mesa.cuartasilla.workers.dev"), nube = System.getProperty("cuartasilla.nube", "https://jugar.cuartasilla.workers.dev"); System.setProperty("MESA_PUENTE", mesas + "/" + codigo + "/");
        synchronized (Arranque.class) { tunel = new Tunel(mesas, nube, codigo, llave, ficha, puerto, aviso); tunel.abre(); } mesa(forge, casa, puerto, codigo, clave, 0);
    }
    public static synchronized void cierra() { if (tunel != null) tunel.cierra(); tunel = null; }
    public static synchronized void hayRed() { if (tunel != null) tunel.prueba(); }
    private Arranque() { }
}
