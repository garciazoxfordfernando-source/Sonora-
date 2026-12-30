# Registro de novedades de Sonora

Este archivo alimenta automáticamente la sección **Novedades de esta versión** en las publicaciones de GitHub Releases. Al preparar una nueva actualización o versión etiquetada, añade una nueva sección `## [X.Y.Z]` en la parte superior.

## [1.0.0] - Sonora + Sonora System 2.0.0

### Modo cromático: Arcoíris Musical adaptativo
- **Colores reales de la fuente visual:** extrae únicamente los colores predominantes de la portada del álbum (en música, con caché `LruCache`) o de los fotogramas del vídeo (en reproducción de vídeo, con muestreo controlado fuera del hilo principal).
- **Sin colores inventados ni arcoíris genérico:** eliminada la paleta RGB predeterminada, las mezclas artificiales hacia blanco y los tintes inventados en portadas monocromáticas (se mantienen tonos neutros).
- **Sincronización con el audio:** el audio dirige el ritmo, la intensidad y las transiciones suaves entre colores; se congela en silencio o pausa y evita cambios bruscos al cambiar de canción o escena.
- **Compatibilidad total:** disponible en los 12 visualizadores existentes, la vista previa del panel de configuración y el overlay flotante del sistema, sin alterar geometría, distribución ni animaciones.
- **Sonora System vídeo:** muestreo optimizado con un único `Bitmap` reutilizado (24×24) y agrupación real de matices predominantes de escena.

### 3D Equalizer: modos de animación
- Nuevo selector de animación en el **3D Equalizer** existente:
  - **Normal** *(predeterminado)*: los pilares suben y bajan respondiendo a la intensidad de las frecuencias musicales.
  - **Ola de mar**: los pilares forman ondas continuas que se propagan entre sí al ritmo del audio.

### Sonora System v2.0.0
- **Smart Audio Intelligence (procesamiento local):** estimación algorítmica de género musical, instrumentos predominantes, energía, cambios de intensidad, patrones acústicos y segmentos aproximados (introducción, verso, coro y otros).
- **Audio Enhancement Engine:** normalización inteligente de volumen, reproducción gapless, crossfade configurable y detección de silencios.
- **Contrato IPC y análisis compartido (`sonora-contract`):** `AudioVisualizationIntelligence` sin asignaciones innecesarias y soporte de snapshots de audio v2 para sincronización entre Sonora y Sonora System.

### Distribución y calidad en GitHub Releases
- Ejecución obligatoria de pruebas unitarias (`:sonora-contract`, `:sonora-system` y `:app`) antes de compilar los APK.
- Compilación automática de **`Sonora-debug.apk`** y **`SonoraSystem-debug.apk`** en variante Debug no depurable (`isDebuggable = false`, `BuildConfig.DEBUG = false`).
- Empaquetado e integridad verificada de **`Sonora-Apps-debug.zip`** con ambos APK adjunto directamente en GitHub Releases.
- Notas de lanzamiento publicadas automáticamente con cada actualización (`CHANGELOG.md` + lista de cambios de commits desde la versión anterior).
