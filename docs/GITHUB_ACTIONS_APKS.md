# GitHub Actions: Compilación y Releases de Sonora

> **No necesitas añadir el Android SDK a Sonora.** Los runners oficiales `ubuntu-latest` de GitHub Actions ya incluyen el Android SDK preinstalado y aceptan licencias / instalan componentes faltantes con `sdkmanager`.

El repositorio incluye **dos workflows independientes**:

## 1. Compilación por actualización (`.github/workflows/build-apks.yml`)
- **Activación:** `push` a `main` / `master` o ejecución manual (`workflow_dispatch`).
- **Permisos:** `contents: read` (privilegios mínimos; **no** crea GitHub Releases).
- **Jobs:**
  - `build-debug`: compila **Sonora System** y **Sonora** en Debug (`isDebuggable = false`), verifica `BuildConfig.DEBUG = false` y ausencia de `android:debuggable="true"`, y sube el artefacto **`Sonora-debug-apk`** (`Sonora-debug.apk` y `SonoraSystem-debug.apk`).
  - `build-release`: si los secretos de firma de producción están configurados, compila y sube el artefacto **`Sonora-release-apk`** (`Sonora-release.apk` y `SonoraSystem-release.apk`). Si faltan secretos, emite un aviso claro sin generar un APK falso con clave temporal.

## 2. Publicación automática de versiones (`.github/workflows/release.yml`)
- **Activación:** **únicamente** al publicar una etiqueta Git `v*` (por ejemplo: `v1.0.0`, `v1.0.1`, `v1.1.0`).
- **Permisos:** `contents: write` (limitado solo a este workflow).
- **Validaciones antes de publicar:**
  1. La etiqueta cumple `vX.Y.Z` y **no** existe ya un Release con esa etiqueta.
  2. La etiqueta coincide exactamente con `versionName` en `app/build.gradle.kts` (`v1.0.0` ↔ `versionName = "1.0.0"`) y `versionCode >= 1`.
  3. Existen los secretos de firma Release de producción (`STORE_PASSWORD`, `KEY_PASSWORD` y `RELEASE_KEYSTORE_BASE64` o `my-upload-key.jks`).
- **Salida:** compila ambos APK (`isDebuggable = false`) y crea automáticamente una publicación oficial visible en **GitHub Releases** (`draft: false`, `prerelease: false`) con **`Sonora-debug.apk`** y **`Sonora-release.apk`** adjuntos directamente en **Releases** (no como borradores ni artefactos de Actions). Además verifica tras publicar que ambos archivos estén adjuntos. Si cualquier paso falla, **no** se publica ningún Release incompleto.

## GitHub Secrets requeridos para Release de producción

En **Settings → Secrets and variables → Actions → New repository secret**:

- `STORE_PASSWORD`: contraseña del keystore de producción.
- `KEY_PASSWORD`: contraseña de la clave `upload`.
- `RELEASE_KEYSTORE_BASE64`: keystore `.jks` de producción codificado en Base64 (recomendado para no depender de archivos en el repo).
- `DEBUG_KEYSTORE_BASE64` *(opcional)*: keystore Debug fijo para mantener firma estable entre compilaciones.

## Publicar una nueva versión

1. Incrementa `versionCode` y actualiza `versionName` en `app/build.gradle.kts`.
2. Haz push de los cambios.
3. Crea y publica la etiqueta coincidente con `versionName`:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
