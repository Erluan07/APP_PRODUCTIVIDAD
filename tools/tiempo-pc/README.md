# Kronos · Tiempo en internet (extensión para Chrome / Edge)

Cuenta cuánto tiempo pasas en cada sitio y, al llegar a tu límite diario, **bloquea ese sitio hasta las 00:00**.
Todo se guarda en tu navegador (`chrome.storage.local`): no envía nada a ningún sitio y no tiene cuentas.

## Instalar (Windows, una sola vez)
1. Descarga **toda** la carpeta `tools/tiempo-pc` y déjala en un sitio fijo (p. ej. `C:\Kronos\tiempo-pc`). Si la mueves o la borras, la extensión deja de funcionar.
2. Chrome: abre `chrome://extensions` · Edge: abre `edge://extensions`.
3. Activa **Modo de desarrollador** (arriba a la derecha o abajo a la izquierda en Edge).
4. Pulsa **Cargar descomprimida** y elige esa carpeta.
5. Fija el ícono (puzzle → pin) para ver el popup.
6. **Muy importante:** en los detalles de la extensión activa **“Permitir en modo incógnito”** (Chrome) / **“Permitir en InPrivate”** (Edge); si no, ver directos en una ventana privada no cuenta.
7. Chrome mostrará al abrirse un aviso de “extensiones en modo desarrollador”: ignóralo/ciérralo. (Es lo normal para una extensión que no está en la tienda.)

Si usas **más de un navegador**, instálala en cada uno: cuenta por navegador.

## Configurar
Ícono → **Cambiar límites**. Añade sitios con su límite en minutos al día. Para directos:
- `twitch.tv` y `kick.com`: todo es directo, déjalos sin marcar “solo directos”.
- `youtube.com` con **solo directos** marcado: cuenta únicamente el tiempo viendo directos de YouTube; el resto de YouTube queda libre.

## Cómo cuenta
- Suma tiempo cada 30 s cuando el sitio está **al frente** (con tu ventana activa y sin más de 60 s de inactividad) **o cuando esa pestaña tiene sonido**: un directo puesto de fondo también cuenta.
- El día se reinicia a las 00:00 (hora del PC).
- Al llegar al límite, el sitio se cierra en las pestañas abiertas y las nuevas visitas muestran una pantalla de “límite alcanzado”.

## Reglas para que no se afloje en caliente
- Un sitio nuevo o **bajar** un límite se aplica al instante.
- **Subir** un límite, pasar a “solo directos” o **quitar** un sitio tarda **24 horas** en aplicarse (se ven los avisos amarillos). Si te arrepientes, vuelve al valor anterior y se cancela.

## Límites honestos (léelo)
- **Se puede desactivar o desinstalar la extensión** desde `chrome://extensions`, y no hay forma de impedirlo desde dentro de ella. Es una ayuda para tu propio compromiso, no una cerradura. También se puede cambiar la hora del PC.
- Solo cuenta el **navegador**. No cuenta apps de escritorio (la app de Twitch, Discord, OBS, juegos…).
- Un navegador en el que no la hayas instalado (o una ventana privada sin el permiso del paso 6) no se cuenta.
- “Solo directos” en YouTube se detecta por la insignia “EN DIRECTO” de la página: si YouTube cambia su diseño, puede dejar de detectarlos; mientras tanto puedes poner `youtube.com` sin “solo directos”.

## Pruebas
`node tools/tiempo-pc/test.mjs` (lógica de límites, directos, cambio de día y esperas de 24 h).
