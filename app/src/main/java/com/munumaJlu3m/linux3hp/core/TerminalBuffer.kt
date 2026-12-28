package com.munumaJlu3m.linux3hp.core

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

class TerminalBuffer(private val maxLines: Int = 1500) {
    private val lock = Any()
    private val lines = ArrayDeque<StringBuilder>()
    private var currentLine = StringBuilder()
    private var cursorCol = 0
    private var inEscape = false
    private val escBuffer = StringBuilder()
    private val utf8Decoder = StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPLACE)
        .onUnmappableCharacter(CodingErrorAction.REPLACE)
    private var pendingUtf8 = ByteArray(0)

    @Volatile
    var version: Long = 0L
        private set

    fun append(bytes: ByteArray, length: Int) {
        if (length <= 0) return
        val safeLen = length.coerceAtMost(bytes.size)
        synchronized(lock) {
            val combined = if (pendingUtf8.isEmpty()) {
                ByteBuffer.wrap(bytes, 0, safeLen)
            } else {
                val merged = ByteArray(pendingUtf8.size + safeLen)
                System.arraycopy(pendingUtf8, 0, merged, 0, pendingUtf8.size)
                System.arraycopy(bytes, 0, merged, pendingUtf8.size, safeLen)
                pendingUtf8 = ByteArray(0)
                ByteBuffer.wrap(merged)
            }
            val charBuf = CharBuffer.allocate(combined.remaining() * 2 + 4)
            utf8Decoder.decode(combined, charBuf, false)
            if (combined.hasRemaining()) {
                val rem = combined.remaining()
                if (rem <= 3) {
                    pendingUtf8 = ByteArray(rem)
                    combined.get(pendingUtf8)
                } else {
                    utf8Decoder.decode(combined, charBuf, true)
                    utf8Decoder.reset()
                }
            }
            charBuf.flip()
            val text = charBuf.toString()
            for (ch in text) {
                if (inEscape) {
                    escBuffer.append(ch)
                    if (isEscapeTerminator(ch, escBuffer) || escBuffer.length > 256) {
                        handleEscapeSequence(escBuffer.toString())
                        escBuffer.clear()
                        inEscape = false
                    }
                    continue
                }
                when (ch) {
                    '\u001b' -> {
                        inEscape = true
                        escBuffer.clear()
                    }
                    '\r' -> {
                        cursorCol = 0
                    }
                    '\n' -> {
                        lines.addLast(currentLine)
                        currentLine = StringBuilder()
                        cursorCol = 0
                        while (lines.size > maxLines) {
                            lines.removeFirst()
                        }
                    }
                    '\b' -> {
                        if (cursorCol > 0) {
                            cursorCol--
                        }
                    }
                    '\u007f' -> {
                        if (cursorCol > 0 && cursorCol <= currentLine.length) {
                            cursorCol--
                            currentLine.deleteCharAt(cursorCol)
                        }
                    }
                    '\t' -> {
                        val spaces = 4 - (cursorCol % 4)
                        repeat(spaces) { writeChar(' ') }
                    }
                    else -> {
                        if (ch.code >= 32) {
                            writeChar(ch)
                        }
                    }
                }
            }
            version++
        }
    }

    fun clear() {
        synchronized(lock) {
            lines.clear()
            currentLine.clear()
            cursorCol = 0
            inEscape = false
            escBuffer.clear()
            pendingUtf8 = ByteArray(0)
            utf8Decoder.reset()
            version++
        }
    }

    fun snapshotLines(): List<String> {
        synchronized(lock) {
            val result = ArrayList<String>(lines.size + 1)
            for (line in lines) {
                result.add(line.toString())
            }
            result.add(currentLine.toString())
            return result
        }
    }

    private fun writeChar(ch: Char) {
        while (currentLine.length < cursorCol) {
            currentLine.append(' ')
        }
        if (cursorCol < currentLine.length) {
            currentLine.setCharAt(cursorCol, ch)
        } else {
            currentLine.append(ch)
        }
        cursorCol++
    }

    private fun isEscapeTerminator(ch: Char, buf: StringBuilder): Boolean {
        if (buf.length == 1) {
            return ch != '[' && ch != ']' && ch != '(' && ch != ')' && ch != '#'
        }
        val first = buf[0]
        if (first == '[') {
            return ch in '@'..'~'
        }
        if (first == ']') {
            return ch == '\u0007' || buf.endsWith("\u001b\\")
        }
        return buf.length >= 2
    }

    private fun handleEscapeSequence(seq: String) {
        when (seq) {
            "[2J", "[3J", "c" -> {
                lines.clear()
                currentLine.clear()
                cursorCol = 0
            }
            "[K", "[0K" -> {
                if (cursorCol < currentLine.length) {
                    currentLine.setLength(cursorCol)
                }
            }
            "[1K" -> {
                val end = cursorCol.coerceAtMost(currentLine.length)
                for (i in 0 until end) {
                    currentLine.setCharAt(i, ' ')
                }
            }
            "[2K" -> {
                currentLine.clear()
                cursorCol = 0
            }
            "[H" -> {
                cursorCol = 0
            }
            else -> {
                if (seq.startsWith("[") && seq.length >= 2) {
                    val cmd = seq.last()
                    val num = seq.substring(1, seq.length - 1).toIntOrNull() ?: 1
                    when (cmd) {
                        'C' -> cursorCol += num.coerceIn(1, 256)
                        'D' -> cursorCol = (cursorCol - num.coerceIn(1, 256)).coerceAtLeast(0)
                        'G' -> cursorCol = (num - 1).coerceAtLeast(0)
                        'P' -> {
                            val del = num.coerceIn(1, 256)
                            repeat(del) {
                                if (cursorCol < currentLine.length) {
                                    currentLine.deleteCharAt(cursorCol)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
