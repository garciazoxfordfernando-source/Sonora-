package com.sonora.contract

/**
 * Política compartida de compatibilidad y estado entre Sonora y Sonora System.
 * Función pura comprobable mediante pruebas unitarias en JVM.
 */
enum class SonoraSystemStatus {
  NOT_INSTALLED,
  INSTALLED_COMPATIBLE,
  UPDATE_AVAILABLE,
  INCOMPATIBLE_TOO_OLD,
  INCOMPATIBLE_TOO_NEW,
  INCOMPATIBLE_PROTOCOL,
  SIGNATURE_MISMATCH,
  ERROR,
}

data class SonoraSystemCompatibilityReport(
  val status: SonoraSystemStatus,
  val isInstalled: Boolean,
  val isCompatible: Boolean,
  val isSignatureValid: Boolean,
  val installedVersionCode: Long? = null,
  val installedVersionName: String? = null,
  val installedProtocolVersion: Int? = null,
  val recommendedVersionName: String = SonoraSystemContract.RECOMMENDED_SYSTEM_VERSION_NAME,
  val recommendedVersionCode: Long = SonoraSystemContract.RECOMMENDED_SYSTEM_VERSION_CODE,
  val certSha256Hex: String? = null,
  val userMessage: String,
) {
  val canEnableVideoFeatures: Boolean
    get() = isInstalled && isCompatible && isSignatureValid

  val needsUpdate: Boolean
    get() =
      status == SonoraSystemStatus.UPDATE_AVAILABLE ||
        status == SonoraSystemStatus.INCOMPATIBLE_TOO_OLD ||
        status == SonoraSystemStatus.INCOMPATIBLE_PROTOCOL
}

object SonoraSystemCompatibility {

  fun evaluate(
    isInstalled: Boolean,
    installedVersionCode: Long?,
    installedVersionName: String?,
    installedProtocolVersion: Int?,
    isSignatureValid: Boolean,
    certSha256Hex: String? = null,
    minSystemVersionCode: Long = SonoraSystemContract.MIN_COMPATIBLE_SYSTEM_VERSION_CODE,
    maxSystemVersionCode: Long = SonoraSystemContract.MAX_COMPATIBLE_SYSTEM_VERSION_CODE,
    recommendedVersionCode: Long = SonoraSystemContract.RECOMMENDED_SYSTEM_VERSION_CODE,
    recommendedVersionName: String = SonoraSystemContract.RECOMMENDED_SYSTEM_VERSION_NAME,
    minProtocolVersion: Int = SonoraSystemContract.MIN_COMPATIBLE_PROTOCOL_VERSION,
    maxProtocolVersion: Int = SonoraSystemContract.MAX_COMPATIBLE_PROTOCOL_VERSION,
  ): SonoraSystemCompatibilityReport {
    if (!isInstalled) {
      return SonoraSystemCompatibilityReport(
        status = SonoraSystemStatus.NOT_INSTALLED,
        isInstalled = false,
        isCompatible = false,
        isSignatureValid = false,
        recommendedVersionName = recommendedVersionName,
        recommendedVersionCode = recommendedVersionCode,
        userMessage = "Sonora System no está instalado. Las funciones de vídeo están ocultas y Sonora sigue funcionando con normalidad.",
      )
    }

    if (!isSignatureValid) {
      return SonoraSystemCompatibilityReport(
        status = SonoraSystemStatus.SIGNATURE_MISMATCH,
        isInstalled = true,
        isCompatible = false,
        isSignatureValid = false,
        installedVersionCode = installedVersionCode,
        installedVersionName = installedVersionName,
        installedProtocolVersion = installedProtocolVersion,
        recommendedVersionName = recommendedVersionName,
        recommendedVersionCode = recommendedVersionCode,
        certSha256Hex = certSha256Hex,
        userMessage = "La firma del paquete Sonora System no coincide con la esperada. Por seguridad, la integración está deshabilitada.",
      )
    }

    val versionCode = installedVersionCode ?: 0L
    if (versionCode < minSystemVersionCode) {
      return SonoraSystemCompatibilityReport(
        status = SonoraSystemStatus.INCOMPATIBLE_TOO_OLD,
        isInstalled = true,
        isCompatible = false,
        isSignatureValid = true,
        installedVersionCode = versionCode,
        installedVersionName = installedVersionName,
        installedProtocolVersion = installedProtocolVersion,
        recommendedVersionName = recommendedVersionName,
        recommendedVersionCode = recommendedVersionCode,
        certSha256Hex = certSha256Hex,
        userMessage = "La versión instalada (${installedVersionName ?: versionCode}) es demasiado antigua. Actualiza Sonora System a $recommendedVersionName.",
      )
    }

    if (versionCode > maxSystemVersionCode) {
      return SonoraSystemCompatibilityReport(
        status = SonoraSystemStatus.INCOMPATIBLE_TOO_NEW,
        isInstalled = true,
        isCompatible = false,
        isSignatureValid = true,
        installedVersionCode = versionCode,
        installedVersionName = installedVersionName,
        installedProtocolVersion = installedProtocolVersion,
        recommendedVersionName = recommendedVersionName,
        recommendedVersionCode = recommendedVersionCode,
        certSha256Hex = certSha256Hex,
        userMessage = "La versión instalada (${installedVersionName ?: versionCode}) es más nueva que la soportada por esta versión de Sonora.",
      )
    }

    if (installedProtocolVersion != null &&
      (installedProtocolVersion < minProtocolVersion || installedProtocolVersion > maxProtocolVersion)
    ) {
      return SonoraSystemCompatibilityReport(
        status = SonoraSystemStatus.INCOMPATIBLE_PROTOCOL,
        isInstalled = true,
        isCompatible = false,
        isSignatureValid = true,
        installedVersionCode = versionCode,
        installedVersionName = installedVersionName,
        installedProtocolVersion = installedProtocolVersion,
        recommendedVersionName = recommendedVersionName,
        recommendedVersionCode = recommendedVersionCode,
        certSha256Hex = certSha256Hex,
        userMessage = "El protocolo IPC ($installedProtocolVersion) no es compatible con Sonora. Actualiza ambos componentes.",
      )
    }

    if (versionCode < recommendedVersionCode) {
      return SonoraSystemCompatibilityReport(
        status = SonoraSystemStatus.UPDATE_AVAILABLE,
        isInstalled = true,
        isCompatible = true,
        isSignatureValid = true,
        installedVersionCode = versionCode,
        installedVersionName = installedVersionName,
        installedProtocolVersion = installedProtocolVersion,
        recommendedVersionName = recommendedVersionName,
        recommendedVersionCode = recommendedVersionCode,
        certSha256Hex = certSha256Hex,
        userMessage = "Compatible con actualización recomendada a $recommendedVersionName.",
      )
    }

    return SonoraSystemCompatibilityReport(
      status = SonoraSystemStatus.INSTALLED_COMPATIBLE,
      isInstalled = true,
      isCompatible = true,
      isSignatureValid = true,
      installedVersionCode = versionCode,
      installedVersionName = installedVersionName,
      installedProtocolVersion = installedProtocolVersion,
      recommendedVersionName = recommendedVersionName,
      recommendedVersionCode = recommendedVersionCode,
      certSha256Hex = certSha256Hex,
      userMessage = "Sonora System ${installedVersionName ?: versionCode} está instalado y es compatible.",
    )
  }
}
