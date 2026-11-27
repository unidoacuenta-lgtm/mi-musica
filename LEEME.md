# Mi Música

App Android personal que junta **Spotify, SoundCloud y YouTube / YouTube Music** en un solo reproductor,
con un buscador que busca en las 3 a la vez y descargas para escuchar sin señal.

## Instalar
1. Pasa `MiMusica.apk` al teléfono y ábrelo.
2. Android te pedirá permitir "instalar apps de origen desconocido" para tu navegador o gestor de archivos: acéptalo.
3. Al abrir la app, permite las notificaciones (son los controles de reproducción).

## Configurar (Ajustes ⚙ dentro de la app)
| Servicio | Qué necesitas | Dónde |
|---|---|---|
| Spotify | Client ID + Premium + app de Spotify instalada | developer.spotify.com/dashboard → app → Redirect URI: `mimusica://spotify-callback` → marca Web API y Android → Package name y SHA1 (la app los muestra en Ajustes para copiarlos) → luego "Autorizar en la app de Spotify" |
| YouTube | Clave de API (gratis) | console.cloud.google.com → activa "YouTube Data API v3" → Credenciales → Clave de API |
| SoundCloud | Client ID + Secret (opcional) | soundcloud.com/you/apps. Sin claves puedes pegar/compartir enlaces de SoundCloud |

## Cómo funciona
- **Búsqueda**: busca en las 3 apps al mismo tiempo y mezcla los resultados. Si una canción está en varias
  apps sale una sola vez con sus insignias (Spotify / SC / YT); si solo existe en una, también aparece.
  Mantén presionada una canción (o ⋮) para elegir en qué app reproducirla o añadirla a la cola.
- **Enlaces**: pega en el buscador (o comparte desde otra app) un enlace de Spotify, YouTube o SoundCloud.
- **Spotify** suena con el SDK oficial (App Remote): Mi Música abre Spotify en segundo plano aunque esté cerrado. Si no está autorizado, usa Spotify Connect por internet.
- **YouTube** usa el reproductor oficial incrustado (algunos videos no permiten reproducirse fuera de YouTube; se saltan solos).
- **Sin señal (Descargas)**:
  - Importa tus propios archivos de música (MP3, M4A, FLAC, OGG, WAV…).
  - Descarga de SoundCloud las canciones cuyo artista permite la descarga.
  - Spotify y YouTube **no** permiten descargar su audio fuera de sus apps. Para Spotify sin señal usa las descargas de la app de Spotify.
- **Segundo plano**: la música sigue con la pantalla apagada; controles en la notificación, la pantalla de bloqueo y audífonos.

## Más funciones
- **Para ti**: recomendaciones (tu historial, tus artistas, géneros, SoundCloud relacionadas, tendencias de YouTube).
- **Playlists** que mezclan las 3 apps y tus descargas. **Aleatorio**, **repetir** (todo / una) y **autoplay** al terminar la cola.
- **Letra sincronizada** (LRCLIB) junto a la portada o el video.
- **Ecualizador** (Descargas siempre; YouTube/SoundCloud experimental; Spotify usa el suyo).

## Compilar desde el código
Requiere Android SDK 35 y JDK 17+: `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`.

## Actualizaciones automáticas (GitHub)
Cada cambio que se sube a la rama `main` lo compila GitHub Actions (`.github/workflows/publicar.yml`) y lo publica
como *Release*. La app revisa al abrirse si hay versión nueva y ofrece **Actualizar** (Android pide confirmar la instalación).

Configuración (una sola vez):
1. Sube este proyecto a un repositorio de GitHub (rama `main`).
2. En el repo: **Settings → Secrets and variables → Actions → New repository secret**
   - Nombre: `KEYSTORE_BASE64`
   - Valor: el contenido de `KEYSTORE_BASE64.txt`
3. Instala manualmente la primera versión publicada (Releases del repo). A partir de ahí se actualiza sola.
4. Si el repo es **privado**, crea un token de GitHub de solo lectura (Contents: Read-only) y ponlo en Ajustes → Actualizaciones.

**Firma**: `firma/mimusica.keystore` es la llave de la app. Guárdala en un lugar seguro y no la subas al repo:
si se pierde, Android no dejará instalar actualizaciones encima y habrá que desinstalar y reinstalar.
