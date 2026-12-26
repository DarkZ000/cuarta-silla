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

El enlace de tus mesas es siempre el mismo, así que basta con pasarlo una vez.

1. Quien crea las mesas pulsa **Jugar → Copiar mi enlace** y lo pasa al grupo.
2. Los demás pulsan **Añadir amigo** y lo pegan. Si se unen a una mesa con el enlace, se guarda solo.
3. Cuando esa persona abre una mesa, aparece en **Amigos** con el botón **Entrar**.

El aviso sale con el launcher o la app abiertos; con todo cerrado no llega ninguna notificación. Quien entra desde el navegador puede guardar el enlace en favoritos. Para que alguien deje de ver tus mesas, cambia el enlace en **Ajustes → Tu enlace** y pasa el nuevo a los demás. Todos necesitan la versión 0.6.0 o posterior.

## Jugar sin Tailscale: el puente

El puente es un pequeño servicio en internet, en una cuenta gratuita de Cloudflare. La partida sigue en el ordenador de quien crea la mesa; el puente solo pasa los mensajes. Lo pone en marcha una persona del grupo, una vez:

1. Crea una cuenta gratuita en [dash.cloudflare.com](https://dash.cloudflare.com/sign-up).
2. Abre [las claves de tu cuenta](https://dash.cloudflare.com/?to=/:account/api-tokens) y pulsa **Create Token**. Elige **Edit Cloudflare Workers** en el desplegable **Custom** de **Permission policies**, y limita la clave a tu cuenta.
3. En GitHub, en **Settings → Secrets and variables → Actions**, guarda esa clave con el nombre `CLOUDFLARE`.
4. En el launcher, **Ajustes → Jugar sin Tailscale → Copiar clave para GitHub**. Guárdala en el mismo sitio con el nombre `PUENTE`.
5. En GitHub, **Actions → Poner en marcha el puente → Run workflow**. Al terminar enseña la dirección.
6. Pega la dirección en el launcher y pulsa **Conectar**.

Desde entonces, **Jugar → Copiar mi enlace** da un enlace que sirve desde cualquier sitio. Quien solo entra a jugar no tiene que hacer nada más. Si otra persona también va a crear mesas, pásale en privado **Ajustes → Copiar invitación**: lleva la clave.

El plan gratuito tiene un cupo diario. Si se agotase, el puente dejaría de funcionar hasta el día siguiente, sin coste, y podríais seguir con Tailscale.

## Jugar desde casas distintas con Tailscale

Lo más sencillo es que todos instaléis [Tailscale](https://tailscale.com/download) y unáis los equipos a la misma red. La dirección aparece sola en **Jugar**.

Sin Tailscale, quien crea la mesa tiene que abrir el puerto TCP 36743 en su router y en su cortafuegos. En ese caso la conexión no va cifrada.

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

**Android:** instala `CuartaSilla.apk`. Lleva dentro las cartas, el buscador, el importador y tus mazos, sin depender de ningún ordenador. Para jugar con amigos, pega el enlace de la mesa en «Jugar». Desde Moxfield o WhatsApp también puedes usar Compartir y elegir Cuarta Silla. La mesa la sigue creando alguien desde el ordenador, con el launcher 0.3.0 o posterior.

**iPhone:** abre el enlace de la mesa en Safari y pega ahí tu mazo.

Fuera de casa, activa Tailscale en el móvil antes de unirte. Mantén pulsada una carta para verla en grande. El botón Atrás vuelve a tus mazos sin abandonar la partida.

## Actualizaciones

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
