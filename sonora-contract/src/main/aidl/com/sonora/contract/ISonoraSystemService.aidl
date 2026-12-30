package com.sonora.contract;

import com.sonora.contract.ISonoraSystemCallback;

/**
 * Contrato IPC versionado entre Sonora (com.sonora.musiclocal) y Sonora System (com.sonora.system).
 * Cada llamada del servicio valida la firma e identidad del proceso llamante.
 */
interface ISonoraSystemService {
    int getProtocolVersion();
    long getSystemVersionCode();
    String getSystemVersionName();
    String getCapabilitiesCsv();
    String getVideoLibrarySummaryJson();
    String classifyVideo(String uriString, String displayName, String mimeType, long durationMs, long sizeBytes);
    boolean isVideoPlaybackActive();
    boolean copyAudioVisualSnapshot(out float[] outSnapshot);
    void registerCallback(ISonoraSystemCallback callback);
    void unregisterCallback(ISonoraSystemCallback callback);
    boolean notifyControlCommand(String command, String argument);
    String getIntelligenceSummaryJson();
    String getMediaContinuityJson(String mediaUri);
    boolean saveMediaContinuity(String mediaUri, String title, long positionMs, long durationMs);
    String analyzeAudioMetadataJson(String uriString, String title, String artist, String album, long durationMs, float avgBass, float avgMid, float avgHigh, float avgEnergy, float tempoBpm, float vocalRatio);
}
