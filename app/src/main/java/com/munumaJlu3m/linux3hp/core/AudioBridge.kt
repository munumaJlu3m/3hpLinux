package com.munumaJlu3m.linux3hp.core

object AudioBridge {
    private val loaded: Boolean = runCatching {
        System.loadLibrary("audiobridge")
        true
    }.getOrDefault(false)

    val isAvailable: Boolean
        get() = loaded

    external fun open(sampleRate: Int, channels: Int): Boolean

    external fun writePcm(data: ByteArray, byteLength: Int, channels: Int): Int

    external fun close()
}
