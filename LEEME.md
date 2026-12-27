# Cuarta Silla

Commander para jugar con tu grupo, con las reglas automáticas. Quien crea la mesa usa el launcher; los demás entran con un enlace en el navegador.

## Empezar (quien crea la mesa)

1. Instala Java 17 o posterior.
   - Arch: `sudo pacman -S jre-openjdk`
   - Windows y macOS: https://adoptium.net
2. Descomprime esta carpeta donde quieras.
3. Abre `cuarta-silla.sh` (Linux y macOS) o `cuarta-silla.bat` (Windows). Se abre en el navegador.
4. Pulsa **Instalar Forge**: son unos 290 MB y solo se descarga una vez. Es el motor de reglas y trabaja por debajo.
5. Importa un mazo y pulsa **Jugar → Crear mesa**.
6. Copia el enlace y pásalo.

Tus amigos no instalan nada: abren el enlace, escriben su nombre y pegan su lista. Si también usan el launcher, pueden pegar el enlace en **Unirse** y entrar con sus mazos guardados.

## Amigos

Con cuenta, los de tu grupo salen solos en **Amigos**. Lo que sigue es para quien no la tenga: el enlace de tus mesas es siempre el mismo, así que basta con pasarlo una vez.

1. Quien crea las mesas pulsa **Jugar → Copiar mi enlace** y lo pasa al grupo.
2. Los demás pulsan **Añadir amigo** y lo pegan. Si se unen a una mesa con el enlace, se guarda solo.
3. Cuando esa persona abre una mesa, aparece en **Amigos** con el botón **Entrar**.

El aviso sale con el launcher o la app abiertos; con todo cerrado no llega ninguna notificación. Quien entra desde el navegador puede guardar el enlace en favoritos. Para que alguien deje de ver tus mesas, cambia el enlace en **Ajustes → Tu enlace** y pasa el nuevo a los demás. Todos necesitan la versión 0.6.0 o posterior.

## Tu cuenta

Con una cuenta, tus mazos son los mismos en el ordenador, en el móvil y en la web, y ves las mesas abiertas de tu grupo sin pasar enlaces. También es lo que permite que a tus mesas se entre desde cualquier sitio, sin Tailscale ni abrir puertos.

- **Para entrar en el grupo** hace falta una invitación. Quien lo administra la crea en **Ajustes → Invitar amigos**; al abrir el enlace se elige nombre y contraseña.
- **En cada aparato**, entra en **Ajustes → Tu cuenta**. Los mazos se sincronizan solos. Si cambias el mismo mazo en dos aparatos sin conexión, se guardan los dos.
- **Si alguien olvida su contraseña**, quien administra crea un enlace en **Ajustes → Alguien ha olvidado la suya**.

La contraseña nunca sale de tu aparato: lo que se envía es una llave calculada a partir de ella. Sin cuenta todo sigue funcionando como antes, con los mazos guardados solo en ese aparato.

## Jugar desde la web

En [jugar.cuartasilla.workers.dev](https://jugar.cuartasilla.workers.dev) tienes tus mazos, el editor y las mesas de tus amigos sin instalar nada, también en iPhone. En Safari, **Compartir → Añadir a pantalla de inicio** la deja a mano. Las mesas se crean desde el ordenador, con el launcher, o desde la app de Android; los bots sin ordenador solo están en la app de Android.

## Cómo llegan tus amigos a tu mesa

La partida corre en el ordenador, o en el Android, de quien la crea. Un pequeño servicio en Cloudflare, el puente, solo pasa los mensajes; la dirección ya viene puesta. El plan gratuito tiene un cupo diario: si se agotase, dejaría de funcionar hasta el día siguiente, sin coste.

Siguen sirviendo la misma wifi, [Tailscale](https://tailscale.com/download) y abrir el puerto TCP 36743 en el router; en este último caso la conexión no va cifrada. Para que tus mesas no salgan a internet, **Ajustes → Tus mesas en internet → Dejar de usarlo**.

### Montar un puente propio

Solo si no eres de este grupo. En tu copia del repositorio cambia las direcciones `cuartasilla.workers.dev` y el nombre del repositorio en `cuentas/cuentas.js`; guarda en GitHub, en **Settings → Secrets and variables → Actions**, una clave de Cloudflare con la plantilla **Edit Cloudflare Workers** (`CLOUDFLARE`) y la clave que da el launcher en **Ajustes → Usar otro puente → Copiar mi clave** (`PUENTE`), y ejecuta **Actions → Poner en marcha el puente**. La primera cuenta se crea desde ese launcher y es la que administra.

## En la mesa

- Lo que puedes jugar o usar brilla en dorado. Lo que te piden elegir brilla en azul.
- El botón dorado dice siempre lo que va a pasar: «Ir al combate», «No bloquear», «Terminar turno». La barra espaciadora hace lo mismo.
- **Pasar hasta mi turno** deja correr los turnos rivales. Solo se para si te atacan, te apuntan o alguien barre la mesa. Si llevas contrahechizos, activa en **Opciones** que se pare también cuando un rival lance algo.
- **No pararme más con esta**, junto a una habilidad en la pila, evita que se te pregunte cada vez. En las opcionales puedes elegir «Sí, siempre» o «No, nunca». Todo se puede deshacer en **Opciones**.
- Para atacar, elige abajo a quién y toca tus criaturas. Puedes repartirlas entre varios rivales.
- Flechas rojas: ataques. Azules: bloqueos. Doradas: a qué apunta lo que hay en la pila.
- **Qué ha pasado** resume los turnos desde el tuyo anterior.
- Suena un aviso cuando te toca, y en el móvil también vibra. Se quita en **Opciones**.
- Clic derecho, o mantener pulsado en el móvil: ver la carta en grande.
- Si se te corta, vuelve a entrar con el mismo nombre.
- En la sala de espera, **Cambiar de mazo** enseña tus mazos guardados. Si entras desde el launcher o la app, son los de allí. Si entras con el navegador, se recuerdan las listas que pegues en él.

## Practicar contra bots

En «Jugar», elige cuántos rivales quieres y pulsa «Jugar aquí»: la partida empieza sola y no necesita internet.

**En Android no hace falta ordenador:** en la app, pulsa «Jugar contra bots». Cada partida nueva tarda un poco en prepararse. Necesita un móvil con memoria suficiente; si le falta, la app avisa y vuelve a tus mazos.

Con «Jugar desde el móvil» se abre una mesa para que entres tú solo desde la app o el navegador del teléfono; el móvil y el ordenador tienen que estar en la misma wifi o en Tailscale.

## Desde el móvil

**Android:** instala `CuartaSilla.apk`. Lleva dentro las cartas, el buscador, el importador y tus mazos, sin depender de ningún ordenador. Para jugar con amigos, pega el enlace de la mesa en «Jugar». Desde Moxfield o WhatsApp también puedes usar Compartir y elegir Cuarta Silla.

**Crear la mesa desde Android:** en **Jugar → Crear mesa**, con tu cuenta. La partida corre en ese móvil y los demás entran como siempre, desde el ordenador, la web, otro Android o un iPhone.

- Sigue abierta aunque cambies de app o apagues la pantalla. Un aviso fijo permite volver a ella o cerrarla.
- Si el móvil se apaga, se queda sin conexión un buen rato o Android cierra la app, la partida se corta para todos. Para partidas largas, mejor enchufado; si se cierra sola, quita a Cuarta Silla del ahorro de batería en los ajustes de Android.
- Necesita un móvil con memoria suficiente. Si va fluido contra tres bots, sirve.

**iPhone:** usa la [versión web](https://jugar.cuartasilla.workers.dev).

Mantén pulsada una carta para verla en grande. El botón Atrás vuelve a tus mazos sin abandonar la partida.

## Actualizaciones

Lo que ha cambiado en cada versión está en [CHANGELOG.md](CHANGELOG.md) y, dentro del programa, en **Ajustes → Historial de cambios**.

El launcher y la app buscan versiones nuevas al abrirse y las descargan solas. Cuando hay una lista, aparece un aviso en **Mazos** y en **Ajustes**. En el ordenador también se pone sola la próxima vez que lo abras; en Android pulsa **Instalar**. Puedes desactivarlo en **Ajustes → Actualizaciones**. Solo se aceptan versiones firmadas con la clave del proyecto.

## Dónde se guarda todo

- Mazos: `~/.forge/decks/commander` en Linux, la misma carpeta que usa Forge.
- Ajustes, imágenes, mazos borrados y registros: `~/.local/share/cuarta-silla` en Linux, `%LOCALAPPDATA%\CuartaSilla` en Windows.

## Si algo falla

- Has cerrado la pestaña a media partida: vuelve a abrir el launcher, entra en **Jugar** y pulsa **Entrar en mi mesa**.
- Quieres cerrarlo todo: **Ajustes → Cerrar Cuarta Silla**. Cerrar la pestaña no lo apaga.
- La mesa no se abre o se para: mira `mesa-salida.log` en la carpeta de ajustes.
- Un amigo no puede entrar: comprobad que estáis en la misma red privada y que el cortafuegos permite el puerto 36743.
- Quien crea la mesa es el servidor: si cierra el launcher, se acaba la partida.

## Compilar

`./construir.sh <jar de Forge 2.0.16>`, con un JDK 17 o posterior. El código está en `src` y la interfaz en `web`. La mesa está hecha para Forge 2.0.16: con otra versión hay que recompilar y probar.

La app se fabrica con `movil/construir-apk.sh`, que explica qué herramientas necesita. Para que lleve dentro el motor de reglas, prepáralo antes con `movil/motor/filtrar.py` e indícalo en `MOTOR`. Se firma con `movil/firma.p12`: guarda ese fichero y no lo publiques, porque sin él las versiones nuevas no se instalan encima de la anterior.

## Comprobar las reglas

`test/Reglas.java` y `test/Casos.java` montan situaciones concretas y las juegan con los mismos clics y preguntas que la mesa. Cada prueba lleva el número de la regla que comprueba. Con el proyecto ya compilado:

```
mkdir -p pruebas
javac -d pruebas -cp build:<jar de Forge> test/Reglas.java test/Casos.java
MESA_CODIGO=abcd MESA_CLAVE=jefe java -Dmesa.suelta=true --add-opens java.base/java.util=ALL-UNNAMED -cp build:pruebas:<jar de Forge> cuartasilla.Reglas <carpeta de Forge>
```

## Licencias

Cuarta Silla usa el motor de [Forge](https://github.com/Card-Forge/forge) y se distribuye con su misma licencia, GPL-3.0 (`LICENSE`). Las fuentes son Alegreya y Alegreya Sans (OFL). Las imágenes de cartas vienen de Scryfall. Proyecto personal sin relación con Wizards of the Coast.
