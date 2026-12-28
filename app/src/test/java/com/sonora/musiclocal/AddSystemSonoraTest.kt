package com.sonora.musiclocal

import android.content.Context
import android.content.Intent
import android.content.res.AssetManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.sonora.contract.SonoraSystemContract
import com.sonora.musiclocal.system.AddSystemSonora
import com.sonora.musiclocal.system.AddSystemSonoraStatus
import com.sonora.musiclocal.system.ApkArchiveInspector
import com.sonora.musiclocal.system.ParsedApkArchive
import com.sonora.musiclocal.system.SonoraSystemManager
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AddSystemSonoraTest {

  private class FakeInspector(
    private val parsed: ParsedApkArchive? = null,
    private val hostDigests: Set<String> = setOf("AABBCC"),
    private val availableBytes: Long = 200L * 1024L * 1024L,
    private val canInstall: Boolean = true,
  ) : ApkArchiveInspector {
    override fun inspectArchive(apkFile: File): ParsedApkArchive? = parsed
    override fun getHostCertSha256Digests(): Set<String> = hostDigests
    override fun getAvailableStorageBytes(dir: File): Long = availableBytes
    override fun canRequestPackageInstalls(): Boolean = canInstall
  }

  private fun baseContext(): Context = ApplicationProvider.getApplicationContext()

  private fun writeMockAssetViaContext(context: Context, bytes: ByteArray): Context {
    // Wrap getAssets() using reflection-free helper? Robolectric uses real AssetManager,
    // so we test ASSET_MISSING directly on real assets AND test extraction/validation logic
    // directly with a ContextWrapper? AssetManager is final in Android, so we expose
    // the exact asset path constant & test real missing asset + full pipeline with real file staging.
    return context
  }

  @Test
  fun `exact asset path matches required Assistant Sonora folder and SonoraSystem apk name`() {
    assertEquals("Assistant Sonora/SonoraSystem.apk", AddSystemSonora.ASSET_APK_PATH)
    assertEquals("Assistant Sonora", AddSystemSonora.ASSET_FOLDER_NAME)
    assertEquals("SonoraSystem.apk", AddSystemSonora.ASSET_APK_FILENAME)
  }

  @Test
  fun `missing bundled apk reports ASSET_MISSING cleanly without external download`() {
    val ctx = baseContext()
    val component = AddSystemSonora(ctx, FakeInspector())
    val report = component.inspectBundledApk(assetPath = "Assistant Sonora/NoExiste.apk")
    assertEquals(AddSystemSonoraStatus.ASSET_MISSING, report.status)
    assertFalse(report.assetExists)
    assertFalse(report.canLaunchInstaller)
  }

  @Test
  fun `bundled non-debuggable SonoraSystem apk exists in configured assets path and extracts cleanly`() {
    val ctx = baseContext()
    val component = AddSystemSonora(
      ctx,
      FakeInspector(
        parsed = ParsedApkArchive(SonoraSystemContract.SYSTEM_PACKAGE_NAME, 1L, "1.0.0", setOf("AABBCC")),
        hostDigests = setOf("AABBCC"),
        canInstall = true,
      ),
    )
    val report = component.inspectBundledApk()
    assertTrue(report.assetExists)
    assertTrue(report.apkSizeBytes > 0L)
    assertNotNull(report.extractedApkFile)
    assertTrue(report.extractedApkFile!!.exists())
    assertEquals(AddSystemSonoraStatus.READY_TO_INSTALL, report.status)
    assertTrue(report.canLaunchInstaller)
    component.cleanupExtractedApk()
  }

  @Test
  fun `unknown sources permission intent targets Settings ACTION_MANAGE_UNKNOWN_APP_SOURCES`() {
    val ctx = baseContext()
    val component = AddSystemSonora(ctx, FakeInspector(canInstall = false))
    val intent = component.createUnknownSourcesPermissionIntent()
    assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, intent.action)
    assertEquals("package:${ctx.packageName}", intent.dataString)
  }

  @Test
  fun `official install intent uses content FileProvider URI with temporary read grant`() {
    val ctx = baseContext()
    val extractDir = File(ctx.cacheDir, AddSystemSonora.PRIVATE_EXTRACT_DIR).apply { mkdirs() }
    val apk = File(extractDir, AddSystemSonora.EXTRACTED_APK_FILENAME).apply {
      writeBytes("fake-apk-bytes".toByteArray())
    }
    val component = AddSystemSonora(ctx, FakeInspector())
    val intent = component.createOfficialInstallIntent(apk)
    assertEquals(Intent.ACTION_VIEW, intent.action)
    assertEquals(AddSystemSonora.APK_MIME_TYPE, intent.type)
    assertEquals("content", intent.data?.scheme)
    assertTrue((intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    assertTrue(intent.getBooleanExtra(Intent.EXTRA_RETURN_RESULT, false))
    apk.delete()
  }

  @Test
  fun `sonora system manager tracks confirmed cancelled and failed install results`() {
    val ctx = baseContext()
    val manager = SonoraSystemManager(ctx)

    manager.onInstallFlowResult(isConfirmedOk = false)
    assertEquals(AddSystemSonoraStatus.INSTALL_CANCELLED, manager.bundledApkReport.value.status)

    manager.onInstallFlowResult(isConfirmedOk = false, errorDetail = "Espacio insuficiente")
    assertEquals(AddSystemSonoraStatus.INSTALL_FAILED, manager.bundledApkReport.value.status)
    assertEquals("Espacio insuficiente", manager.statusNotice.value)

    manager.onInstallFlowResult(isConfirmedOk = true)
    assertNotNull(manager.statusNotice.value)
    assertTrue(manager.statusNotice.value!!.contains("completada", ignoreCase = true))
    manager.dispose()
  }

  @Test
  fun `validateExtractedApk enforces corrupt wrong-package signature-mismatch incompatible permission and update branches`() {
    val ctx = baseContext()
    val fakeApk = File.createTempFile("sonora_validate", ".apk").apply {
      writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
      deleteOnExit()
    }

    // APK corrupto
    val corrupt = AddSystemSonora(ctx, FakeInspector(parsed = null))
      .validateExtractedApk(fakeApk, fakeApk.length(), "DEAD")
    assertEquals(AddSystemSonoraStatus.INVALID_OR_CORRUPT_APK, corrupt.status)
    assertFalse(corrupt.canLaunchInstaller)

    // Paquete incorrecto
    val wrongPkg = AddSystemSonora(
      ctx,
      FakeInspector(
        parsed = ParsedApkArchive("com.malicious.fake", 1L, "1.0.0", setOf("AABBCC"))
      ),
    ).validateExtractedApk(fakeApk, fakeApk.length(), "DEAD")
    assertEquals(AddSystemSonoraStatus.WRONG_PACKAGE, wrongPkg.status)
    assertFalse(wrongPkg.canLaunchInstaller)

    // Firma incorrecta
    val badSig = AddSystemSonora(
      ctx,
      FakeInspector(
        parsed = ParsedApkArchive(SonoraSystemContract.SYSTEM_PACKAGE_NAME, 1L, "1.0.0", setOf("FFFFFF")),
        hostDigests = setOf("AABBCC"),
      ),
    ).validateExtractedApk(fakeApk, fakeApk.length(), "DEAD")
    assertEquals(AddSystemSonoraStatus.SIGNATURE_MISMATCH, badSig.status)
    assertFalse(badSig.canLaunchInstaller)

    // Versión incompatible (> MAX_COMPATIBLE_SYSTEM_VERSION_CODE)
    val incompatible = AddSystemSonora(
      ctx,
      FakeInspector(
        parsed = ParsedApkArchive(SonoraSystemContract.SYSTEM_PACKAGE_NAME, 9999L, "99.0.0", setOf("AABBCC")),
        hostDigests = setOf("AABBCC"),
      ),
    ).validateExtractedApk(fakeApk, fakeApk.length(), "DEAD")
    assertEquals(AddSystemSonoraStatus.INCOMPATIBLE_VERSION, incompatible.status)
    assertFalse(incompatible.canLaunchInstaller)

    // Permiso de fuentes desconocidas faltante
    val noPerm = AddSystemSonora(
      ctx,
      FakeInspector(
        parsed = ParsedApkArchive(SonoraSystemContract.SYSTEM_PACKAGE_NAME, 1L, "1.0.0", setOf("AABBCC")),
        hostDigests = setOf("AABBCC"),
        canInstall = false,
      ),
    ).validateExtractedApk(fakeApk, fakeApk.length(), "DEAD")
    assertEquals(AddSystemSonoraStatus.INSTALL_PERMISSION_REQUIRED, noPerm.status)
    assertTrue(noPerm.canLaunchInstaller)

    // Listo para instalar (no instalado previamente)
    val ready = AddSystemSonora(
      ctx,
      FakeInspector(
        parsed = ParsedApkArchive(SonoraSystemContract.SYSTEM_PACKAGE_NAME, 1L, "1.0.0", setOf("AABBCC")),
        hostDigests = setOf("AABBCC"),
        canInstall = true,
      ),
    ).validateExtractedApk(fakeApk, fakeApk.length(), "DEAD")
    assertEquals(AddSystemSonoraStatus.READY_TO_INSTALL, ready.status)
    assertTrue(ready.canLaunchInstaller)

    // Actualización disponible (instalado v1, integrado v2)
    val update = AddSystemSonora(
      ctx,
      FakeInspector(
        parsed = ParsedApkArchive(SonoraSystemContract.SYSTEM_PACKAGE_NAME, 2L, "1.1.0", setOf("AABBCC")),
        hostDigests = setOf("AABBCC"),
        canInstall = true,
      ),
    ).validateExtractedApk(fakeApk, fakeApk.length(), "DEAD", installedVersionCode = 1L, installedVersionName = "1.0.0")
    assertEquals(AddSystemSonoraStatus.UPDATE_AVAILABLE, update.status)
    assertTrue(update.canLaunchInstaller)

    // Ya actualizado (instalado v2, integrado v2)
    val upToDate = AddSystemSonora(
      ctx,
      FakeInspector(
        parsed = ParsedApkArchive(SonoraSystemContract.SYSTEM_PACKAGE_NAME, 2L, "1.1.0", setOf("AABBCC")),
        hostDigests = setOf("AABBCC"),
        canInstall = true,
      ),
    ).validateExtractedApk(fakeApk, fakeApk.length(), "DEAD", installedVersionCode = 2L, installedVersionName = "1.1.0")
    assertEquals(AddSystemSonoraStatus.UP_TO_DATE, upToDate.status)
    assertFalse(upToDate.canLaunchInstaller)
  }

  @Test
  fun `cleanupExtractedApk removes private temporary directory safely`() {
    val ctx = baseContext()
    val dir = File(ctx.cacheDir, AddSystemSonora.PRIVATE_EXTRACT_DIR).apply { mkdirs() }
    val apk = File(dir, AddSystemSonora.EXTRACTED_APK_FILENAME).apply { writeBytes(byteArrayOf(1, 2, 3)) }
    assertTrue(apk.exists())
    AddSystemSonora(ctx, FakeInspector()).cleanupExtractedApk()
    assertFalse(apk.exists())
  }
}
