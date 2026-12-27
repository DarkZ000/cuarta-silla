# Cuarta Silla

Commander con tu grupo y con las reglas automáticas. Una persona crea la mesa en su ordenador o en su Android y el resto entra desde el navegador, el launcher o la app de Android.

- Editor de mazos con todas las cartas de Forge, en español e inglés. Importa de Archidekt, Moxfield, MTGO y Arena.
- Partidas de 2 a 6 jugadores, con rivales automáticos si faltan personas.
- Lista de amigos: ves quién tiene la mesa abierta y entras con un botón.
- Cuentas por invitación: los mismos mazos en el ordenador, el móvil y la web.
- Puente propio en internet, gratuito: se entra con un enlace fijo, sin Tailscale ni abrir puertos.
- Práctica contra bots sin conexión, también en el móvil Android y sin ordenador.
- Se actualiza sola desde las publicaciones de este repositorio.

## Descargar

En [Releases](../../releases/latest):

- **Ordenador (Linux, Windows, macOS):** `cuarta-silla.zip`. Necesita Java 17 o posterior.
- **Android 8 o posterior:** `CuartaSilla.apk`. Hay que permitir la instalación de apps de origen desconocido.
- **iPhone y cualquier navegador:** [jugar.cuartasilla.workers.dev](https://jugar.cuartasilla.workers.dev), sin instalar nada.

Las instrucciones completas están en [LEEME.md](LEEME.md) y lo que cambia en cada versión, en [CHANGELOG.md](CHANGELOG.md).

## Compilar

`construir.sh` compila el launcher y `movil/construir-apk.sh`, la app. `publicar.sh` firma y prepara una versión. En GitHub lo hace todo el botón **Actions → Publicar versión → Run workflow**, con las notas de `NOVEDADES.txt`. El historial se edita solo en `web/cambios.json`; `cambios.py` escribe a partir de él `CHANGELOG.md` y `NOVEDADES.txt`.

Las versiones van firmadas con una clave que no está en el repositorio. Si haces tu propia versión, crea la tuya, cambia `web/firma.pub` y la dirección del repositorio en los dos ficheros `Actualiza.java`.

## Licencia

GPL-3.0, igual que [Forge](https://github.com/Card-Forge/forge), el motor de reglas que utiliza. Proyecto personal sin relación con Wizards of the Coast. Las imágenes de cartas vienen de Scryfall.
