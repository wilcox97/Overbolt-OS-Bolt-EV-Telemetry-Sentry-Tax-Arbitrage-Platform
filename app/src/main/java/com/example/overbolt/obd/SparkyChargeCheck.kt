package com.example.overbolt.obd

import java.util.Locale

/**
 * READ-ONLY charging check. Every request is service 22 (read data) or 03/07/0A (read codes).
 * PID meanings and scaling come from the OBDb Chevrolet-Bolt-EV signal set.
 * [send] is any function that sends one ELM327 command and returns the raw reply.
 */
object SparkyChargeCheck {

    class Item(val header: String, val rx: String, val pid: String, val name: String, val decode: (IntArray) -> String)

    private fun num(v: Double, unit: String) = String.format(Locale.US, "%.2f %s", v, unit).trim()
    private fun u16(b: IntArray): Int = if (b.size >= 2) b[0] * 256 + b[1] else b[0]
    private fun s16(b: IntArray): Int = u16(b).let { if (b.size >= 2 && it > 32767) it - 65536 else it }
    private val rawCode: (IntArray) -> String = { b -> "raw code ${b[0]}" }

    val ITEMS: List<Item> = buildList {
        for (i in 0 until 8) {
            add(Item("7E1", "7E9", String.format(Locale.US, "%04X", 0x248C + i), "Contactor open reason ${i + 1}", rawCode))
        }
        fun bat(pid: String, name: String, d: (IntArray) -> String) = add(Item("7E4", "7EC", pid, name, d))
        bat("4531", "Charging level") { b ->
            when (b[0]) { 0 -> "Not charging"; 1 -> "Level 1 AC"; 2 -> "Level 2 AC"; 3 -> "DC"; else -> "raw code ${b[0]}" }
        }
        bat("4545", "Control pilot voltage") { num(it[0] / 20.0, "V") }
        bat("4546", "Control pilot duty") { num(it[0] * 20 / 51.0, "%") }
        bat("43BB", "Plug proximity voltage") { num(it[0] / 51.0, "V") }
        bat("4533", "Charger AC amps requested") { num(it[0] * 0.3, "A") }
        bat("4368", "Charger AC voltage") { num(it[0] * 2.0, "V") }
        bat("4369", "Charger AC current") { num(it[0] / 5.0, "A") }
        bat("436B", "Charger HV voltage") { num(u16(it) / 2.0, "V") }
        bat("436C", "Charger HV current") { num(s16(it) / 20.0, "A") }
        bat("4558", "Charger HV interlock circuit", rawCode)
        bat("4559", "Charger HV interlock status", rawCode)
        bat("4310", "Main HV interlock circuit", rawCode)
        bat("4311", "Main HV interlock status", rawCode)
        bat("430E", "Contactor commands", rawCode)
        bat("41EC", "HV isolation (active test)") { num(u16(it).toDouble(), "ohms (scale unconfirmed)") }
        bat("43A6", "HV isolation test") { num(it[0] * 25.0, "kohm") }
        bat("432D", "Battery pack voltage") { num(u16(it) * 13 / 25.0, "V") }
        bat("8334", "Battery charge") { num(it[0] * 100 / 255.0, "%") }
    }

    /** Pulls the data bytes for [pid] out of a raw reply, or null when the car refused or stayed silent. */
    fun payload(raw: String, pid: String, rx: String): IntArray? {
        val marker = "62" + pid.uppercase(Locale.US)
        for (lineRaw in raw.uppercase(Locale.US).split('\r', '\n', '>')) {
            val line = lineRaw.filter { it in '0'..'9' || it in 'A'..'F' }
            // Header (3) + length byte (2) + 62 + PID + data
            if (!line.startsWith(rx) || line.length < 5 + marker.length) continue
            val len = line.substring(3, 5).toInt(16)
            if (len !in 4..7 || !line.startsWith(marker, 5)) continue
            val start = 5 + marker.length
            val end = minOf(line.length, 5 + len * 2)
            val bytes = line.substring(start, end).chunked(2).filter { it.length == 2 }.map { it.toInt(16) }
            if (bytes.isNotEmpty()) return bytes.toIntArray()
        }
        return null
    }

    /** Short, honest reason when there is no value. */
    fun failure(raw: String): String {
        val r = raw.uppercase(Locale.US).filter { !it.isWhitespace() }
        return when {
            r.isEmpty() || r == ">" -> "no reply from adapter"
            r.contains("NODATA") -> "no answer (module asleep?)"
            r.contains("7F22") -> "car refused this read"
            else -> "unreadable: ${raw.replace('\r', ' ').replace('\n', ' ').replace(">", "").trim().take(40)}"
        }
    }

    suspend fun run(send: suspend (String) -> String): List<String> {
        val out = mutableListOf<String>()
        for (cmd in listOf("ATE0", "ATL0", "ATS0", "ATH1", "ATSP6", "ATST96", "ATCAF1")) send(cmd)
        val volts = send("ATRV").replace(">", "").trim()
        out += "12V at OBD port: ${volts.ifBlank { "no reply" }}"
        var current = ""
        for (item in ITEMS) {
            if (item.header != current) {
                send("ATCRA${item.rx}")
                send("ATSH${item.header}")
                current = item.header
            }
            val raw = send("22${item.pid}")
            val value = payload(raw, item.pid, item.rx)?.let(item.decode) ?: failure(raw)
            out += "${item.name}: $value  [${item.pid}]"
        }
        // Codes are saved exactly as the car sent them: no decoding, so nothing is lost.
        send("ATCRA")
        send("ATSH7DF")
        for ((cmd, name) in listOf("03" to "Stored codes", "07" to "Pending codes", "0A" to "Permanent codes")) {
            val raw = send(cmd).replace(">", "").trim().split('\r', '\n').filter { it.isNotBlank() }.joinToString(" / ")
            out += "$name (raw): ${raw.ifBlank { "no reply" }}"
        }
        return out
    }
}
