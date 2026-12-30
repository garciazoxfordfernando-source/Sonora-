# GitHub Actions: Compilación y Releases automáticas de Sonora (Debug con `isDebuggable = false`)

> **No necesitas añadir el Android SDK a Sonora.** Los runners oficiales `ubuntu-latest` de GitHub Actions ya incluyen el Android SDK preinstalado y aceptan licencias / instalan componentes faltantes con `sdkmanager`.

El proyecto genera y publica **únicamente APK Debug no depurables** (`isDebuggable = false`, `BuildConfig.DEBUG = false` y sin `android:debuggable="true"`). **No** se compilan variantes Release ni se requieren secretos de firma de producción (`RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`).

El repositorio incluye **dos workflows complementarios**:

## 1. Publicación automática por cada actualización (`.github/workflows/build-apks.yml`)
- **Activación:** cada `push` a `main` / `master` o ejecución manual (`workflow_dispatch`).
- **Permisos:** `contents: read` a nivel global y `contents: write` **únicamente** en el job `publish-release`.
- **Concurrencia:** `cancel-in-progress: false` para no perder lanzamientos si llegan varios pushes seguidos.
- **Jobs:**
  - `build-debug`: restaura `debug.keystore` (`DEBUG_KEYSTORE_BASE64` opcional → `debug.keystore.base64` del repo → `keytool`), ejecuta `./gradlew :app:bundleSonoraSystemDebugAsset :app:assembleDebug`, verifica `BuildConfig.DEBUG = false`, ausencia de `android:debuggable="true"` y presencia de `assets/Assistant Sonora/SonoraSystem.apk` dentro de `Sonora-debug.apk`, y guarda el artefacto `Sonora-debug-apk-<run_number>`.
  - `publish-release` (`needs: [build-debug]`): crea automáticamente una etiqueta única `v<versionName>-build.<run_number>` sobre el commit actualizado (sin sobrescribir Releases existentes) y publica una **GitHub Release visible y sin borrador** (`draft: false`, `prerelease: false`, `make_latest: "true"`) con **`Sonora-debug.apk`** y **`SonoraSystem-debug.apk`** adjuntos directamente en **Releases**, verificándolo después con `gh release view`.

## 2. Publicación por etiqueta de versión (`.github/workflows/release.yml`)
- **Activación:** al publicar una etiqueta Git `v*` (por ejemplo: `v1.0.0`, `v1.0.1`).
- **Comportamiento:** compila y publica los mismos APK Debug no depurables en GitHub Releases usando la etiqueta exacta `vX.Y.Z` (validando coherencia con `versionName` y `versionCode` en `app/build.gradle.kts`).

## Secreto opcional para firma Debug estable

En **Settings → Secrets and variables → Actions → New repository secret**:

- `DEBUG_KEYSTORE_BASE64` *(opcional)*: keystore Debug fijo en Base64 para mantener la misma firma entre compilaciones y permitir actualizaciones sin desinstalar. Si no se define, el workflow usa `debug.keystore.base64` del repositorio.
