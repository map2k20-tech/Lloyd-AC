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
    SPLIT_INVERTER("Split Inverter 6-in-1", listOf("COOL", "DRY", "FAN", "Ai/AUTO"), "LLOYD-HAVELLS"),
    HOT_COLD("Hot & Cold AC", listOf("COOL", "DRY", "FAN", "Ai/AUTO", "HEAT"), "LLOYD-HAVELLS", supportsDg = false, supportsIaq = false),
    WINDOW_AC("Window AC", listOf("COOL", "DRY", "FAN", "AUTO"), "OEM-MIDEA", false, false, false, false, false, false, false, false, false),
    SMART_IAQ("Smart WiFi / IAQ", listOf("COOL", "DRY", "FAN", "Ai/AUTO"), "LLOYD-HAVELLS"),
    UNIVERSAL_ALL("All-Models Universal", listOf("COOL", "DRY", "FAN", "Ai/AUTO", "HEAT"), "LLOYD-HAVELLS")
}

data class RemoteState(
    var profile: AcProfile = AcProfile.SPLIT_INVERTER,
    var codebase: String = "LLOYD-HAVELLS",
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
            "LLOYD-HAVELLS" -> buildLloydHavellsBytes(state)
            "OEM-GREE" -> buildGreeBytes(state)
            "OEM-MIDEA" -> buildCoolixBytes(state)
            "OEM-HAIER" -> buildHaierBytes(state)
            "OEM-TCL" -> buildTcl112Bytes(state)
            "OEM-KELVINATOR" -> buildKelvinatorBytes(state)
            else -> buildLloydHavellsBytes(state)
        }
    }

    // Verified Havells/Lloyd 15-byte (120-bit) protocol:
    // No header, MSB-first, 1020us mark, 2540us one-space, 580us zero-space, 1020us footer mark
    private fun buildLloydHavellsBytes(state: RemoteState): IntArray {
        val data = IntArray(15)
        data[0] = 0x36
        data[1] = 0x0F

        val modeByte = when (state.mode) {
            "FAN" -> 0x01
            "HEAT" -> 0x02
            "DRY" -> 0x04
            "COOL" -> 0x08
            else -> 0x10 // Auto / Ai
        }
        val fanByte = when (state.fan) {
            "HIGH" -> 0x20
            "MEDIUM" -> 0x40
            "LOW", "SILENT" -> 0x80
            else -> 0xE0 // Auto
        }
        data[2] = (fanByte and 0xE0) or (modeByte and 0x1F)

        val swingV = when (state.vSwing) {
            "P1" -> 1
            "P2" -> 2
            "P3" -> 3
            "P4" -> 4
            "P5" -> 5
            "AUTO" -> 7
            else -> 0
        }
        data[3] = (if (state.power) 0x80 else 0) or
            (if (state.sleep) 0x40 else 0) or
            (if (state.turbo) 0x20 else 0) or
            (swingV and 0x0F)

        data[4] = state.tempC.coerceIn(16, 30) shl 1

        val isHSwingOn = state.hSwing == "AUTO"
        data[9] = (if (modeByte == 0x01) 0x80 else 0) or
            (if (state.displayOn) 0x08 else 0) or
            (if (isHSwingOn) 0x02 else 0)

        data[10] = 0x80 or (if (state.eco) 0x03 else 0)

        val sum = data.slice(0..13).sum()
        data[14] = sum.inv() and 0xFF
        return data
    }

    private fun encodeLloydHavells(bytes: IntArray): IntArray {
        val p = ArrayList<Int>(bytes.size * 16 + 1)
        for (b in bytes) {
            for (bit in 7 downTo 0) {
                p.add(1020)
                p.add(if (((b shr bit) and 1) == 1) 2540 else 580)
            }
        }
        p.add(1020)
        return p.toIntArray()
    }

    // Verified Gree AC 64-bit protocol
    private fun buildGreeBytes(state: RemoteState): IntArray {
        val modeBits = when (state.mode) { "COOL" -> 1; "DRY" -> 2; "FAN" -> 3; "HEAT" -> 4; else -> 0 }
        val fanBits = when (state.fan) { "LOW", "SILENT" -> 1; "MEDIUM" -> 2; "HIGH" -> 3; else -> 0 }
        val b0 = (modeBits and 0x07) or ((if (state.power) 1 else 0) shl 3) or ((fanBits and 0x03) shl 4) or
            ((if (state.vSwing == "AUTO") 1 else 0) shl 6) or ((if (state.sleep) 1 else 0) shl 7)
        val b1 = (state.tempC - 16).coerceIn(0, 14)
        val b2 = ((if (state.turbo) 1 else 0) shl 4) or ((if (state.displayOn) 1 else 0) shl 5)
        val b3 = 0x50
        val vPos = if (state.vSwing == "AUTO") 1 else (vSwingList.indexOf(state.vSwing) + 1).coerceIn(1, 6)
        val hPos = if (state.hSwing == "AUTO") 1 else 0
        val b4 = (vPos and 0x0F) or ((hPos and 0x07) shl 4)
        val b6 = if (state.eco) 0x01 else 0x00
        val sum = ((b0 and 0x0F) + (b1 and 0x0F) + (b2 and 0x0F) + (b3 and 0x0F) +
            ((b4 and 0xF0) shr 4) + ((b6 and 0xF0) shr 4) + 10) and 0x0F
        return intArrayOf(b0, b1, b2, b3, b4, 0x00, b6, sum shl 4)
    }

    // Verified Coolix/Midea 24-bit (+inverted) protocol
    private fun buildCoolixBytes(state: RemoteState): IntArray {
        if (!state.power) return intArrayOf(0xB2, 0x7B, 0xE0)
        val fanBits = when (state.fan) { "LOW", "SILENT" -> 0x90; "MEDIUM" -> 0x50; "HIGH" -> 0x30; else -> 0xB0 }
        val modeBits = when (state.mode) { "COOL" -> 0x00; "DRY" -> 0x04; "FAN" -> 0x04; "HEAT" -> 0x0C; else -> 0x08 }
        val tempMap = intArrayOf(0x0, 0x1, 0x3, 0x2, 0x6, 0x7, 0x5, 0x4, 0xC, 0xD, 0x9, 0x8, 0xA, 0xB, 0xE)
        val tCode = tempMap[(state.tempC - 17).coerceIn(0, 14)] shl 4
        return intArrayOf(0xB2, fanBits or 0x0F, tCode or modeBits)
    }

    // Verified Haier 104-bit protocol
    private fun buildHaierBytes(state: RemoteState): IntArray {
        val raw = IntArray(13)
        raw[0] = 0xA6
        raw[1] = (((state.tempC - 16).coerceIn(0, 14)) shl 4)
        raw[2] = if (state.vSwing == "AUTO") 0xC0 else 0x00
        raw[4] = if (state.power) 0x40 else 0x00
        raw[5] = when (state.fan) { "LOW", "SILENT" -> 0x60; "MEDIUM" -> 0x40; "HIGH" -> 0x20; else -> 0xA0 }
        raw[6] = when (state.mode) { "COOL" -> 0x20; "DRY" -> 0x40; "HEAT" -> 0x80; "FAN" -> 0xC0; else -> 0x00 }
        raw[12] = raw.slice(0..11).sum() and 0xFF
        return raw
    }

    // Verified TCL 112-bit protocol
    private fun buildTcl112Bytes(state: RemoteState): IntArray {
        val raw = IntArray(14)
        raw[0] = 0x23; raw[1] = 0xCB; raw[2] = 0x26; raw[3] = 0x01; raw[4] = 0x00
        raw[5] = if (state.power) 0x24 else 0x20
        raw[6] = when (state.mode) { "HEAT" -> 0x01; "DRY" -> 0x02; "COOL" -> 0x03; "FAN" -> 0x07; else -> 0x08 }
        raw[7] = (31 - state.tempC).coerceIn(0, 15)
        raw[8] = when (state.fan) { "LOW", "SILENT" -> 0x02; "MEDIUM" -> 0x03; "HIGH" -> 0x05; else -> 0x00 } or (if (state.vSwing == "AUTO") 0x38 else 0x00)
        raw[13] = raw.slice(0..12).sum() and 0xFF
        return raw
    }

    private fun buildKelvinatorBytes(state: RemoteState): IntArray {
        val gree = buildGreeBytes(state)
        val raw = IntArray(16)
        for (i in 0..7) raw[i] = gree[i]
        raw[8] = gree[0]; raw[9] = gree[1]; raw[10] = gree[2]; raw[11] = 0x70; raw[15] = gree[7]
        return raw
    }

    fun toPulsePattern(bytes: IntArray, codebase: String = "LLOYD-HAVELLS"): IntArray {
        return when (codebase) {
            "LLOYD-HAVELLS" -> encodeLloydHavells(bytes)
            "OEM-GREE" -> encodeGree(bytes)
            "OEM-MIDEA" -> encodeCoolix(bytes)
            "OEM-HAIER" -> encodeHaier(bytes)
            "OEM-TCL" -> encodeTcl112(bytes)
            "OEM-KELVINATOR" -> encodeGree(bytes)
            else -> encodeLloydHavells(bytes)
        }
    }

    fun toPulsePattern(bytes: IntArray): IntArray {
        return when (bytes.size) {
            15 -> encodeLloydHavells(bytes)
            8, 16 -> encodeGree(bytes)
            3 -> encodeCoolix(bytes)
            13 -> encodeHaier(bytes)
            14 -> encodeTcl112(bytes)
            else -> encodeLloydHavells(bytes)
        }
    }

    private fun encodeGree(bytes: IntArray): IntArray {
        val p = ArrayList<Int>(160)
        p.add(9000); p.add(4500)
        for (i in 0..3) {
            for (bit in 0..7) { p.add(620); p.add(if (((bytes[i] shr bit) and 1) == 1) 1600 else 540) }
        }
        p.add(620); p.add(540); p.add(620); p.add(1600); p.add(620); p.add(540); p.add(620); p.add(19980)
        for (i in 4..7) {
            for (bit in 0..7) { p.add(620); p.add(if (((bytes[i] shr bit) and 1) == 1) 1600 else 540) }
        }
        p.add(620)
        return p.toIntArray()
    }

    private fun encodeCoolix(bytes: IntArray): IntArray {
        val p = ArrayList<Int>(210)
        repeat(2) {
            p.add(4608); p.add(4416)
            for (b in bytes) {
                for (bit in 7 downTo 0) { p.add(560); p.add(if (((b shr bit) and 1) == 1) 1680 else 560) }
                val inv = b xor 0xFF
                for (bit in 7 downTo 0) { p.add(560); p.add(if (((inv shr bit) and 1) == 1) 1680 else 560) }
            }
            p.add(560); p.add(4416)
        }
        return p.toIntArray()
    }

    private fun encodeHaier(bytes: IntArray): IntArray {
        val p = ArrayList<Int>(220)
        p.add(3000); p.add(3000); p.add(3000); p.add(4300)
        for (b in bytes) {
            for (bit in 7 downTo 0) { p.add(550); p.add(if (((b shr bit) and 1) == 1) 1650 else 550) }
        }
        p.add(550)
        return p.toIntArray()
    }

    private fun encodeTcl112(bytes: IntArray): IntArray {
        val p = ArrayList<Int>(2 + bytes.size * 16 + 1)
        p.add(3000); p.add(1650)
        for (b in bytes) {
            for (bit in 0..7) { p.add(500); p.add(if (((b shr bit) and 1) == 1) 1050 else 325) }
        }
        p.add(500)
        return p.toIntArray()
    }

    fun formatHex(bytes: IntArray): String =
        bytes.joinToString(" ") { "0x%02X".format(it) }
}
