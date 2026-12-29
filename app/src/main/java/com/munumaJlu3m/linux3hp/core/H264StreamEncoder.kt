package com.munumaJlu3m.linux3hp.core

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Bundle
import java.nio.ByteBuffer
import java.util.Locale

data class H264AccessUnit(
    val data: ByteArray,
    val isKeyFrame: Boolean,
    val timestampUs: Long,
    val codecString: String
)

class H264StreamEncoder {
    private var codec: MediaCodec? = null
    private var colorFormat: Int = MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
    private var width = 0
    private var height = 0
    private var bitrateBps = 2_500_000
    private var targetFps = 30
    private var frameIndex = 0L
    private var yuvBuf: ByteArray? = null
    private var argbBuf: IntArray? = null
    private var cachedSps: ByteArray? = null
    private var cachedPps: ByteArray? = null
    private var codecName = "avc1.42e01f"

    val isActive: Boolean
        get() = codec != null

    val currentCodecString: String
        get() = codecName

    @Synchronized
    fun configure(w: Int, h: Int, fps: Int, bitrate: Int): Boolean {
        val alignedW = (w.coerceIn(320, 1280) / 16) * 16
        val alignedH = (h.coerceIn(240, 1280) / 16) * 16
        if (codec != null && alignedW == width && alignedH == height) {
            updateRate(fps, bitrate)
            return true
        }
        release()
        width = alignedW
        height = alignedH
        targetFps = fps.coerceIn(10, 60)
        bitrateBps = bitrate.coerceIn(400_000, 8_000_000)

        return runCatching {
            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val caps = encoder.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
            colorFormat = chooseColorFormat(caps.colorFormats)
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                setInteger(MediaFormat.KEY_FRAME_RATE, targetFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(
                    MediaFormat.KEY_BITRATE_MODE,
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                )
                runCatching { setInteger(MediaFormat.KEY_PRIORITY, 0) }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    runCatching { setInteger(MediaFormat.KEY_LATENCY, 0) }
                }
            }
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            codec = encoder
            yuvBuf = ByteArray(width * height * 3 / 2)
            argbBuf = IntArray(width * height)
            frameIndex = 0L
            true
        }.getOrElse {
            release()
            false
        }
    }

    @Synchronized
    fun updateRate(fps: Int, bitrate: Int) {
        targetFps = fps.coerceIn(10, 60)
        val clamped = bitrate.coerceIn(400_000, 8_000_000)
        if (clamped == bitrateBps) return
        bitrateBps = clamped
        val c = codec ?: return
        runCatching {
            val params = Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, bitrateBps)
            }
            c.setParameters(params)
        }
    }

    @Synchronized
    fun requestKeyFrame() {
        val c = codec ?: return
        runCatching {
            val params = Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            }
            c.setParameters(params)
        }
    }

    @Synchronized
    fun encodeBitmap(source: Bitmap, forceKeyFrame: Boolean = false): H264AccessUnit? {
        val encoder = codec ?: return null
        val yuv = yuvBuf ?: return null
        val argb = argbBuf ?: return null
        val scaled = if (source.width != width || source.height != height) {
            Bitmap.createScaledBitmap(source, width, height, false)
        } else {
            source
        }
        try {
            scaled.getPixels(argb, 0, width, 0, 0, width, height)
        } finally {
            if (scaled !== source) scaled.recycle()
        }

        when (colorFormat) {
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar ->
                argbToI420(argb, yuv, width, height)
            else ->
                argbToNv12(argb, yuv, width, height)
        }

        if (forceKeyFrame) requestKeyFrame()

        val ptsUs = frameIndex++ * (1_000_000L / targetFps.coerceAtLeast(1))
        val inIdx = runCatching { encoder.dequeueInputBuffer(10_000L) }.getOrDefault(-1)
        if (inIdx >= 0) {
            val inBuf: ByteBuffer? = encoder.getInputBuffer(inIdx)
            if (inBuf != null) {
                inBuf.clear()
                val bytesToPut = yuv.size.coerceAtMost(inBuf.remaining())
                inBuf.put(yuv, 0, bytesToPut)
                encoder.queueInputBuffer(inIdx, 0, bytesToPut, ptsUs, 0)
            }
        }

        val info = MediaCodec.BufferInfo()
        var outPayload: ByteArray? = null
        var isKey = false
        var outPts = ptsUs
        var tries = 0
        while (tries < 12) {
            tries++
            val waitUs = if (tries <= 4) 25_000L else 5_000L
            val outIdx = runCatching { encoder.dequeueOutputBuffer(info, waitUs) }
                .getOrDefault(MediaCodec.INFO_TRY_AGAIN_LATER)
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (tries >= 5) break
                continue
            }
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                extractCsdFromFormat(encoder.outputFormat)
                continue
            }
            if (outIdx < 0) continue
            val outBuf = encoder.getOutputBuffer(outIdx)
            if (outBuf != null && info.size > 0) {
                val chunk = ByteArray(info.size)
                outBuf.position(info.offset)
                outBuf.limit(info.offset + info.size)
                outBuf.get(chunk)
                if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                    parseAndCacheCsd(chunk)
                } else {
                    val keyFlag = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                    val sps = cachedSps
                    val pps = cachedPps
                    outPayload = if (keyFlag && sps != null && pps != null && !startsWithSps(chunk)) {
                        concatBytes(sps, pps, chunk)
                    } else {
                        chunk
                    }
                    isKey = keyFlag
                    outPts = info.presentationTimeUs
                }
            }
            encoder.releaseOutputBuffer(outIdx, false)
            if (outPayload != null) break
        }

        return outPayload?.let {
            H264AccessUnit(
                data = it,
                isKeyFrame = isKey,
                timestampUs = outPts,
                codecString = codecName
            )
        }
    }

    @Synchronized
    fun release() {
        val c = codec
        codec = null
        if (c != null) {
            runCatching { c.stop() }
            runCatching { c.release() }
        }
        yuvBuf = null
        argbBuf = null
        width = 0
        height = 0
        frameIndex = 0L
        codecName = "avc1.42e01f"
        cachedSps = null
        cachedPps = null
    }

    private fun extractCsdFromFormat(format: MediaFormat) {
        val csd0 = format.getByteBuffer("csd-0")
        val csd1 = format.getByteBuffer("csd-1")
        if (csd0 != null) {
            val arr = ByteArray(csd0.remaining())
            csd0.duplicate().get(arr)
            if (csd1 != null) {
                cachedSps = ensureStartCode(arr)
                val ppsArr = ByteArray(csd1.remaining())
                csd1.duplicate().get(ppsArr)
                cachedPps = ensureStartCode(ppsArr)
                updateCodecStringFromSps(cachedSps!!)
            } else {
                parseAndCacheCsd(arr)
            }
        }
    }

    private fun parseAndCacheCsd(data: ByteArray) {
        val nals = splitAnnexBNals(data)
        for (nal in nals) {
            val headerIdx = when {
                nal.size >= 4 && nal[0] == 0.toByte() && nal[1] == 0.toByte() && nal[2] == 0.toByte() && nal[3] == 1.toByte() -> 4
                nal.size >= 3 && nal[0] == 0.toByte() && nal[1] == 0.toByte() && nal[2] == 1.toByte() -> 3
                else -> -1
            }
            if (headerIdx >= 0 && nal.size > headerIdx) {
                val nalType = nal[headerIdx].toInt() and 0x1F
                if (nalType == 7) {
                    cachedSps = nal
                    updateCodecStringFromSps(nal)
                } else if (nalType == 8) {
                    cachedPps = nal
                }
            }
        }
    }

    private fun updateCodecStringFromSps(spsWithStartCode: ByteArray) {
        val offset = if (spsWithStartCode.size >= 4 && spsWithStartCode[2].toInt() == 1) 3 else 4
        if (spsWithStartCode.size > offset + 3) {
            val profile = spsWithStartCode[offset + 1].toInt() and 0xFF
            val compat = spsWithStartCode[offset + 2].toInt() and 0xFF
            val level = spsWithStartCode[offset + 3].toInt() and 0xFF
            codecName = formatAvcCodecString(profile, compat, level)
        }
    }

    private fun chooseColorFormat(formats: IntArray): Int {
        val preferred = intArrayOf(
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar,
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
        )
        for (p in preferred) {
            if (formats.contains(p)) return p
        }
        return formats.firstOrNull() ?: MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
    }

    private fun startsWithSps(data: ByteArray): Boolean {
        if (data.size < 5) return false
        val idx = when {
            data[0] == 0.toByte() && data[1] == 0.toByte() && data[2] == 0.toByte() && data[3] == 1.toByte() -> 4
            data[0] == 0.toByte() && data[1] == 0.toByte() && data[2] == 1.toByte() -> 3
            else -> return false
        }
        return (data[idx].toInt() and 0x1F) == 7
    }

    private fun ensureStartCode(nal: ByteArray): ByteArray {
        if (nal.size >= 4 && nal[0] == 0.toByte() && nal[1] == 0.toByte() &&
            (nal[2] == 1.toByte() || (nal[2] == 0.toByte() && nal[3] == 1.toByte()))
        ) {
            return nal
        }
        return byteArrayOf(0, 0, 0, 1) + nal
    }

    private fun concatBytes(a: ByteArray, b: ByteArray, c: ByteArray): ByteArray {
        val out = ByteArray(a.size + b.size + c.size)
        System.arraycopy(a, 0, out, 0, a.size)
        System.arraycopy(b, 0, out, a.size, b.size)
        System.arraycopy(c, 0, out, a.size + b.size, c.size)
        return out
    }

    companion object {
        fun formatAvcCodecString(profile: Int, compat: Int, level: Int): String =
            String.format(Locale.US, "avc1.%02x%02x%02x", profile and 0xFF, compat and 0xFF, level and 0xFF)

        fun splitAnnexBNals(data: ByteArray): List<ByteArray> {
            val starts = mutableListOf<Int>()
            var i = 0
            while (i + 3 < data.size) {
                if (data[i] == 0.toByte() && data[i + 1] == 0.toByte() &&
                    data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte()
                ) {
                    starts.add(i)
                    i += 4
                } else if (data[i] == 0.toByte() && data[i + 1] == 0.toByte() && data[i + 2] == 1.toByte()) {
                    starts.add(i)
                    i += 3
                } else {
                    i++
                }
            }
            if (starts.isEmpty()) return listOf(data)
            return buildList {
                for (k in starts.indices) {
                    val s = starts[k]
                    val e = if (k + 1 < starts.size) starts[k + 1] else data.size
                    add(data.copyOfRange(s, e))
                }
            }
        }

        fun argbToNv12(argb: IntArray, out: ByteArray, width: Int, height: Int) {
            val ySize = width * height
            var yIdx = 0
            var uvIdx = ySize
            var row = 0
            while (row < height) {
                var col = 0
                while (col < width) {
                    val px = argb[row * width + col]
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                    out[yIdx++] = y.coerceIn(0, 255).toByte()
                    if ((row and 1) == 0 && (col and 1) == 0 && uvIdx + 1 < out.size) {
                        val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                        val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                        out[uvIdx++] = u.coerceIn(0, 255).toByte()
                        out[uvIdx++] = v.coerceIn(0, 255).toByte()
                    }
                    col++
                }
                row++
            }
        }

        fun argbToI420(argb: IntArray, out: ByteArray, width: Int, height: Int) {
            val ySize = width * height
            val uSize = ySize / 4
            var yIdx = 0
            var uIdx = ySize
            var vIdx = ySize + uSize
            var row = 0
            while (row < height) {
                var col = 0
                while (col < width) {
                    val px = argb[row * width + col]
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                    out[yIdx++] = y.coerceIn(0, 255).toByte()
                    if ((row and 1) == 0 && (col and 1) == 0 && vIdx < out.size) {
                        val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                        val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                        out[uIdx++] = u.coerceIn(0, 255).toByte()
                        out[vIdx++] = v.coerceIn(0, 255).toByte()
                    }
                    col++
                }
                row++
            }
        }
    }
}
