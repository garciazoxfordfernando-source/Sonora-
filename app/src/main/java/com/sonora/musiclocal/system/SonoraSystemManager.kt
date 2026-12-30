package com.sonora.musiclocal.system

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.sonora.contract.EstimatedMusicSegment
import com.sonora.contract.ISonoraSystemCallback
import com.sonora.contract.ISonoraSystemService
import com.sonora.contract.SonoraSignatureVerifier
import com.sonora.contract.SonoraSystemCompatibility
import com.sonora.contract.SonoraSystemCompatibilityReport
import com.sonora.contract.SonoraSystemContract
import com.sonora.contract.SonoraSystemStatus
import com.sonora.musiclocal.player.analysis.MusicalFeatureState
import com.sonora.musiclocal.ui.util.EdgeVisualPalette
import androidx.compose.ui.graphics.Color
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SonoraSystemVideoSession(
  val isConnected: Boolean = false,
  val isPlaying: Boolean = false,
  val videoTitle: String = "",
  val videoUri: String = "",
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val isRecognizedMusicVideo: Boolean = false,
  val remotePalette: EdgeVisualPalette? = null,
  val lastError: String? = null,
)

/**
 * Gestor del ciclo de vida, detección automática, verificación de firma,
 * compatibilidad de versiones e IPC AIDL seguro con la APK independiente Sonora System.
 */
class SonoraSystemManager(
  private val context: Context,
  private val onMidSessionUninstall: () -> Unit = {},
) {
  private val appContext = context.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val _compatibilityReport = MutableStateFlow(
    SonoraSystemCompatibility.evaluate(
      isInstalled = false,
      installedVersionCode = null,
      installedVersionName = null,
      installedProtocolVersion = null,
      isSignatureValid = false,
    )
  )
  val compatibilityReport: StateFlow<SonoraSystemCompatibilityReport> =
    _compatibilityReport.asStateFlow()

  val addSystemSonora = AddSystemSonora(appContext)

  private val _bundledApkReport = MutableStateFlow(
    AddSystemSonoraReport(
      status = AddSystemSonoraStatus.CHECKING,
      userMessage = "Comprobando Add System Sonora...",
    )
  )
  val bundledApkReport: StateFlow<AddSystemSonoraReport> = _bundledApkReport.asStateFlow()

  private val _videoSession = MutableStateFlow(SonoraSystemVideoSession())
  val videoSession: StateFlow<SonoraSystemVideoSession> = _videoSession.asStateFlow()

  private val _isChecking = MutableStateFlow(false)
  val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

  private val _statusNotice = MutableStateFlow<String?>(null)
  val statusNotice: StateFlow<String?> = _statusNotice.asStateFlow()

  private val snapshotLock = Any()
  private val latestVideoSnapshot = FloatArray(SonoraSystemContract.AUDIO_SNAPSHOT_V2_SIZE)
  private var lastSnapshotLength = 0
  private var lastSnapshotTimeMs = 0L

  @Volatile private var serviceBinder: ISonoraSystemService? = null
  private var isBound = false
  private var reconnectJob: Job? = null
  private var reconnectAttempts = 0
  private var receiverRegistered = false
  private var disposed = false

  private val packageReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(ctx: Context?, intent: Intent?) {
        val pkg = intent?.data?.schemeSpecificPart ?: return
        if (pkg != SonoraSystemContract.SYSTEM_PACKAGE_NAME) return
        when (intent.action) {
          Intent.ACTION_PACKAGE_REMOVED -> {
            val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
            if (!replacing) {
              handleSystemUninstalled()
            }
          }
          Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REPLACED -> {
            _statusNotice.value = "Sonora System detectado. Verificando compatibilidad..."
            refreshStatus()
          }
        }
      }
    }

  private val deathRecipient =
    IBinder.DeathRecipient {
      scope.launch {
        handleBinderLost("Se perdió la conexión con Sonora System.")
      }
    }

  private val remoteCallback =
    object : ISonoraSystemCallback.Stub() {
      override fun onPlaybackStateChanged(
        isPlaying: Boolean,
        videoTitle: String?,
        videoUri: String?,
        positionMs: Long,
        durationMs: Long,
        isRecognizedMusicVideo: Boolean,
      ) {
        _videoSession.value =
          _videoSession.value.copy(
            isConnected = true,
            isPlaying = isPlaying,
            videoTitle = videoTitle.orEmpty(),
            videoUri = videoUri.orEmpty(),
            positionMs = positionMs,
            durationMs = durationMs,
            isRecognizedMusicVideo = isRecognizedMusicVideo,
            lastError = null,
          )
      }

      override fun onAudioVisualFrame(snapshot: FloatArray?) {
        if (snapshot == null || snapshot.size < SonoraSystemContract.AUDIO_SNAPSHOT_SIZE) return
        val copyLen = minOf(snapshot.size, latestVideoSnapshot.size)
        synchronized(snapshotLock) {
          System.arraycopy(snapshot, 0, latestVideoSnapshot, 0, copyLen)
          if (copyLen < latestVideoSnapshot.size) {
            latestVideoSnapshot.fill(0f, fromIndex = copyLen, toIndex = latestVideoSnapshot.size)
          }
          lastSnapshotLength = copyLen
          lastSnapshotTimeMs = System.currentTimeMillis()
        }
      }

      override fun onVideoPaletteChanged(primaryArgb: Int, secondaryArgb: Int, accentArgb: Int, glowArgb: Int) {
        _videoSession.value =
          _videoSession.value.copy(
            remotePalette =
              EdgeVisualPalette(
                primary = Color(primaryArgb),
                secondary = Color(secondaryArgb),
                accent = Color(accentArgb),
                glow = Color(glowArgb),
              )
          )
      }

      override fun onSystemEvent(eventCode: String?, message: String?) {
        if (eventCode == SonoraSystemContract.EVENT_SESSION_CLOSED) {
          clearVideoSnapshot()
          _videoSession.value =
            _videoSession.value.copy(
              isPlaying = false,
              remotePalette = null,
            )
        } else if (eventCode == SonoraSystemContract.EVENT_MEDIA_ERROR && !message.isNullOrBlank()) {
          _videoSession.value = _videoSession.value.copy(lastError = message)
        }
      }
    }

  private val serviceConnection =
    object : ServiceConnection {
      override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
        if (disposed || service == null) return
        val stub = ISonoraSystemService.Stub.asInterface(service)
        runCatching { service.linkToDeath(deathRecipient, 0) }
        serviceBinder = stub
        reconnectAttempts = 0
        verifyConnectedProtocolAndRegister(stub)
      }

      override fun onServiceDisconnected(name: ComponentName?) {
        handleBinderLost("Sonora System se desconectó.")
      }

      override fun onBindingDied(name: ComponentName?) {
        handleBinderLost("El enlace IPC con Sonora System dejó de responder.")
      }
    }

  fun startObserving() {
    if (!receiverRegistered && !disposed) {
      val filter =
        IntentFilter().apply {
          addAction(Intent.ACTION_PACKAGE_ADDED)
          addAction(Intent.ACTION_PACKAGE_REMOVED)
          addAction(Intent.ACTION_PACKAGE_REPLACED)
          addDataScheme("package")
        }
      ContextCompat.registerReceiver(
        appContext,
        packageReceiver,
        filter,
        ContextCompat.RECEIVER_EXPORTED,
      )
      receiverRegistered = true
    }
    refreshStatus()
  }

  fun stopObserving() {
    if (receiverRegistered) {
      runCatching { appContext.unregisterReceiver(packageReceiver) }
      receiverRegistered = false
    }
    reconnectJob?.cancel()
    reconnectJob = null
  }

  fun dispose() {
    disposed = true
    stopObserving()
    unbindSafely()
    scope.cancel()
  }

  fun clearStatusNotice() {
    _statusNotice.value = null
  }

  fun refreshStatus() {
    if (disposed) return
    _isChecking.value = true
    val verify =
      SonoraSignatureVerifier.verifyPackage(
        context = appContext,
        targetPackageName = SonoraSystemContract.SYSTEM_PACKAGE_NAME,
      )
    val report =
      SonoraSystemCompatibility.evaluate(
        isInstalled = verify.packageInstalled,
        installedVersionCode = verify.versionCode,
        installedVersionName = verify.versionName,
        installedProtocolVersion =
          if (verify.packageInstalled && verify.isSignatureValid) {
            runCatching { serviceBinder?.protocolVersion }.getOrNull()
          } else {
            null
          },
        isSignatureValid = verify.isSignatureValid,
        certSha256Hex = verify.certSha256Hex,
      )
    val wasAvailable = _compatibilityReport.value.canEnableVideoFeatures
    _compatibilityReport.value = report
    _isChecking.value = false

    if (report.canEnableVideoFeatures) {
      bindIfNeeded()
    } else {
      unbindSafely()
      clearVideoSnapshot()
      _videoSession.value = SonoraSystemVideoSession()
      if (wasAvailable && !report.isInstalled) {
        onMidSessionUninstall()
      }
    }

    // Coordinación de versiones: inspeccionar assets/Assistant Sonora/SonoraSystem.apk
    refreshBundledApkState(
      installedVersionCode = if (report.isInstalled) report.installedVersionCode else null,
      installedVersionName = if (report.isInstalled) report.installedVersionName else null,
    )
  }

  private fun refreshBundledApkState(
    installedVersionCode: Long?,
    installedVersionName: String?,
  ) {
    scope.launch {
      val bundled =
        withContext(Dispatchers.IO) {
          addSystemSonora.inspectBundledApk(
            installedVersionCode = installedVersionCode,
            installedVersionName = installedVersionName,
          )
        }
      _bundledApkReport.value = bundled
    }
  }

  fun onUninstallFlowResult(resultCode: Int) {
    val verify =
      SonoraSignatureVerifier.verifyPackage(
        context = appContext,
        targetPackageName = SonoraSystemContract.SYSTEM_PACKAGE_NAME,
      )
    if (!verify.packageInstalled) {
      handleSystemUninstalled()
    } else if (resultCode == Activity.RESULT_CANCELED) {
      _statusNotice.value = "Desinstalación cancelada por el usuario."
      refreshStatus()
    } else {
      _statusNotice.value = "No se pudo completar la desinstalación de Sonora System."
      refreshStatus()
    }
  }

  fun onInstallFlowResult(isConfirmedOk: Boolean, errorDetail: String? = null) {
    if (isConfirmedOk) {
      _statusNotice.value = "Instalación completada. Verificando Sonora System..."
      _bundledApkReport.value =
        _bundledApkReport.value.copy(
          status = AddSystemSonoraStatus.INSTALL_SUCCEEDED,
          userMessage = "Sonora System se instaló correctamente.",
        )
      refreshStatus()
    } else if (errorDetail != null) {
      _statusNotice.value = errorDetail
      _bundledApkReport.value =
        _bundledApkReport.value.copy(
          status = AddSystemSonoraStatus.INSTALL_FAILED,
          userMessage = errorDetail,
        )
    } else {
      _statusNotice.value = "Instalación cancelada por el usuario."
      _bundledApkReport.value =
        _bundledApkReport.value.copy(
          status = AddSystemSonoraStatus.INSTALL_CANCELLED,
          userMessage = "La instalación se canceló. Puedes reintentarlo cuando quieras.",
        )
    }
  }

  fun prepareBundledInstallIntent(): Intent? {
    val file = _bundledApkReport.value.extractedApkFile ?: return null
    if (!file.exists() || !_bundledApkReport.value.canLaunchInstaller) return null
    return runCatching { addSystemSonora.createOfficialInstallIntent(file) }.getOrNull()
  }

  fun createUnknownSourcesPermissionIntent(): Intent =
    addSystemSonora.createUnknownSourcesPermissionIntent()

  private fun verifyConnectedProtocolAndRegister(stub: ISonoraSystemService) {
    scope.launch {
      try {
        val protocol = withContext(Dispatchers.IO) { stub.protocolVersion }
        val verCode = withContext(Dispatchers.IO) { stub.systemVersionCode }
        val verName = withContext(Dispatchers.IO) { stub.systemVersionName }
        val verify =
          SonoraSignatureVerifier.verifyPackage(
            context = appContext,
            targetPackageName = SonoraSystemContract.SYSTEM_PACKAGE_NAME,
          )
        val report =
          SonoraSystemCompatibility.evaluate(
            isInstalled = verify.packageInstalled,
            installedVersionCode = verCode,
            installedVersionName = verName,
            installedProtocolVersion = protocol,
            isSignatureValid = verify.isSignatureValid,
            certSha256Hex = verify.certSha256Hex,
          )
        _compatibilityReport.value = report
        if (report.canEnableVideoFeatures) {
          withContext(Dispatchers.IO) { stub.registerCallback(remoteCallback) }
          val active = withContext(Dispatchers.IO) { stub.isVideoPlaybackActive }
          _videoSession.value = _videoSession.value.copy(isConnected = true, isPlaying = active)
        } else {
          unbindSafely()
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (sec: SecurityException) {
        _compatibilityReport.value =
          SonoraSystemCompatibility.evaluate(
            isInstalled = true,
            installedVersionCode = _compatibilityReport.value.installedVersionCode,
            installedVersionName = _compatibilityReport.value.installedVersionName,
            installedProtocolVersion = null,
            isSignatureValid = false,
          )
        unbindSafely()
      } catch (_: Throwable) {
        handleBinderLost("No se pudo validar el protocolo IPC de Sonora System.")
      }
    }
  }

  private fun bindIfNeeded() {
    if (isBound || disposed) return
    val intent =
      Intent(SonoraSystemContract.ACTION_BIND_MEDIA_ENGINE).apply {
        setPackage(SonoraSystemContract.SYSTEM_PACKAGE_NAME)
      }
    val ok =
      runCatching {
        appContext.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
      }.getOrDefault(false)
    isBound = ok
    if (!ok) {
      scheduleReconnect()
    }
  }

  private fun unbindSafely() {
    val stub = serviceBinder
    serviceBinder = null
    if (stub != null) {
      runCatching { stub.unregisterCallback(remoteCallback) }
      runCatching { stub.asBinder().unlinkToDeath(deathRecipient, 0) }
    }
    if (isBound) {
      runCatching { appContext.unbindService(serviceConnection) }
      isBound = false
    }
  }

  private fun handleSystemUninstalled() {
    val hadActiveFeatures = _compatibilityReport.value.canEnableVideoFeatures
    unbindSafely()
    clearVideoSnapshot()
    _videoSession.value = SonoraSystemVideoSession()
    _compatibilityReport.value =
      SonoraSystemCompatibility.evaluate(
        isInstalled = false,
        installedVersionCode = null,
        installedVersionName = null,
        installedProtocolVersion = null,
        isSignatureValid = false,
      )
    _statusNotice.value = "Sonora System fue desinstalado. Las funciones de vídeo se ocultaron de forma segura."
    refreshBundledApkState(installedVersionCode = null, installedVersionName = null)
    if (hadActiveFeatures) {
      onMidSessionUninstall()
    }
  }

  private fun handleBinderLost(reason: String) {
    unbindSafely()
    clearVideoSnapshot()
    _videoSession.value = _videoSession.value.copy(isConnected = false, isPlaying = false, lastError = reason)
    val verify = SonoraSignatureVerifier.verifyPackage(appContext, SonoraSystemContract.SYSTEM_PACKAGE_NAME)
    if (!verify.packageInstalled) {
      handleSystemUninstalled()
    } else if (_compatibilityReport.value.canEnableVideoFeatures) {
      scheduleReconnect()
    }
  }

  private fun scheduleReconnect() {
    if (disposed || reconnectJob?.isActive == true) return
    if (reconnectAttempts >= 4) return
    val delayMs = (600L shl reconnectAttempts).coerceAtMost(5_000L)
    reconnectAttempts++
    reconnectJob =
      scope.launch {
        delay(delayMs)
        if (!disposed && _compatibilityReport.value.canEnableVideoFeatures) {
          bindIfNeeded()
        }
      }
  }

  private fun clearVideoSnapshot() {
    synchronized(snapshotLock) {
      latestVideoSnapshot.fill(0f)
      lastSnapshotLength = 0
      lastSnapshotTimeMs = 0L
    }
  }

  /**
   * Copia los datos de audio de vídeo recibidos desde Sonora System en [out]
   * para alimentar los 12 efectos visuales de Sonora sin duplicar analizadores.
   * Devuelve `true` solo si existe un snapshot reciente de una sesión de vídeo activa.
   */
  fun readVideoAudioFeaturesInto(out: MusicalFeatureState): Boolean {
    if (!_compatibilityReport.value.canEnableVideoFeatures || !_videoSession.value.isPlaying) {
      return false
    }
    val fresh: Boolean
    synchronized(snapshotLock) {
      fresh = (System.currentTimeMillis() - lastSnapshotTimeMs) < 1_500L
      if (!fresh) return false
      out.bass = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_BASS].coerceIn(0f, 1f)
      out.mid = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_MID].coerceIn(0f, 1f)
      out.high = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_HIGH].coerceIn(0f, 1f)
      out.overall = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_OVERALL].coerceIn(0f, 1f)
      out.impact = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_IMPACT].coerceIn(0f, 1f)
      out.vocalActivity = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_VOCAL].coerceIn(0f, 1f)
      out.rhythm = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_RHYTHM].coerceIn(0f, 1f)
      out.tempoBpm = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_TEMPO_BPM].coerceIn(60f, 200f)
      out.tempoPhase = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_TEMPO_PHASE].coerceIn(0f, 1f)
      out.melody = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_MELODY].coerceIn(0f, 1f)
      out.melodyPitchNorm = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_MELODY_PITCH].coerceIn(0f, 1f)
      out.energy = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_ENERGY].coerceIn(0f, 1f)
      out.transition = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_TRANSITION].coerceIn(0f, 1f)
      out.endingFadeFactor = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_ENDING_FADE].coerceIn(0f, 1f)
      val bn = minOf(out.bands.size, SonoraSystemContract.SNAPSHOT_BAND_COUNT)
      for (i in 0 until bn) {
        out.bands[i] = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_BANDS_OFFSET + i].coerceIn(0f, 1f)
      }
      val sn = out.segments.size
      for (i in 0 until sn) {
        val srcIdx = (i * SonoraSystemContract.SNAPSHOT_SEGMENT_COUNT) / sn.coerceAtLeast(1)
        out.segments[i] = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_SEGMENTS_OFFSET + srcIdx].coerceIn(0f, 1f)
      }
      if (lastSnapshotLength >= SonoraSystemContract.AUDIO_SNAPSHOT_V2_SIZE) {
        out.rhythmPattern = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_RHYTHM_PATTERN].coerceIn(0f, 1f)
        out.intensityDelta = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_INTENSITY_DELTA].coerceIn(-1f, 1f)
        out.beatAnticipation = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_ANTICIPATION].coerceIn(0f, 1f)
        out.bassPattern = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_BASS_PATTERN].coerceIn(0f, 1f)
        out.midPattern = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_MID_PATTERN].coerceIn(0f, 1f)
        out.highPattern = latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_HIGH_PATTERN].coerceIn(0f, 1f)
        out.estimatedSegment =
          EstimatedMusicSegment.fromCode(
            latestVideoSnapshot[SonoraSystemContract.SNAPSHOT_IDX_SEGMENT_CODE].toInt()
          )
      } else {
        out.rhythmPattern = 0f
        out.intensityDelta = 0f
        out.beatAnticipation = 0f
        out.bassPattern = 0f
        out.midPattern = 0f
        out.highPattern = 0f
        out.estimatedSegment = EstimatedMusicSegment.UNKNOWN
      }
    }
    return true
  }

  /**
   * Consulta opcional de resumen inteligente en Sonora System v2.0.
   * Devuelve `null` si no está instalado, es incompatible o está desconectado.
   */
  suspend fun fetchIntelligenceSummaryJson(): String? {
    val stub = serviceBinder ?: return null
    if (!_compatibilityReport.value.canEnableVideoFeatures) return null
    return withContext(Dispatchers.IO) {
      runCatching { stub.intelligenceSummaryJson }.getOrNull()
    }
  }

  suspend fun loadVideoContinuityJson(mediaUri: String): String? {
    val stub = serviceBinder ?: return null
    if (!_compatibilityReport.value.canEnableVideoFeatures || mediaUri.isBlank()) return null
    return withContext(Dispatchers.IO) {
      runCatching { stub.getMediaContinuityJson(mediaUri) }.getOrNull()
    }
  }

  suspend fun saveVideoContinuity(
    mediaUri: String,
    title: String,
    positionMs: Long,
    durationMs: Long,
  ): Boolean {
    val stub = serviceBinder ?: return false
    if (!_compatibilityReport.value.canEnableVideoFeatures || mediaUri.isBlank()) return false
    return withContext(Dispatchers.IO) {
      runCatching { stub.saveMediaContinuity(mediaUri, title, positionMs, durationMs) }.getOrDefault(false)
    }
  }

  suspend fun analyzeAudioWithSystem(
    uriString: String,
    title: String,
    artist: String,
    album: String,
    durationMs: Long,
    avgBass: Float,
    avgMid: Float,
    avgHigh: Float,
    avgEnergy: Float,
    tempoBpm: Float,
    vocalRatio: Float,
  ): String? {
    val stub = serviceBinder ?: return null
    if (!_compatibilityReport.value.canEnableVideoFeatures) return null
    return withContext(Dispatchers.IO) {
      runCatching {
        stub.analyzeAudioMetadataJson(
          uriString,
          title,
          artist,
          album,
          durationMs,
          avgBass,
          avgMid,
          avgHigh,
          avgEnergy,
          tempoBpm,
          vocalRatio,
        )
      }.getOrNull()
    }
  }

  /**
   * Inyecta un snapshot audiovisual controlado en pruebas unitarias/Robolectric.
   * Nunca se llama desde código de producción.
   */
  internal fun applyVideoSnapshotForTest(snapshot: FloatArray, active: Boolean = true) {
    val copyLen = minOf(snapshot.size, latestVideoSnapshot.size)
    synchronized(snapshotLock) {
      latestVideoSnapshot.fill(0f)
      System.arraycopy(snapshot, 0, latestVideoSnapshot, 0, copyLen)
      lastSnapshotLength = copyLen
      lastSnapshotTimeMs = System.currentTimeMillis()
    }
    _videoSession.value = _videoSession.value.copy(isConnected = active, isPlaying = active)
  }

  /**
   * Simulación controlada exclusiva para pruebas unitarias/Robolectric de flujos de estado.
   * Nunca se invoca desde código de producción.
   */
  internal fun applySimulatedReportForTest(report: SonoraSystemCompatibilityReport) {
    val wasAvailable = _compatibilityReport.value.canEnableVideoFeatures
    _compatibilityReport.value = report
    if (wasAvailable && !report.canEnableVideoFeatures) {
      clearVideoSnapshot()
      _videoSession.value = SonoraSystemVideoSession()
      onMidSessionUninstall()
    }
  }

  fun openSystemVideoLibrary(): Boolean {
    if (!_compatibilityReport.value.canEnableVideoFeatures) return false
    val intent =
      Intent(SonoraSystemContract.ACTION_OPEN_VIDEO_LIBRARY).apply {
        setPackage(SonoraSystemContract.SYSTEM_PACKAGE_NAME)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    return runCatching {
      appContext.startActivity(intent)
      true
    }.getOrDefault(false)
  }

  fun openSystemVideoPlayer(videoUri: String, videoTitle: String): Boolean {
    if (!_compatibilityReport.value.canEnableVideoFeatures) return false
    val intent =
      Intent(SonoraSystemContract.ACTION_OPEN_VIDEO_PLAYER).apply {
        setPackage(SonoraSystemContract.SYSTEM_PACKAGE_NAME)
        putExtra(SonoraSystemContract.EXTRA_VIDEO_URI, videoUri)
        putExtra(SonoraSystemContract.EXTRA_VIDEO_TITLE, videoTitle)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    return runCatching {
      appContext.startActivity(intent)
      true
    }.getOrDefault(false)
  }

  fun launchOfficialUninstall(activityContext: Context): Boolean {
    val primaryOk =
      runCatching {
        activityContext.startActivity(createUninstallIntent())
        true
      }.getOrDefault(false)
    if (primaryOk) return true
    return runCatching {
      activityContext.startActivity(createAppDetailsSettingsIntent())
      true
    }.getOrDefault(false)
  }

  fun launchOfficialApkInstaller(activityContext: Context, apkUri: Uri): Boolean {
    return runCatching {
      val installDir = File(appContext.cacheDir, "installer").apply { mkdirs() }
      val targetApk = File(installDir, "sonora-system.apk")
      appContext.contentResolver.openInputStream(apkUri)?.use { input ->
        targetApk.outputStream().use { output -> input.copyTo(output) }
      } ?: return false
      val contentUri =
        FileProvider.getUriForFile(
          appContext,
          "${appContext.packageName}.fileprovider",
          targetApk,
        )
      val intent = createInstallIntent(contentUri)
      activityContext.startActivity(intent)
      true
    }.getOrDefault(false)
  }

  companion object {
    fun createUninstallIntent(): Intent =
      Intent(
        Intent.ACTION_DELETE,
        Uri.parse("package:${SonoraSystemContract.SYSTEM_PACKAGE_NAME}"),
      ).apply {
        putExtra(Intent.EXTRA_RETURN_RESULT, true)
      }

    fun createAppDetailsSettingsIntent(): Intent =
      Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${SonoraSystemContract.SYSTEM_PACKAGE_NAME}"),
      )

    fun createInstallIntent(apkContentUri: Uri): Intent =
      Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(apkContentUri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }

    fun statusBadgeLabel(status: SonoraSystemStatus): String =
      when (status) {
        SonoraSystemStatus.INSTALLED_COMPATIBLE -> "Instalado y compatible"
        SonoraSystemStatus.UPDATE_AVAILABLE -> "Actualización disponible"
        SonoraSystemStatus.INCOMPATIBLE_TOO_OLD -> "Incompatible (versión antigua)"
        SonoraSystemStatus.INCOMPATIBLE_TOO_NEW -> "Incompatible (versión más nueva)"
        SonoraSystemStatus.INCOMPATIBLE_PROTOCOL -> "Protocolo IPC incompatible"
        SonoraSystemStatus.SIGNATURE_MISMATCH -> "Firma no verificada"
        SonoraSystemStatus.NOT_INSTALLED -> "No instalado"
        SonoraSystemStatus.ERROR -> "Error de detección"
      }
  }
}
