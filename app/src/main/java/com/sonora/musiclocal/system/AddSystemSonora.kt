package com.sonora.musiclocal.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import androidx.core.content.FileProvider
import com.sonora.contract.SonoraSignatureVerifier
import com.sonora.contract.SonoraSystemCompatibility
import com.sonora.contract.SonoraSystemContract
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Estado del componente **Add System Sonora** al localizar, extraer y verificar
 * el APK integrado en `app/src/main/assets/Assistant Sonora/SonoraSystem.apk`.
 */
enum class AddSystemSonoraStatus {
  CHECKING,
  ASSET_MISSING,
  INSUFFICIENT_SPACE,
  INVALID_OR_CORRUPT_APK,
  WRONG_PACKAGE,
  SIGNATURE_MISMATCH,
  INCOMPATIBLE_VERSION,
  READY_TO_INSTALL,
  UPDATE_AVAILABLE,
  UP_TO_DATE,
  INSTALL_PERMISSION_REQUIRED,
  INSTALL_CANCELLED,
  INSTALL_FAILED,
  INSTALL_SUCCEEDED,
}

data class AddSystemSonoraReport(
  val status: AddSystemSonoraStatus,
  val assetPath: String = AddSystemSonora.ASSET_APK_PATH,
  val assetExists: Boolean = false,
  val extractedApkFile: File? = null,
  val apkSizeBytes: Long = 0L,
  val sha256Hex: String? = null,
  val packageName: String? = null,
  val bundledVersionCode: Long? = null,
  val bundledVersionName: String? = null,
  val installedVersionCode: Long? = null,
  val installedVersionName: String? = null,
  val isSignatureValid: Boolean = false,
  val isCompatibleWithSonora: Boolean = false,
  val canRequestInstall: Boolean = false,
  val userMessage: String,
) {
  val canLaunchInstaller: Boolean
    get() =
      extractedApkFile != null &&
        extractedApkFile.exists() &&
        isSignatureValid &&
        isCompatibleWithSonora &&
        packageName == SonoraSystemContract.SYSTEM_PACKAGE_NAME &&
        (status == AddSystemSonoraStatus.READY_TO_INSTALL ||
          status == AddSystemSonoraStatus.UPDATE_AVAILABLE ||
          status == AddSystemSonoraStatus.INSTALL_CANCELLED ||
          status == AddSystemSonoraStatus.INSTALL_FAILED ||
          status == AddSystemSonoraStatus.INSTALL_PERMISSION_REQUIRED)
}

/**
 * Abstracción verificable para pruebas unitarias y Robolectric de la inspección del archivo APK.
 */
data class ParsedApkArchive(
  val packageName: String?,
  val versionCode: Long?,
  val versionName: String?,
  val certSha256Digests: Set<String>,
)

interface ApkArchiveInspector {
  fun inspectArchive(apkFile: File): ParsedApkArchive?
  fun getHostCertSha256Digests(): Set<String>
  fun getAvailableStorageBytes(dir: File): Long
  fun canRequestPackageInstalls(): Boolean
}

class AndroidApkArchiveInspector(private val context: Context) : ApkArchiveInspector {
  private val pm: PackageManager = context.packageManager

  override fun inspectArchive(apkFile: File): ParsedApkArchive? {
    val flags =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        PackageManager.GET_SIGNING_CERTIFICATES
      } else {
        @Suppress("DEPRECATION")
        PackageManager.GET_SIGNATURES
      }
    val info: PackageInfo =
      runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
          @Suppress("DEPRECATION")
          pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
        }
      }.getOrNull() ?: return null

    val verCode =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode
      else @Suppress("DEPRECATION") info.versionCode.toLong()

    val digests = extractCertDigests(info)
    return ParsedApkArchive(
      packageName = info.packageName,
      versionCode = verCode,
      versionName = info.versionName,
      certSha256Digests = digests,
    )
  }

  override fun getHostCertSha256Digests(): Set<String> {
    val info =
      runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
          @Suppress("DEPRECATION")
          pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
      }.getOrNull() ?: return emptySet()
    return extractCertDigests(info)
  }

  override fun getAvailableStorageBytes(dir: File): Long =
    runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(0L)

  override fun canRequestPackageInstalls(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      runCatching { pm.canRequestPackageInstalls() }.getOrDefault(false)
    } else {
      true
    }

  private fun extractCertDigests(info: PackageInfo): Set<String> {
    val sigs =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val signingInfo = info.signingInfo ?: return emptySet()
        if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
        else signingInfo.signingCertificateHistory
      } else {
        @Suppress("DEPRECATION")
        info.signatures
      } ?: return emptySet()
    return sigs.mapTo(mutableSetOf()) { SonoraSignatureVerifier.sha256Hex(it.toByteArray()) }
  }
}

/**
 * Componente **Add System Sonora**:
 * Localiza, extrae a almacenamiento privado temporal, verifica integridad (SHA-256),
 * identidad de paquete, certificado de firma, versión y compatibilidad del APK integrado en:
 * `app/src/main/assets/Assistant Sonora/SonoraSystem.apk`
 *
 * Entrega el APK únicamente mediante FileProvider (`content://`) al instalador oficial de Android.
 * Nunca realiza instalaciones silenciosas ni sustituye el recurso por descargas externas.
 */
class AddSystemSonora(
  private val context: Context,
  private val archiveInspector: ApkArchiveInspector = AndroidApkArchiveInspector(context.applicationContext),
  private val expectedPinnedCertSha256: String = SonoraSystemContract.PINNED_RELEASE_CERT_SHA256,
) {
  private val appContext = context.applicationContext

  fun inspectBundledApk(
    installedVersionCode: Long? = null,
    installedVersionName: String? = null,
    assetPath: String = ASSET_APK_PATH,
  ): AddSystemSonoraReport {
    val extractDir = File(appContext.cacheDir, PRIVATE_EXTRACT_DIR)
    val tempFile = File(extractDir, EXTRACTED_APK_FILENAME)

    // 1. Verificar existencia del asset integrado en la ruta exacta
    val assetStream =
      runCatching { appContext.assets.open(assetPath) }.getOrNull()
        ?: return AddSystemSonoraReport(
          status = AddSystemSonoraStatus.ASSET_MISSING,
          assetPath = assetPath,
          assetExists = false,
          installedVersionCode = installedVersionCode,
          installedVersionName = installedVersionName,
          userMessage = "APK no encontrado en la ubicación interna configurada (assets/$assetPath).",
        )

    // 2. Comprobar espacio disponible en almacenamiento privado antes de extraer
    if (!extractDir.exists()) extractDir.mkdirs()
    val estimatedSize = runCatching { assetStream.available().toLong() }.getOrDefault(0L)
    val availableBytes = archiveInspector.getAvailableStorageBytes(extractDir)
    val requiredBytes = (estimatedSize * 2L).coerceAtLeast(MIN_REQUIRED_BYTES)
    if (availableBytes in 1L until requiredBytes) {
      runCatching { assetStream.close() }
      return AddSystemSonoraReport(
        status = AddSystemSonoraStatus.INSUFFICIENT_SPACE,
        assetExists = true,
        installedVersionCode = installedVersionCode,
        installedVersionName = installedVersionName,
        userMessage = "Espacio insuficiente en el almacenamiento interno para preparar Sonora System.",
      )
    }

    // 3. Extraer copia temporal al almacenamiento privado sin alterar el asset original y calcular SHA-256
    val sha256Hex: String
    val extractedSize: Long
    try {
      val digest = MessageDigest.getInstance("SHA-256")
      val staging = File(extractDir, "$EXTRACTED_APK_FILENAME.tmp")
      var total = 0L
      assetStream.use { input ->
        FileOutputStream(staging).use { output ->
          val buffer = ByteArray(16 * 1024)
          while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
            digest.update(buffer, 0, read)
            total += read
          }
          output.fd.sync()
        }
      }
      if (total <= 0L) {
        staging.delete()
        return AddSystemSonoraReport(
          status = AddSystemSonoraStatus.INVALID_OR_CORRUPT_APK,
          assetExists = true,
          installedVersionCode = installedVersionCode,
          installedVersionName = installedVersionName,
          userMessage = "El APK integrado está vacío o dañado.",
        )
      }
      if (tempFile.exists()) tempFile.delete()
      if (!staging.renameTo(tempFile)) {
        staging.copyTo(tempFile, overwrite = true)
        staging.delete()
      }
      extractedSize = total
      sha256Hex = digest.digest().joinToString("") { "%02X".format(it) }
    } catch (_: Throwable) {
      runCatching { tempFile.delete() }
      return AddSystemSonoraReport(
        status = AddSystemSonoraStatus.INVALID_OR_CORRUPT_APK,
        assetExists = true,
        installedVersionCode = installedVersionCode,
        installedVersionName = installedVersionName,
        userMessage = "No se pudo extraer ni verificar la integridad del APK integrado.",
      )
    }

    return validateExtractedApk(
      tempFile = tempFile,
      extractedSize = extractedSize,
      sha256Hex = sha256Hex,
      installedVersionCode = installedVersionCode,
      installedVersionName = installedVersionName,
    )
  }

  internal fun validateExtractedApk(
    tempFile: File,
    extractedSize: Long,
    sha256Hex: String,
    installedVersionCode: Long? = null,
    installedVersionName: String? = null,
  ): AddSystemSonoraReport {
    // 4. Inspeccionar estructura del archivo APK (corrupto / inválido)
    val parsed =
      archiveInspector.inspectArchive(tempFile)
        ?: return AddSystemSonoraReport(
          status = AddSystemSonoraStatus.INVALID_OR_CORRUPT_APK,
          assetExists = true,
          extractedApkFile = null,
          apkSizeBytes = extractedSize,
          sha256Hex = sha256Hex,
          installedVersionCode = installedVersionCode,
          installedVersionName = installedVersionName,
          userMessage = "El archivo SonoraSystem.apk está dañado o no es un APK válido de Android.",
        )

    // 5. Verificar identidad exacta del paquete
    if (parsed.packageName != SonoraSystemContract.SYSTEM_PACKAGE_NAME) {
      return AddSystemSonoraReport(
        status = AddSystemSonoraStatus.WRONG_PACKAGE,
        assetExists = true,
        apkSizeBytes = extractedSize,
        sha256Hex = sha256Hex,
        packageName = parsed.packageName,
        bundledVersionCode = parsed.versionCode,
        bundledVersionName = parsed.versionName,
        installedVersionCode = installedVersionCode,
        installedVersionName = installedVersionName,
        userMessage = "Paquete inválido (${parsed.packageName ?: "desconocido"}). " +
          "Se esperaba ${SonoraSystemContract.SYSTEM_PACKAGE_NAME}.",
      )
    }

    // 6. Verificar certificado de firma (pin de release o firma coincidente con Sonora)
    val signatureValid =
      if (expectedPinnedCertSha256.isNotBlank()) {
        val normPin = SonoraSignatureVerifier.normalizeHex(expectedPinnedCertSha256)
        parsed.certSha256Digests.any { SonoraSignatureVerifier.normalizeHex(it) == normPin }
      } else {
        val hostDigests = archiveInspector.getHostCertSha256Digests()
        parsed.certSha256Digests.isNotEmpty() &&
          hostDigests.isNotEmpty() &&
          parsed.certSha256Digests.any { it in hostDigests }
      }

    if (!signatureValid) {
      return AddSystemSonoraReport(
        status = AddSystemSonoraStatus.SIGNATURE_MISMATCH,
        assetExists = true,
        apkSizeBytes = extractedSize,
        sha256Hex = sha256Hex,
        packageName = parsed.packageName,
        bundledVersionCode = parsed.versionCode,
        bundledVersionName = parsed.versionName,
        installedVersionCode = installedVersionCode,
        installedVersionName = installedVersionName,
        isSignatureValid = false,
        userMessage = "La firma del APK integrado no coincide con la de Sonora. " +
          "Instalación bloqueada por seguridad.",
      )
    }

    // 7. Evaluar compatibilidad con la matriz de versiones de Sonora
    val compatibility =
      SonoraSystemCompatibility.evaluate(
        isInstalled = true,
        installedVersionCode = parsed.versionCode,
        installedVersionName = parsed.versionName,
        installedProtocolVersion = SonoraSystemContract.PROTOCOL_VERSION,
        isSignatureValid = true,
      )
    if (!compatibility.isCompatible) {
      return AddSystemSonoraReport(
        status = AddSystemSonoraStatus.INCOMPATIBLE_VERSION,
        assetExists = true,
        apkSizeBytes = extractedSize,
        sha256Hex = sha256Hex,
        packageName = parsed.packageName,
        bundledVersionCode = parsed.versionCode,
        bundledVersionName = parsed.versionName,
        installedVersionCode = installedVersionCode,
        installedVersionName = installedVersionName,
        isSignatureValid = true,
        isCompatibleWithSonora = false,
        userMessage = "El APK integrado (${parsed.versionName ?: parsed.versionCode}) no es compatible " +
          "con esta versión de Sonora.",
      )
    }

    // 8. Comparar versión instalada vs versión incluida en assets y verificar permiso de instalación
    val bundledCode = parsed.versionCode ?: 0L
    val canInstall = archiveInspector.canRequestPackageInstalls()
    val status =
      when {
        installedVersionCode != null && bundledCode <= installedVersionCode ->
          AddSystemSonoraStatus.UP_TO_DATE
        !canInstall ->
          AddSystemSonoraStatus.INSTALL_PERMISSION_REQUIRED
        installedVersionCode != null && bundledCode > installedVersionCode ->
          AddSystemSonoraStatus.UPDATE_AVAILABLE
        else ->
          AddSystemSonoraStatus.READY_TO_INSTALL
      }

    val message =
      when (status) {
        AddSystemSonoraStatus.UP_TO_DATE ->
          "Sonora System ${installedVersionName ?: installedVersionCode} ya está actualizado con el componente integrado."
        AddSystemSonoraStatus.INSTALL_PERMISSION_REQUIRED ->
          "APK verificado (v${parsed.versionName ?: bundledCode}). Concede el permiso «Instalar apps desconocidas» para continuar con el instalador oficial de Android."
        AddSystemSonoraStatus.UPDATE_AVAILABLE ->
          "Actualización disponible en Add System Sonora: v${installedVersionName ?: installedVersionCode} → v${parsed.versionName ?: bundledCode}."
        else ->
          "APK verificado y listo para instalar mediante el instalador oficial de Android (v${parsed.versionName ?: bundledCode})."
      }

    return AddSystemSonoraReport(
      status = status,
      assetExists = true,
      extractedApkFile = tempFile,
      apkSizeBytes = extractedSize,
      sha256Hex = sha256Hex,
      packageName = parsed.packageName,
      bundledVersionCode = bundledCode,
      bundledVersionName = parsed.versionName,
      installedVersionCode = installedVersionCode,
      installedVersionName = installedVersionName,
      isSignatureValid = true,
      isCompatibleWithSonora = true,
      canRequestInstall = canInstall,
      userMessage = message,
    )
  }

  /**
   * Construye el Intent oficial del instalador de paquetes de Android usando `FileProvider`
   * y permisos temporales de lectura `content://`. Nunca realiza instalaciones silenciosas.
   */
  fun createOfficialInstallIntent(apkFile: File): Intent {
    val contentUri: Uri =
      FileProvider.getUriForFile(
        appContext,
        "${appContext.packageName}.fileprovider",
        apkFile,
      )
    return Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(contentUri, APK_MIME_TYPE)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      putExtra(Intent.EXTRA_RETURN_RESULT, true)
    }
  }

  fun createUnknownSourcesPermissionIntent(): Intent =
    Intent(
      Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
      Uri.parse("package:${appContext.packageName}"),
    )

  fun cleanupExtractedApk() {
    runCatching {
      File(appContext.cacheDir, PRIVATE_EXTRACT_DIR).deleteRecursively()
    }
  }

  companion object {
    const val ASSET_FOLDER_NAME = "Assistant Sonora"
    const val ASSET_APK_FILENAME = "SonoraSystem.apk"
    const val ASSET_APK_PATH = "$ASSET_FOLDER_NAME/$ASSET_APK_FILENAME"
    const val PRIVATE_EXTRACT_DIR = "assistant_sonora"
    const val EXTRACTED_APK_FILENAME = "SonoraSystem.apk"
    const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    const val MIN_REQUIRED_BYTES = 16L * 1024L * 1024L
  }
}
