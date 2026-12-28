package com.sonora.contract

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * Verificación estricta de identidad y certificado de firma entre Sonora y Sonora System.
 * Nunca confía únicamente en el nombre de paquete.
 */
object SonoraSignatureVerifier {

  data class VerificationResult(
    val packageInstalled: Boolean,
    val isSignatureValid: Boolean,
    val certSha256Hex: String?,
    val versionCode: Long?,
    val versionName: String?,
  )

  fun verifyPackage(
    context: Context,
    targetPackageName: String,
    expectedPinnedSha256: String = SonoraSystemContract.PINNED_RELEASE_CERT_SHA256,
  ): VerificationResult {
    val pm = context.packageManager
    val targetInfo = getPackageInfoWithSignatures(pm, targetPackageName)
      ?: return VerificationResult(
        packageInstalled = false,
        isSignatureValid = false,
        certSha256Hex = null,
        versionCode = null,
        versionName = null,
      )

    val targetDigests = extractCertSha256Digests(targetInfo)
    val primaryDigest = targetDigests.firstOrNull()
    val versionCode =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) targetInfo.longVersionCode
      else @Suppress("DEPRECATION") targetInfo.versionCode.toLong()

    val valid =
      if (expectedPinnedSha256.isNotBlank()) {
        val normalizedPinned = normalizeHex(expectedPinnedSha256)
        targetDigests.any { normalizeHex(it) == normalizedPinned }
      } else {
        // Sin pin estático de release, exige coincidencia de certificado con la app anfitriona.
        val selfInfo = getPackageInfoWithSignatures(pm, context.packageName)
        val selfDigests = if (selfInfo != null) extractCertSha256Digests(selfInfo) else emptySet()
        targetDigests.isNotEmpty() && selfDigests.isNotEmpty() && targetDigests.any { it in selfDigests }
      }

    return VerificationResult(
      packageInstalled = true,
      isSignatureValid = valid,
      certSha256Hex = primaryDigest,
      versionCode = versionCode,
      versionName = targetInfo.versionName,
    )
  }

  fun verifyCallingUid(
    context: Context,
    callingUid: Int,
    expectedPackageName: String,
    expectedPinnedSha256: String = SonoraSystemContract.PINNED_RELEASE_CERT_SHA256,
  ): Boolean {
    if (callingUid == android.os.Process.myUid()) return true
    val packages = context.packageManager.getPackagesForUid(callingUid) ?: return false
    if (expectedPackageName !in packages) return false
    return verifyPackage(context, expectedPackageName, expectedPinnedSha256).isSignatureValid
  }

  fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    val sb = StringBuilder(digest.size * 2)
    for (b in digest) {
      val v = b.toInt() and 0xFF
      sb.append(HEX_CHARS[v ushr 4])
      sb.append(HEX_CHARS[v and 0x0F])
    }
    return sb.toString()
  }

  fun normalizeHex(input: String): String =
    input.replace(":", "").replace(" ", "").uppercase()

  private fun getPackageInfoWithSignatures(pm: PackageManager, packageName: String): PackageInfo? {
    return runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
      } else {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
      }
    }.getOrNull()
  }

  private fun extractCertSha256Digests(info: PackageInfo): Set<String> {
    val signatures =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val signingInfo = info.signingInfo ?: return emptySet()
        if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
        else signingInfo.signingCertificateHistory
      } else {
        @Suppress("DEPRECATION")
        info.signatures
      } ?: return emptySet()

    return signatures.mapTo(mutableSetOf()) { sig -> sha256Hex(sig.toByteArray()) }
  }

  private val HEX_CHARS = "0123456789ABCDEF".toCharArray()
}
