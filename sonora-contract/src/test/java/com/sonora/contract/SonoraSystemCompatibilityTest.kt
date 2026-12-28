package com.sonora.contract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SonoraSystemCompatibilityTest {

  @Test
  fun `not installed disables video features cleanly`() {
    val report = SonoraSystemCompatibility.evaluate(
      isInstalled = false,
      installedVersionCode = null,
      installedVersionName = null,
      installedProtocolVersion = null,
      isSignatureValid = false,
    )
    assertEquals(SonoraSystemStatus.NOT_INSTALLED, report.status)
    assertFalse(report.canEnableVideoFeatures)
    assertFalse(report.isInstalled)
    assertFalse(report.needsUpdate)
  }

  @Test
  fun `installed compatible with valid signature enables video features`() {
    val report = SonoraSystemCompatibility.evaluate(
      isInstalled = true,
      installedVersionCode = 1L,
      installedVersionName = "1.0.0",
      installedProtocolVersion = SonoraSystemContract.PROTOCOL_VERSION,
      isSignatureValid = true,
    )
    assertEquals(SonoraSystemStatus.INSTALLED_COMPATIBLE, report.status)
    assertTrue(report.canEnableVideoFeatures)
    assertFalse(report.needsUpdate)
  }

  @Test
  fun `signature mismatch blocks integration even if version matches`() {
    val report = SonoraSystemCompatibility.evaluate(
      isInstalled = true,
      installedVersionCode = 1L,
      installedVersionName = "1.0.0",
      installedProtocolVersion = SonoraSystemContract.PROTOCOL_VERSION,
      isSignatureValid = false,
    )
    assertEquals(SonoraSystemStatus.SIGNATURE_MISMATCH, report.status)
    assertFalse(report.canEnableVideoFeatures)
  }

  @Test
  fun `older version marks incompatible and requests update`() {
    val report = SonoraSystemCompatibility.evaluate(
      isInstalled = true,
      installedVersionCode = 1L,
      installedVersionName = "0.9.0",
      installedProtocolVersion = 1,
      isSignatureValid = true,
      minSystemVersionCode = 2L,
      recommendedVersionCode = 2L,
      recommendedVersionName = "2.0.0",
    )
    assertEquals(SonoraSystemStatus.INCOMPATIBLE_TOO_OLD, report.status)
    assertFalse(report.canEnableVideoFeatures)
    assertTrue(report.needsUpdate)
  }

  @Test
  fun `newer unsupported version marks incompatible too new`() {
    val report = SonoraSystemCompatibility.evaluate(
      isInstalled = true,
      installedVersionCode = 5000L,
      installedVersionName = "9.0.0",
      installedProtocolVersion = 1,
      isSignatureValid = true,
      maxSystemVersionCode = 999L,
    )
    assertEquals(SonoraSystemStatus.INCOMPATIBLE_TOO_NEW, report.status)
    assertFalse(report.canEnableVideoFeatures)
  }

  @Test
  fun `protocol mismatch blocks integration and flags update`() {
    val report = SonoraSystemCompatibility.evaluate(
      isInstalled = true,
      installedVersionCode = 2L,
      installedVersionName = "1.1.0",
      installedProtocolVersion = 99,
      isSignatureValid = true,
    )
    assertEquals(SonoraSystemStatus.INCOMPATIBLE_PROTOCOL, report.status)
    assertFalse(report.canEnableVideoFeatures)
    assertTrue(report.needsUpdate)
  }

  @Test
  fun `compatible older minor version surfaces update available while staying usable`() {
    val report = SonoraSystemCompatibility.evaluate(
      isInstalled = true,
      installedVersionCode = 1L,
      installedVersionName = "1.0.0",
      installedProtocolVersion = 1,
      isSignatureValid = true,
      minSystemVersionCode = 1L,
      recommendedVersionCode = 2L,
      recommendedVersionName = "1.1.0",
    )
    assertEquals(SonoraSystemStatus.UPDATE_AVAILABLE, report.status)
    assertTrue(report.canEnableVideoFeatures)
    assertTrue(report.needsUpdate)
  }

  @Test
  fun `sha256 hex digest and normalization work deterministically`() {
    val digest = SonoraSignatureVerifier.sha256Hex("sonora".toByteArray())
    assertEquals(64, digest.length)
    val spaced = digest.chunked(2).joinToString(":")
    assertEquals(digest, SonoraSignatureVerifier.normalizeHex(spaced))
  }
}
