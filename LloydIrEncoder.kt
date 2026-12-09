package com.lloyd.universalremote

enum class AcProfile(
    val displayName: String,
    val modes: List<String>,
    val defaultCodebase: String,
    val supportsHSwing: Boolean = true,
    val supportsSixInOne: Boolean = true,
    val supportsSilent: Boolean = true,
    val supportsDg: Boolean = true,
    val supportsIceClean: Boolean = true,
    val supportsHumidity: Boolean = true,
    val supportsIaq: Boolean = true,
    val supportsMyMode: Boolean = true,
    val supportsWifi: Boolean = true
) {
    SPLIT_INVERTER("Split Inverter 6-in-1", listOf("COOL", "DRY", "FAN", "Ai/AUTO"), "PULSE-01"),
    HOT_COLD("Hot & Cold AC", listOf("COOL", "DRY", "FAN", "Ai/AUTO", "HEAT"), "OEM-GREE", supportsDg = false, supportsIaq = false),
    WINDOW_AC("Window AC", listOf("COOL", "DRY", "FAN", "AUTO"), "OEM-MIDEA", false, false, false, false, false, false, false, false, false),
    SMART_IAQ("Smart WiFi / IAQ", listOf("COOL", "DRY", "FAN", "Ai/AUTO"), "OEM-HAIER"),
    UNIVERSAL_ALL("All-Models Universal", listOf("COOL", "DRY", "FAN", "Ai/AUTO", "HEAT"), "PULSE-01")
}

data class RemoteState(
    var profile: AcProfile = AcProfile.SPLIT_INVERTER,
    var codebase: String = "PULSE-01",
    var power: Boolean = false,
    var mode: String = "COOL",
    var tempC: Int = 24,
    var lastTempC: Int = 24,
    var fan: String = "AUTO",
    var vSwing: String = "P3",
    var hSwing: String = "CTR",
    var sixInOneIdx: Int = 0,
    var turbo: Boolean = false,
    var eco: Boolean = false,
    var sleep: Boolean = false,
    var silent: Boolean = false,
    var dg: Boolean = false,
    var iceClean: Boolean = false,
    var puroAir: Boolean = false,
    var humidityMode: Boolean = false,
    var displayOn: Boolean = true,
    var wifiOn: Boolean = true,
    var childLock: Boolean = false,
    var timerOnHours: Int = 0,
    var timerOffHours: Int = 0,
    var bee24Rule: Boolean = true
)

object LloydIrEncoder {
    const val CARRIER_FREQUENCY_HZ = 38000

    private val vSwingList = listOf("AUTO", "P1", "P2", "P3", "P4", "P5")
    private val hSwingList = listOf("AUTO", "LEFT", "C-LEFT", "CTR", "C-RIGHT", "RIGHT")

    fun buildBytes(state: RemoteState): IntArray {
        val prefix = when (state.codebase) {
            "OEM-GREE" -> 0xA2
            "OEM-HAIER" -> 0xA6
            "OEM-MIDEA" -> 0xB2
            else -> 0xC3
        }
        val modeCode = when (state.mode) {
            "COOL" -> 1
            "DRY" -> 2
            "FAN" -> 3
            "HEAT" -> 4
            else -> 0
        }
        val fanCode = when (state.fan) {
            "SILENT" -> 1
            "LOW" -> 2
            "MEDIUM" -> 3
            "HIGH" -> 4
            else -> 0
        }
        val flags = (if (state.turbo) 0x01 else 0) or
            (if (state.eco) 0x02 else 0) or
            (if (state.sleep) 0x04 else 0) or
            (if (state.dg) 0x08 else 0) or
            (if (state.iceClean) 0x10 else 0) or
            (if (state.puroAir) 0x20 else 0)

        val vIdx = vSwingList.indexOf(state.vSwing).coerceAtLeast(0)
        val hIdx = hSwingList.indexOf(state.hSwing).coerceAtLeast(0)

        val raw = IntArray(13)
        raw[0] = prefix
        raw[1] = if (state.power) (0x10 + (state.tempC - 16)) else 0x00
        raw[2] = (modeCode shl 5) or fanCode
        raw[3] = flags
        raw[4] = (vIdx and 0x0F) or ((hIdx and 0x0F) shl 4)
        raw[5] = state.sixInOneIdx and 0x0F
        raw[6] = state.timerOnHours and 0x1F
        raw[7] = state.timerOffHours and 0x1F
        raw[8] = if (state.displayOn) 0x01 else 0x00
        raw[9] = if (state.wifiOn) 0x02 else 0x00
        raw[10] = 0x00
        raw[11] = 0x00
        raw[12] = raw.slice(0..11).sum() and 0xFF
        return raw
    }

    fun toPulsePattern(bytes: IntArray): IntArray {
        val pulses = ArrayList<Int>(2 + bytes.size * 16 + 1)
        // Standard AC NEC-style header
        pulses.add(9000)
        pulses.add(4500)
        for (b in bytes) {
            for (bit in 7 downTo 0) {
                pulses.add(560)
                pulses.add(if (((b shr bit) and 1) == 1) 1690 else 560)
            }
        }
        pulses.add(560)
        return pulses.toIntArray()
    }

    fun formatHex(bytes: IntArray): String =
        bytes.joinToString(" ") { "0x%02X".format(it) }
}
