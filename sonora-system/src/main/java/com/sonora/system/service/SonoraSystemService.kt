package com.sonora.system.service

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.Process
import com.sonora.contract.ISonoraSystemCallback
import com.sonora.contract.ISonoraSystemService
import com.sonora.contract.SonoraSignatureVerifier
import com.sonora.contract.SonoraSystemContract
import com.sonora.system.BuildConfig
import com.sonora.system.data.SystemVideoDatabase
import com.sonora.system.engine.SonoraSystemSessionBridge
import com.sonora.system.engine.SystemVideoClassifier
import kotlinx.coroutines.runBlocking

/**
 * Servicio IPC bajo demanda de Sonora System.
 * No permanece ejecutándose permanentemente en segundo plano.
 * Valida estrictamente identidad y firma SHA-256 del proceso llamante en cada petición.
 */
class SonoraSystemService : Service() {

  private val binder = object : ISonoraSystemService.Stub() {

    private fun enforceTrustedCaller() {
      val callingUid = Binder.getCallingUid()
      if (callingUid == Process.myUid()) return
      val trusted =
        SonoraSignatureVerifier.verifyCallingUid(
          context = this@SonoraSystemService,
          callingUid = callingUid,
          expectedPackageName = SonoraSystemContract.SONORA_PACKAGE_NAME,
        )
      if (!trusted) {
        throw SecurityException("Cliente IPC no autorizado para Sonora System (uid=$callingUid)")
      }
    }

    override fun getProtocolVersion(): Int {
      enforceTrustedCaller()
      return SonoraSystemContract.PROTOCOL_VERSION
    }

    override fun getSystemVersionCode(): Long {
      enforceTrustedCaller()
      return BuildConfig.VERSION_CODE.toLong()
    }

    override fun getSystemVersionName(): String {
      enforceTrustedCaller()
      return BuildConfig.VERSION_NAME
    }

    override fun getCapabilitiesCsv(): String {
      enforceTrustedCaller()
      return SonoraSystemContract.ALL_CAPABILITIES.joinToString(",")
    }

    override fun getVideoLibrarySummaryJson(): String {
      enforceTrustedCaller()
      val dao = SystemVideoDatabase.get(this@SonoraSystemService).videoDao()
      return runBlocking {
        val total = dao.countAll()
        val music = dao.countMusicVideos()
        "{\"totalVideos\":$total,\"musicVideos\":$music}"
      }
    }

    override fun classifyVideo(
      uriString: String?,
      displayName: String?,
      mimeType: String?,
      durationMs: Long,
      sizeBytes: Long,
    ): String {
      enforceTrustedCaller()
      val res =
        SystemVideoClassifier.classifyBySignals(
          uriString = uriString.orEmpty(),
          displayName = displayName.orEmpty(),
          mimeType = mimeType ?: "video/*",
          durationMs = durationMs.coerceAtLeast(0L),
          sizeBytes = sizeBytes.coerceAtLeast(0L),
        )
      return SystemVideoClassifier.toJson(res)
    }

    override fun isVideoPlaybackActive(): Boolean {
      enforceTrustedCaller()
      return SonoraSystemSessionBridge.isPlaybackActive
    }

    override fun copyAudioVisualSnapshot(outSnapshot: FloatArray?): Boolean {
      enforceTrustedCaller()
      if (outSnapshot == null) return false
      return SonoraSystemSessionBridge.copyLatestSnapshot(outSnapshot)
    }

    override fun registerCallback(callback: ISonoraSystemCallback?) {
      enforceTrustedCaller()
      if (callback != null) {
        SonoraSystemSessionBridge.registerCallback(callback)
      }
    }

    override fun unregisterCallback(callback: ISonoraSystemCallback?) {
      enforceTrustedCaller()
      if (callback != null) {
        SonoraSystemSessionBridge.unregisterCallback(callback)
      }
    }

    override fun notifyControlCommand(command: String?, argument: String?): Boolean {
      enforceTrustedCaller()
      if (command.isNullOrBlank()) return false
      return SonoraSystemSessionBridge.dispatchCommand(command, argument.orEmpty())
    }
  }

  override fun onBind(intent: Intent?): IBinder? {
    if (intent?.action != SonoraSystemContract.ACTION_BIND_MEDIA_ENGINE) return null
    return binder
  }

  override fun onUnbind(intent: Intent?): Boolean = false
}
