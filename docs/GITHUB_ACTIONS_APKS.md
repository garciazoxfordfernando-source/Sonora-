# GitHub Actions: Compilación y Releases de Sonora

> **No necesitas añadir el Android SDK a Sonora.** Los runners oficiales `ubuntu-latest` de GitHub Actions ya incluyen el Android SDK preinstalado y aceptan licencias / instalan componentes faltantes con `sdkmanager`.

El repositorio incluye **dos workflows independientes**:

## 1. Compilación por actualización (`.github/workflows/build-apks.yml`)
- **Activación:** `push` a `main` / `master` o ejecución manual (`workflow_dispatch`).
- **Permisos:** `contents: read` (privilegios mínimos; **no** crea GitHub Releases).
- **Jobs independientes:**
  - `build-debug`: compila **Sonora System** y **Sonora** en Debug (`isDebuggable = false`, `BuildConfig.DEBUG = false`, sin `android:debuggable="true"`), y sube el artefacto **`Sonora-debug-apk`** (`Sonora-debug.apk` y `SonoraSystem-debug.apk`).
  - `build-release`: exige obligatoriamente los 3 secretos (`RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`). Si falta alguno, muestra exactamente cuál falta y marca el job como **fallido** (sin generar APK temporal ni sin firma), permitiendo que `build-debug` termine y publique su artefacto. Si están todos, decodifica el keystore en un archivo temporal protegido (`chmod 600` fuera del repo), compila Release (`isDebuggable = false`), borra el temporal (`if: always()`) y sube **`Sonora-release-apk`**.

## 2. Publicación oficial en GitHub Releases (`.github/workflows/release.yml`)
- **Activación:** **únicamente** al publicar una etiqueta Git `v*` (por ejemplo: `v1.0.0`, `v1.0.1`, `v1.1.0`).
- **Permisos:** `contents: read` a nivel global y `contents: write` **únicamente** en el job `publish-release`.
- **Jobs:**
  - `build-debug`: compila los APK Debug (`isDebuggable = false`) como respaldo descargable aunque falte la firma Release.
  - `build-release`: verifica los 3 secretos obligatorios, decodifica el keystore en archivo temporal protegido, compila Release firmado (`isDebuggable = false`) y limpia el temporal al finalizar. Si falta cualquier secreto, falla mostrando cuáles faltan.
  - `publish-release` (`needs: [build-debug, build-release]`): solo se ejecuta si **ambos** jobs tuvieron éxito. Valida formato `vX.Y.Z`, evita sobrescribir Releases existentes, comprueba coherencia con `versionName` y `versionCode` en `app/build.gradle.kts`, crea la GitHub Release **publicada y visible** (`draft: false`, `prerelease: false`) con **`Sonora-debug.apk`** y **`Sonora-release.apk`** adjuntos directamente en **Releases**, y verifica tras publicar con `gh release view` que ambos archivos estén presentes.

## GitHub Secrets obligatorios para firma Release

En **Settings → Secrets and variables → Actions → New repository secret**:

- `RELEASE_KEYSTORE_BASE64`: archivo keystore `.jks` de producción codificado en Base64 (mantenlo estable entre versiones para permitir actualizaciones en Android).
- `STORE_PASSWORD`: contraseña del keystore.
- `KEY_PASSWORD`: contraseña de la clave privada (`upload`).
- `DEBUG_KEYSTORE_BASE64` *(opcional)*: keystore Debug fijo para mantener firma estable en compilaciones Debug.

## Publicar una nueva versión

1. Incrementa `versionCode` y actualiza `versionName` en `app/build.gradle.kts`.
2. Haz push de los cambios.
3. Crea y publica la etiqueta coincidente con `versionName`:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
