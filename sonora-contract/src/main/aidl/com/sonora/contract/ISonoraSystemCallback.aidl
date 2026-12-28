package com.sonora.contract;

/**
 * Callback unidireccional (oneway) enviado desde Sonora System hacia Sonora.
 * Todas las llamadas son no bloqueantes para proteger el ciclo de renderizado visual.
 */
oneway interface ISonoraSystemCallback {
    void onPlaybackStateChanged(boolean isPlaying, String videoTitle, String videoUri, long positionMs, long durationMs, boolean isRecognizedMusicVideo);
    void onAudioVisualFrame(in float[] snapshot);
    void onVideoPaletteChanged(int primaryArgb, int secondaryArgb, int accentArgb, int glowArgb);
    void onSystemEvent(String eventCode, String message);
}
