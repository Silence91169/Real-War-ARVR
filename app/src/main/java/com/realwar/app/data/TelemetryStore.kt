package com.realwar.app.data

import android.content.Context
import android.os.Build
import android.os.SystemClock
import com.realwar.core.telemetry.MiniJson
import com.realwar.core.telemetry.ShotLogRecord
import com.realwar.core.telemetry.TelemetrySecond
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class LogSessionInfo(val id: String, val file: File, val sizeBytes: Long, val modifiedMs: Long)

/**
 * Append-only JSONL logger started on app launch (spec: log every shot and per-second telemetry
 * from day one so hits can be replayed offline). One line per shot / telemetry second / event.
 */
class TelemetryStore(context: Context) {
    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, "logs").apply { mkdirs() }
    private val lock = Any()
    private var sessionId: String = ""
    private var writer: BufferedWriter? = null
    private var file: File? = null
    private val lineCount = AtomicLong(0)
    private val wallBaseMs = System.currentTimeMillis()
    private val elapsedBaseNs = SystemClock.elapsedRealtimeNanos()
    val phoneModel: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
    val sessionStartWallMs: Long = wallBaseMs

    val currentSessionId: String
        get() = synchronized(lock) { ensureOpen(); sessionId }

    val currentFile: File?
        get() = synchronized(lock) { ensureOpen(); file }

    private fun ensureOpen() {
        if (writer != null) return
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(wallBaseMs))
        val base = "RW-$stamp"
        var f = File(dir, "$base.jsonl")
        var n = 1
        while (f.exists() && f.length() > 0) { f = File(dir, "$base-${n++}.jsonl") }
        sessionId = f.nameWithoutExtension
        file = f
        writer = BufferedWriter(OutputStreamWriter(FileOutputStream(f, true), Charsets.UTF_8))
        prune()
    }

    private fun prune(keep: Int = 14) {
        val all = dir.listFiles { f -> f.isFile && f.name.endsWith(".jsonl") }?.sortedByDescending { it.lastModified() } ?: return
        all.drop(keep).forEach { runCatching { it.delete() } }
    }

    fun writeLine(jsonLine: String) {
        synchronized(lock) {
            ensureOpen()
            try {
                writer?.apply { write(jsonLine); newLine(); flush() }
                lineCount.incrementAndGet()
            } catch (_: Exception) {}
        }
    }

    fun logShot(record: ShotLogRecord) {
        writeLine(record.toJsonLine())
    }

    fun logTelemetry(t: TelemetrySecond) {
        writeLine(t.toJsonLine())
    }

    /** Generic event line: {"kind":..., "wallTimeMs":..., "sessionId":..., ...fields}. */
    fun logEvent(kind: String, fields: Map<String, Any?> = emptyMap()) {
        val m = LinkedHashMap<String, Any?>()
        m["kind"] = kind
        m["wallTimeMs"] = System.currentTimeMillis()
        m["sessionId"] = currentSessionId
        m["phoneModel"] = phoneModel
        m.putAll(fields)
        writeLine(MiniJson.stringify(m))
    }

    fun elapsedRealtimeNs(): Long = SystemClock.elapsedRealtimeNanos()

    /** Copies the latest log (or [source]) into cacheDir/exports for sharing. */
    fun exportToCache(source: File? = null, friendlyName: String? = null): File? = synchronized(lock) {
        ensureOpen()
        try { writer?.flush() } catch (_: Exception) {}
        val src = source ?: file ?: return null
        if (!src.exists()) return null
        val exports = File(appContext.cacheDir, "exports").apply { mkdirs() }
        val out = File(exports, friendlyName ?: src.name)
        try {
            src.inputStream().use { input -> out.outputStream().use { output -> input.copyTo(output) } }
            out
        } catch (_: Exception) { null }
    }

    fun writeTextExport(name: String, text: String): File? = try {
        val exports = File(appContext.cacheDir, "exports").apply { mkdirs() }
        File(exports, name).also { it.writeText(text) }
    } catch (_: Exception) { null }

    fun listSessions(): List<LogSessionInfo> = synchronized(lock) {
        dir.listFiles { f -> f.isFile && f.name.endsWith(".jsonl") }
            ?.map { LogSessionInfo(it.nameWithoutExtension, it, it.length(), it.lastModified()) }
            ?.sortedByDescending { it.modifiedMs } ?: emptyList()
    }

    fun totalLinesLogged(): Long = lineCount.get()

    fun close() {
        synchronized(lock) {
            try { writer?.flush(); writer?.close() } catch (_: Exception) {}
            writer = null
            file = null
        }
    }
}
