# GitHub Actions: Compilación y Releases de Sonora (Debug con `isDebuggable = false`)

> **No necesitas añadir el Android SDK a Sonora.** Los runners oficiales `ubuntu-latest` de GitHub Actions ya incluyen el Android SDK preinstalado y aceptan licencias / instalan componentes faltantes con `sdkmanager`.

El proyecto genera **únicamente APK Debug no depurables** (`isDebuggable = false`, `BuildConfig.DEBUG = false` y sin `android:debuggable="true"`). **No** se compilan variantes Release ni se requieren secretos de firma de producción (`RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`).

El repositorio incluye **dos workflows independientes**:

## 1. Compilación por actualización (`.github/workflows/build-apks.yml`)
- **Activación:** `push` a `main` / `master` o ejecución manual (`workflow_dispatch`).
- **Permisos:** `contents: read` (privilegios mínimos; **no** crea GitHub Releases).
- **Job `build-debug`:**
  - Restaura `debug.keystore` desde el secreto opcional `DEBUG_KEYSTORE_BASE64`, o desde `debug.keystore.base64` del repositorio, o genera uno temporal con `keytool`.
  - Ejecuta `./gradlew :app:bundleSonoraSystemDebugAsset :app:assembleDebug`.
  - Verifica `BuildConfig.DEBUG = false` en ambos módulos, ausencia de `android:debuggable="true"` en ambos manifiestos y presencia de `assets/Assistant Sonora/SonoraSystem.apk` dentro de `Sonora-debug.apk`.
  - Sube el artefacto **`Sonora-debug-apk`** (`Sonora-debug.apk` y `SonoraSystem-debug.apk`).

## 2. Publicación automática en GitHub Releases (`.github/workflows/release.yml`)
- **Activación:** **únicamente** al publicar una etiqueta Git `v*` (por ejemplo: `v1.0.0`, `v1.0.1`, `v1.1.0`).
- **Permisos:** `contents: read` a nivel global y `contents: write` **únicamente** en el job `publish-release`.
- **Jobs:**
  - `build-debug`: compila y verifica los APK Debug no depurables (`isDebuggable = false`).
  - `publish-release` (`needs: [build-debug]`): valida formato `vX.Y.Z`, evita sobrescribir Releases existentes, comprueba coherencia con `versionName` y `versionCode` en `app/build.gradle.kts`, crea la GitHub Release **publicada y visible** (`draft: false`, `prerelease: false`) con **`Sonora-debug.apk`** y **`SonoraSystem-debug.apk`** adjuntos directamente en **Releases**, y verifica tras publicar con `gh release view` que ambos archivos estén presentes.

## Secreto opcional para firma Debug estable

En **Settings → Secrets and variables → Actions → New repository secret**:

- `DEBUG_KEYSTORE_BASE64` *(opcional)*: keystore Debug fijo en Base64 para mantener la misma firma entre compilaciones y permitir actualizaciones sin desinstalar. Si no se define, el workflow usa `debug.keystore.base64` del repositorio.

## Publicar una nueva versión

1. Incrementa `versionCode` y actualiza `versionName` en `app/build.gradle.kts`.
2. Haz push de los cambios.
3. Crea y publica la etiqueta coincidente con `versionName`:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
