package com.aceflash.app.ble

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BleLogEntry(
    val timestamp: String,
    val direction: String,
    val summary: String,
    val hex: String = ""
)

class BlePacketLog(private val maxEntries: Int = 250) {

    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val lock = Any()
    private val entries = ArrayDeque<BleLogEntry>(maxEntries)

    private val _logs = MutableStateFlow<List<BleLogEntry>>(emptyList())
    val logs: StateFlow<List<BleLogEntry>> = _logs.asStateFlow()

    fun add(direction: String, summary: String, raw: ByteArray? = null) {
        val ts = synchronized(timeFmt) { timeFmt.format(Date()) }
        val hexStr = if (raw != null && raw.isNotEmpty()) Insta360Protocol.toHex(raw) else ""
        val entry = BleLogEntry(ts, direction, summary, hexStr)
        synchronized(lock) {
            if (entries.size >= maxEntries) {
                entries.removeFirst()
            }
            entries.addLast(entry)
            _logs.value = entries.toList()
        }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            _logs.value = emptyList()
        }
    }

    fun formatAll(): String {
        val snapshot = _logs.value
        if (snapshot.isEmpty()) return "Menunggu paket BLE..."
        val sb = StringBuilder(snapshot.size * 80)
        for (e in snapshot) {
            sb.append('[').append(e.timestamp).append("] ")
            sb.append(e.direction).append(' ')
            sb.append(e.summary)
            if (e.hex.isNotEmpty()) {
                sb.append("\n   HEX: ").append(e.hex)
            }
            sb.append('\n')
        }
        return sb.toString()
    }
}
