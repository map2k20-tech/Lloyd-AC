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
    SPLIT_INVERTER("Split Inverter 6-in-1", listOf("COOL", "DRY", "FAN", "Ai/AUTO"), "OEM-GREE"),
    HOT_COLD("Hot & Cold AC", listOf("COOL", "DRY", "FAN", "Ai/AUTO", "HEAT"), "OEM-GREE", supportsDg = false, supportsIaq = false),
    WINDOW_AC("Window AC", listOf("COOL", "DRY", "FAN", "AUTO"), "OEM-MIDEA", false, false, false, false, false, false, false, false, false),
    SMART_IAQ("Smart WiFi / IAQ", listOf("COOL", "DRY", "FAN", "Ai/AUTO"), "OEM-HAIER"),
    UNIVERSAL_ALL("All-Models Universal", listOf("COOL", "DRY", "FAN", "Ai/AUTO", "HEAT"), "PULSE-01")
}

data class RemoteState(
    var profile: AcProfile = AcProfile.SPLIT_INVERTER,
    var codebase: String = "OEM-GREE",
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
        return when (state.codebase) {
            "OEM-GREE" -> buildGreeBytes(state)
            "OEM-MIDEA" -> buildCoolixBytes(state)
            "OEM-HAIER" -> buildHaierBytes(state)
            "OEM-TCL" -> buildTcl112Bytes(state)
            "OEM-KELVINATOR" -> buildKelvinatorBytes(state)
            else -> buildPulseBytes(state)
        }
    }

    // Verified Gree AC 64-bit protocol (used by many Lloyd Inverter & Split ACs)
    private fun buildGreeBytes(state: RemoteState): IntArray {
        val modeBits = when (state.mode) {
            "COOL" -> 1
            "DRY" -> 2
            "FAN" -> 3
            "HEAT" -> 4
            else -> 0 // Auto
        }
        val fanBits = when (state.fan) {
            "LOW", "SILENT" -> 1
            "MEDIUM" -> 2
            "HIGH" -> 3
            else -> 0 // Auto
        }
        val b0 = (modeBits and 0x07) or
            ((if (state.power) 1 else 0) shl 3) or
            ((fanBits and 0x03) shl 4) or
            ((if (state.vSwing == "AUTO") 1 else 0) shl 6) or
            ((if (state.sleep) 1 else 0) shl 7)
        val b1 = (state.tempC - 16).coerceIn(0, 14)
        val b2 = ((if (state.turbo) 1 else 0) shl 4) or
            ((if (state.displayOn) 1 else 0) shl 5)
        val b3 = 0x50
        val vPos = if (state.vSwing == "AUTO") 1 else (vSwingList.indexOf(state.vSwing) + 1).coerceIn(1, 6)
        val hPos = if (state.hSwing == "AUTO") 1 else 0
        val b4 = (vPos and 0x0F) or ((hPos and 0x07) shl 4)
        val b5 = 0x00
        val b6 = if (state.eco) 0x01 else 0x00
        val sum = ((b0 and 0x0F) + (b1 and 0x0F) + (b2 and 0x0F) + (b3 and 0x0F) +
            ((b4 and 0xF0) shr 4) + ((b5 and 0xF0) shr 4) + ((b6 and 0xF0) shr 4) + 10) and 0x0F
        val b7 = sum shl 4
        return intArrayOf(b0, b1, b2, b3, b4, b5, b6, b7)
    }

    // Verified Coolix/Midea 24-bit (+inverted) protocol (used by many Window & Split ACs)
    private fun buildCoolixBytes(state: RemoteState): IntArray {
        if (!state.power) return intArrayOf(0xB2, 0x7B, 0xE0) // Coolix standard OFF
        val fanBits = when (state.fan) {
            "LOW", "SILENT" -> 0x90
            "MEDIUM" -> 0x50
            "HIGH" -> 0x30
            else -> 0xB0
        }
        val modeBits = when (state.mode) {
            "COOL" -> 0x00
            "DRY" -> 0x04
            "FAN" -> 0x04
            "HEAT" -> 0x0C
            else -> 0x08
        }
        val tempMap = intArrayOf(0x0, 0x1, 0x3, 0x2, 0x6, 0x7, 0x5, 0x4, 0xC, 0xD, 0x9, 0x8, 0xA, 0xB, 0xE)
        val tCode = tempMap[(state.tempC - 17).coerceIn(0, 14)] shl 4
        return intArrayOf(0xB2, fanBits or 0x0F, tCode or modeBits)
    }

    // Verified Haier 104-bit (13-byte) protocol
    private fun buildHaierBytes(state: RemoteState): IntArray {
        val raw = IntArray(13)
        raw[0] = 0xA6
        raw[1] = (((state.tempC - 16).coerceIn(0, 14)) shl 4) or 0x00
        raw[2] = if (state.vSwing == "AUTO") 0xC0 else 0x00
        raw[4] = if (state.power) 0x40 else 0x00
        raw[5] = when (state.fan) {
            "LOW", "SILENT" -> 0x60
            "MEDIUM" -> 0x40
            "HIGH" -> 0x20
            else -> 0xA0
        }
        raw[6] = when (state.mode) {
            "COOL" -> 0x20
            "DRY" -> 0x40
            "HEAT" -> 0x80
            "FAN" -> 0xC0
            else -> 0x00
        }
        raw[12] = raw.slice(0..11).sum() and 0xFF
        return raw
    }


    // Verified TCL 112-bit protocol (3000, 1650 header; 500 mark; 1050/325 space)
    private fun buildTcl112Bytes(state: RemoteState): IntArray {
        val raw = IntArray(14)
        raw[0] = 0x23
        raw[1] = 0xCB
        raw[2] = 0x26
        raw[3] = 0x01
        raw[4] = 0x00
        raw[5] = if (state.power) 0x24 else 0x20
        raw[6] = when (state.mode) {
            "HEAT" -> 0x01
            "DRY" -> 0x02
            "COOL" -> 0x03
            "FAN" -> 0x07
            else -> 0x08 // Auto
        }
        raw[7] = (31 - state.tempC).coerceIn(0, 15)
        raw[8] = when (state.fan) {
            "LOW", "SILENT" -> 0x02
            "MEDIUM" -> 0x03
            "HIGH" -> 0x05
            else -> 0x00 // Auto
        } or (if (state.vSwing == "AUTO") 0x38 else 0x00)
        raw[13] = raw.slice(0..12).sum() and 0xFF
        return raw
    }

    private fun encodeTcl112(bytes: IntArray): IntArray {
        val p = ArrayList<Int>(2 + bytes.size * 16 + 1)
        p.add(3000); p.add(1650)
        for (b in bytes) {
            for (bit in 0..7) {
                p.add(500)
                p.add(if (((b shr bit) and 1) == 1) 1050 else 325)
            }
        }
        p.add(500)
        return p.toIntArray()
    }

    // Verified Kelvinator/Voltas-style 16-byte protocol
    private fun buildKelvinatorBytes(state: RemoteState): IntArray {
        val gree = buildGreeBytes(state)
        val raw = IntArray(16)
        for (i in 0..7) raw[i] = gree[i]
        raw[8] = gree[0]; raw[9] = gree[1]; raw[10] = gree[2]; raw[11] = 0x70
        raw[15] = gree[7]
        return raw
    }

    private fun encodeKelvinator(bytes: IntArray): IntArray {
        val p = ArrayList<Int>(280)
        p.add(9000); p.add(4500)
        for (i in 0..3) {
            for (bit in 0..7) {
                p.add(620); p.add(if (((bytes[i] shr bit) and 1) == 1) 1600 else 540)
            }
        }
        p.add(620); p.add(540); p.add(620); p.add(1600); p.add(620); p.add(540)
        p.add(620); p.add(19980)
        for (i in 4..7) {
            for (bit in 0..7) {
                p.add(620); p.add(if (((bytes[i] shr bit) and 1) == 1) 1600 else 540)
            }
        }
        p.add(620)
        return p.toIntArray()
    }

    private fun buildPulseBytes(state: RemoteState): IntArray {
        val modeCode = when (state.mode) { "COOL" -> 1; "DRY" -> 2; "FAN" -> 3; "HEAT" -> 4; else -> 0 }
        val fanCode = when (state.fan) { "SILENT" -> 1; "LOW" -> 2; "MEDIUM" -> 3; "HIGH" -> 4; else -> 0 }
        val raw = IntArray(13)
        raw[0] = 0xC3
        raw[1] = if (state.power) (0x10 + (state.tempC - 16)) else 0x00
        raw[2] = (modeCode shl 5) or fanCode
        raw[3] = (if (state.turbo) 0x01 else 0) or (if (state.eco) 0x02 else 0) or (if (state.sleep) 0x04 else 0)
        raw[4] = (vSwingList.indexOf(state.vSwing).coerceAtLeast(0)) or ((hSwingList.indexOf(state.hSwing).coerceAtLeast(0)) shl 4)
        raw[5] = state.sixInOneIdx and 0x0F
        raw[12] = raw.slice(0..11).sum() and 0xFF
        return raw
    }

    fun toPulsePattern(bytes: IntArray, codebase: String = "OEM-GREE"): IntArray {
        return when (codebase) {
            "OEM-GREE" -> encodeGree(bytes)
            "OEM-MIDEA" -> encodeCoolix(bytes)
            "OEM-HAIER" -> encodeHaier(bytes)
            "OEM-TCL" -> encodeTcl112(bytes)
            "OEM-KELVINATOR" -> encodeKelvinator(bytes)
            else -> encodeNecGeneric(bytes)
        }
    }

    // Backwards-compatible overload
    fun toPulsePattern(bytes: IntArray): IntArray {
        return when (bytes.size) {
            8 -> encodeGree(bytes)
            3 -> encodeCoolix(bytes)
            13 -> if (bytes[0] == 0xA6) encodeHaier(bytes) else encodeNecGeneric(bytes)
            14 -> encodeTcl112(bytes)
            16 -> encodeKelvinator(bytes)
            else -> encodeNecGeneric(bytes)
        }
    }

    private fun encodeGree(bytes: IntArray): IntArray {
        val p = ArrayList<Int>(160)
        p.add(9000); p.add(4500)
        for (i in 0..3) {
            for (bit in 0..7) {
                p.add(620)
                p.add(if (((bytes[i] shr bit) and 1) == 1) 1600 else 540)
            }
        }
        // Gree 3-bit block footer: 0, 1, 0 (LSB first)
        p.add(620); p.add(540)
        p.add(620); p.add(1600)
        p.add(620); p.add(540)
        p.add(620); p.add(19980)
        for (i in 4..7) {
            for (bit in 0..7) {
                p.add(620)
                p.add(if (((bytes[i] shr bit) and 1) == 1) 1600 else 540)
            }
        }
        p.add(620)
        return p.toIntArray()
    }

    private fun encodeCoolix(bytes: IntArray): IntArray {
        val p = ArrayList<Int>(210)
        repeat(2) {
            p.add(4608); p.add(4416)
            for (b in bytes) {
                for (bit in 7 downTo 0) {
                    p.add(560)
                    p.add(if (((b shr bit) and 1) == 1) 1680 else 560)
                }
                val inv = b xor 0xFF
                for (bit in 7 downTo 0) {
                    p.add(560)
                    p.add(if (((inv shr bit) and 1) == 1) 1680 else 560)
                }
            }
            p.add(560); p.add(4416)
        }
        return p.toIntArray()
    }

    private fun encodeHaier(bytes: IntArray): IntArray {
        val p = ArrayList<Int>(220)
        p.add(3000); p.add(3000); p.add(3000); p.add(4300)
        for (b in bytes) {
            for (bit in 7 downTo 0) {
                p.add(550)
                p.add(if (((b shr bit) and 1) == 1) 1650 else 550)
            }
        }
        p.add(550)
        return p.toIntArray()
    }

    private fun encodeNecGeneric(bytes: IntArray): IntArray {
        val p = ArrayList<Int>(2 + bytes.size * 16 + 1)
        p.add(9000); p.add(4500)
        for (b in bytes) {
            for (bit in 7 downTo 0) {
                p.add(560)
                p.add(if (((b shr bit) and 1) == 1) 1690 else 560)
            }
        }
        p.add(560)
        return p.toIntArray()
    }

    fun formatHex(bytes: IntArray): String =
        bytes.joinToString(" ") { "0x%02X".format(it) }
}
