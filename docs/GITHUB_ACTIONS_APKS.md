# Compilar y publicar APKs de Sonora en GitHub

> **No necesitas añadir el Android SDK a Sonora.** Los servidores `ubuntu-latest` de GitHub Actions ya traen el Android SDK preinstalado y Gradle descarga automáticamente lo que falte (como `compileSdk 36.1`).

El proyecto incluye el workflow automático `.github/workflows/build-apks.yml` que:

1. Prepara `debug.keystore` compartido para que **Sonora** y **Sonora System** queden firmados con exactamente la misma clave:
   - Usa el secret `DEBUG_KEYSTORE_BASE64` si lo configuras en GitHub.
   - Si no existe el secret, usa el archivo `debug.keystore.base64` del repositorio.
   - Si tampoco existe, genera un `debug.keystore` temporal con `keytool`.
2. Ejecuta `./gradlew :app:bundleSonoraSystemDebugAsset` para compilar **Sonora System** (`isDebuggable = false`) y copiarlo a `app/src/main/assets/Assistant Sonora/SonoraSystem.apk`.
3. Ejecuta `./gradlew :app:assembleDebug` para compilar **Sonora** (`isDebuggable = false`) con `SonoraSystem.apk` incluido sin comprimir.
4. Verifica automáticamente que `BuildConfig.DEBUG == false` en ambos módulos, que ningún manifiesto tenga `android:debuggable="true"` y que `SonoraSystem.apk` esté dentro de `app-debug.apk`.
5. Sube ambos APKs como artefactos del workflow y los **publica automáticamente en GitHub Releases**.

## Pasos en GitHub

1. **Habilitar permisos de escritura para Releases (solo una vez):**
   - Abre tu repositorio en GitHub → **Settings** → **Actions** → **General**.
   - En **Workflow permissions**, selecciona **Read and write permissions** y guarda.
2. **Subir el proyecto (push):**
   - Haz push a la rama `main` o `master` (o crea un tag como `v1.0.0`).
   - El workflow también puede ejecutarse manualmente en **Actions** → **Build Sonora & Sonora System APKs** → **Run workflow**.
3. **Descargar los APKs:**
   - Ve a la sección **Releases** del repositorio.
   - Descarga `app-debug.apk` (Sonora con `SonoraSystem.apk` embebido) y, si lo deseas por separado, `sonora-system-debug.apk`.
   - También quedan disponibles dentro de **Actions** en la sección **Artifacts** de cada ejecución.

## Nota sobre firma estable (opcional)

Para que futuras versiones compiladas en GitHub puedan actualizar una instalación previa sin desinstalarla:

1. Ve a **Settings** → **Secrets and variables** → **Actions** → **New repository secret**.
2. Crea el secret `DEBUG_KEYSTORE_BASE64` con el contenido de tu `debug.keystore.base64` en una sola línea.
