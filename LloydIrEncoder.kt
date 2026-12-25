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

data class IndianBrand(
    val name: String,
    val protocols: List<String>
)

data class RemoteState(
    var profile: AcProfile = AcProfile.SPLIT_INVERTER,
    var codebase: String = "LLOYD-HAVELLS",
    var brandName: String = "Lloyd (Havells)",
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

    val allCodebases = listOf(
        "LLOYD-HAVELLS",
        "GODREJ-INVERTER",
        "OEM-GREE",
        "OEM-MIDEA",
        "OEM-LG",
        "OEM-DAIKIN",
        "OEM-SAMSUNG",
        "OEM-HAIER",
        "OEM-TCL",
        "OEM-KELVINATOR"
    )

    val indianBrands = listOf(
        IndianBrand("All Indian Brands (Universal)", allCodebases),
        IndianBrand("Lloyd (Havells)", listOf("LLOYD-HAVELLS", "OEM-GREE", "OEM-MIDEA", "OEM-HAIER", "OEM-TCL", "OEM-KELVINATOR")),
        IndianBrand("Voltas (Tata)", listOf("OEM-GREE", "OEM-MIDEA", "OEM-TCL", "OEM-HAIER")),
        IndianBrand("Daikin", listOf("OEM-DAIKIN", "OEM-GREE", "OEM-MIDEA")),
        IndianBrand("LG", listOf("OEM-LG", "OEM-MIDEA", "OEM-GREE")),
        IndianBrand("Samsung", listOf("OEM-SAMSUNG", "OEM-MIDEA", "OEM-GREE")),
        IndianBrand("Blue Star", listOf("OEM-GREE", "OEM-MIDEA", "OEM-HAIER", "OEM-TCL")),
        IndianBrand("Hitachi", listOf("OEM-MIDEA", "OEM-GREE", "OEM-DAIKIN")),
        IndianBrand("Panasonic", listOf("OEM-MIDEA", "OEM-DAIKIN", "OEM-GREE")),
        IndianBrand("O General (Fujitsu)", listOf("OEM-DAIKIN", "OEM-GREE", "OEM-MIDEA")),
        IndianBrand("Godrej", listOf("GODREJ-INVERTER", "OEM-GREE", "OEM-MIDEA", "OEM-TCL")),
        IndianBrand("Carrier", listOf("OEM-MIDEA", "OEM-GREE", "OEM-TCL")),
        IndianBrand("Haier", listOf("OEM-HAIER", "OEM-GREE", "OEM-MIDEA")),
        IndianBrand("Whirlpool", listOf("OEM-MIDEA", "OEM-GREE", "OEM-KELVINATOR")),
        IndianBrand("TCL / iFFALCON", listOf("OEM-TCL", "OEM-MIDEA", "OEM-GREE")),
        IndianBrand("IFB", listOf("OEM-GREE", "OEM-MIDEA", "OEM-HAIER")),
        IndianBrand("Midea", listOf("OEM-MIDEA", "OEM-GREE")),
        IndianBrand("Kelvinator / Electrolux", listOf("OEM-KELVINATOR", "OEM-GREE", "OEM-MIDEA")),
        IndianBrand("Onida", listOf("OEM-GREE", "OEM-MIDEA", "OEM-TCL")),
        IndianBrand("Croma / MarQ / AmazonBasics", listOf("OEM-MIDEA", "OEM-GREE", "OEM-TCL")),
        IndianBrand("Hisense / Toshiba", listOf("OEM-MIDEA", "OEM-GREE", "OEM-KELVINATOR"))
    )

    fun protocolLabel(codebase: String): String = when (codebase) {
        "LLOYD-HAVELLS" -> "LLOYD-HAVELLS (Havells / Lloyd)"
        "GODREJ-INVERTER" -> "GODREJ-INVERTER (Godrej 96-bit Convertible / i-Sense)"
        "OEM-GREE" -> "OEM-GREE (Voltas / Blue Star / Godrej / IFB)"
        "OEM-MIDEA" -> "OEM-MIDEA (Carrier / Croma / Hitachi / Panasonic)"
        "OEM-LG" -> "OEM-LG (LG Dual Inverter / Split)"
        "OEM-DAIKIN" -> "OEM-DAIKIN (Daikin / O General)"
        "OEM-SAMSUNG" -> "OEM-SAMSUNG (Samsung WindFree / Split)"
        "OEM-HAIER" -> "OEM-HAIER (Haier Kinouchi / Heavy Duty)"
        "OEM-TCL" -> "OEM-TCL (TCL / Thomson / iFFALCON)"
        "OEM-KELVINATOR" -> "OEM-KELVINATOR (Kelvinator / Whirlpool)"
        else -> codebase
    }

    private val vSwingList = listOf("AUTO", "P1", "P2", "P3", "P4", "P5")

    fun buildBytes(state: RemoteState): IntArray {
        return when (state.codebase) {
            "LLOYD-HAVELLS" -> buildLloydHavellsBytes(state)
            "GODREJ-INVERTER" -> buildGodrejBytes(state)
            "OEM-GREE" -> buildGreeBytes(state)
            "OEM-MIDEA" -> buildCoolixBytes(state)
            "OEM-LG" -> buildLgBytes(state)
            "OEM-DAIKIN" -> buildDaikinBytes(state)
            "OEM-SAMSUNG" -> buildSamsungBytes(state)
            "OEM-HAIER" -> buildHaierBytes(state)
            "OEM-TCL" -> buildTcl112Bytes(state)
            "OEM-KELVINATOR" -> buildKelvinatorBytes(state)
            else -> buildLloydHavellsBytes(state)
        }
    }

    // Verified Godrej 12-byte (96-bit) protocol (from 0xPiyush/irtxrx src/protocols/godrej.ts)
    // Equal ~3200us header mark/space, fixed 0x14 0x27 preamble, nibble-sum checksum over bytes 2..10, MSB-first
    private fun buildGodrejBytes(state: RemoteState): IntArray {
        val d = IntArray(12)
        d[0] = 0x14
        d[1] = 0x27

        val temp = state.tempC.coerceIn(16, 31)
        val mode = when (state.mode) {
            "COOL" -> 2
            "DRY" -> 3
            "FAN" -> 5
            "HEAT" -> 6
            else -> 1 // Auto / Ai/AUTO
        }
        // Byte 2: temp (7–4 = °C-16), power (bit 3), mode (2–0)
        d[2] = (((temp - 16) and 0x0F) shl 4) or
            ((if (state.power) 1 else 0) shl 3) or
            (mode and 0x07)

        // Byte 3: V-swing (bit 7), i-Sense temp (6–0, 0 when i-Sense off)
        d[3] = if (state.vSwing == "AUTO") 0x80 else 0

        // Byte 4: reserved
        d[4] = 0

        // Timer: byte 5 minutes (0–5) + sleep (bit 6) + timer +12h (bit 7), byte 6 enable (bit 6), byte 8 hours%12 (7–4)
        val mins = (if (state.timerOffHours > 0) state.timerOffHours * 60 else state.timerOnHours * 60).coerceIn(0, 24 * 60)
        val hours = mins / 60
        val minute = mins % 60
        d[5] = (minute and 0x3F) or
            ((if (state.sleep) 1 else 0) shl 6) or
            ((if (hours >= 12) 1 else 0) shl 7)
        val timerEnabled = mins > 0
        d[6] = (if (timerEnabled) 1 else 0) shl 6
        d[8] = ((hours % 12) and 0x0F) shl 4

        // Byte 7: convert / 5-in-1 (2–0), display (bit 6)
        val convertLevel = state.sixInOneIdx.coerceIn(0, 5)
        d[7] = (convertLevel and 0x07) or ((if (state.displayOn) 1 else 0) shl 6)

        // Byte 9: turbo (bit 7, active-low), i-Sense enable (bit 2)
        d[9] = if (state.turbo) 0 else 0x80

        // Byte 10: fan (one-hot, high nibble)
        d[10] = when (state.fan) {
            "LOW", "SILENT" -> 0x10
            "MEDIUM" -> 0x20
            "HIGH" -> 0x40
            else -> 0x80 // Auto
        }

        // Byte 11: checksum = sum of nibbles of bytes 2..10 mod 256
        var sum = 0
        for (i in 2..10) {
            sum += (d[i] shr 4) + (d[i] and 0x0F)
        }
        d[11] = sum and 0xFF
        return d
    }

    private fun encodeGodrej(bytes: IntArray): IntArray {
        val p = ArrayList<Int>(2 + bytes.size * 16 + 1)
        p.add(3200) // HDR_MARK
        p.add(3200) // HDR_SPACE
        for (b in bytes) {
            for (bit in 7 downTo 0) {
                p.add(488) // BIT_MARK
                p.add(if (((b shr bit) and 1) == 1) 1160 else 408) // ONE_SPACE / ZERO_SPACE
            }
        }
        p.add(488) // footer mark
        return p.toIntArray()
    }

    // Verified Havells/Lloyd 15-byte (120-bit) protocol
    private fun buildLloydHavellsBytes(state: RemoteState): IntArray {
        val data = IntArray(15)
        data[0] = 0x36
        data[1] = 0x0F

        val modeByte = when (state.mode) {
            "FAN" -> 0x01
            "HEAT" -> 0x02
            "DRY" -> 0x04
            "COOL" -> 0x08
            else -> 0x10
        }
        val fanByte = when (state.fan) {
            "HIGH" -> 0x20
            "MEDIUM" -> 0x40
            "LOW", "SILENT" -> 0x80
            else -> 0xE0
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

    // Verified Gree AC 64-bit protocol (Voltas / Blue Star / Godrej / IFB)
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

    // LG 28-bit AC protocol (8500, 4250 header; 500 mark; 1600/550 space)
    private fun buildLgBytes(state: RemoteState): IntArray {
        if (!state.power) return intArrayOf(0x88, 0xC0, 0x05, 0x10)
        val modeNibble = when (state.mode) { "COOL" -> 0x0; "DRY" -> 0x1; "FAN" -> 0x2; "HEAT" -> 0x4; else -> 0x3 }
        val tempNibble = (state.tempC - 15).coerceIn(1, 15)
        val fanNibble = when (state.fan) { "LOW", "SILENT" -> 0x0; "MEDIUM" -> 0x2; "HIGH" -> 0x4; else -> 0x5 }
        val b0 = 0x88
        val b1 = modeNibble and 0x0F
        val b2 = ((tempNibble and 0x0F) shl 4) or (fanNibble and 0x0F)
        val nibSum = ((b0 shr 4) + (b0 and 0xF) + (b1 shr 4) + (b1 and 0xF) + (b2 shr 4) + (b2 and 0xF)) and 0x0F
        val b3 = nibSum shl 4
        return intArrayOf(b0, b1, b2, b3)
    }

    // Daikin AC protocol (3650, 1623 header; 428 mark; 1280/428 space)
    private fun buildDaikinBytes(state: RemoteState): IntArray {
        val raw = IntArray(19)
        raw[0] = 0x11; raw[1] = 0xDA; raw[2] = 0x27; raw[3] = 0x00; raw[4] = 0x00
        val modeBits = when (state.mode) { "DRY" -> 0x20; "COOL" -> 0x30; "HEAT" -> 0x40; "FAN" -> 0x60; else -> 0x00 }
        raw[5] = modeBits or (if (state.power) 0x01 else 0x00)
        raw[6] = (state.tempC.coerceIn(16, 30) * 2) and 0xFF
        val fanNibble = when (state.fan) { "LOW", "SILENT" -> 0x30; "MEDIUM" -> 0x50; "HIGH" -> 0x70; else -> 0xA0 }
        raw[8] = fanNibble or (if (state.vSwing == "AUTO") 0x0F else 0x00)
        raw[13] = if (state.turbo) 0x01 else 0x00
        raw[16] = if (state.eco) 0x04 else 0x00
        raw[18] = raw.slice(0..17).sum() and 0xFF
        return raw
    }

    // Samsung AC protocol (690, 17844 header; 500 mark; 1432/436 space)
    private fun buildSamsungBytes(state: RemoteState): IntArray {
        val raw = IntArray(14)
        raw[0] = 0x02; raw[1] = 0x92; raw[2] = 0x0F; raw[3] = 0x00; raw[4] = 0x00; raw[5] = 0x00; raw[6] = 0xF0
        raw[7] = 0x01; raw[8] = 0xD2; raw[9] = 0x0F
        raw[10] = if (state.power) 0x00 else 0xC0
        raw[11] = ((state.tempC - 16).coerceIn(0, 14) shl 4)
        val modeBits = when (state.mode) { "COOL" -> 0x01; "DRY" -> 0x02; "FAN" -> 0x03; "HEAT" -> 0x04; else -> 0x00 }
        val fanBits = when (state.fan) { "LOW", "SILENT" -> 0x20; "MEDIUM" -> 0x40; "HIGH" -> 0x50; else -> 0x00 }
        raw[12] = modeBits or fanBits
        raw[13] = if (state.power) 0xF0 else 0xC0
        return raw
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
            "GODREJ-INVERTER" -> encodeGodrej(bytes)
            "OEM-GREE" -> encodeGree(bytes)
            "OEM-MIDEA" -> encodeCoolix(bytes)
            "OEM-LG" -> encodeLg(bytes)
            "OEM-DAIKIN" -> encodeDaikin(bytes)
            "OEM-SAMSUNG" -> encodeSamsung(bytes)
            "OEM-HAIER" -> encodeHaier(bytes)
            "OEM-TCL" -> encodeTcl112(bytes)
            "OEM-KELVINATOR" -> encodeGree(bytes)
            else -> encodeLloydHavells(bytes)
        }
    }

    fun toPulsePattern(bytes: IntArray): IntArray {
        return when (bytes.size) {
            15 -> encodeLloydHavells(bytes)
            12 -> encodeGodrej(bytes)
            8, 16 -> encodeGree(bytes)
            3 -> encodeCoolix(bytes)
            4 -> encodeLg(bytes)
            19 -> encodeDaikin(bytes)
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

    private fun encodeLg(bytes: IntArray): IntArray {
        val p = ArrayList<Int>(64)
        p.add(8500); p.add(4250)
        // 28 bits MSB-first (3 full bytes + high 4 bits of bytes[3])
        for (i in 0..2) {
            for (bit in 7 downTo 0) { p.add(500); p.add(if (((bytes[i] shr bit) and 1) == 1) 1600 else 550) }
        }
        for (bit in 7 downTo 4) { p.add(500); p.add(if (((bytes[3] shr bit) and 1) == 1) 1600 else 550) }
        p.add(500)
        return p.toIntArray()
    }

    private fun encodeDaikin(bytes: IntArray): IntArray {
        val p = ArrayList<Int>(320)
        // Frame 1 wake-up + Frame 2 state
        p.add(3650); p.add(1623)
        for (b in bytes) {
            for (bit in 0..7) { p.add(428); p.add(if (((b shr bit) and 1) == 1) 1280 else 428) }
        }
        p.add(428)
        return p.toIntArray()
    }

    private fun encodeSamsung(bytes: IntArray): IntArray {
        val p = ArrayList<Int>(250)
        p.add(690); p.add(17844)
        p.add(3000); p.add(9000)
        for (i in 0..6) {
            for (bit in 0..7) { p.add(500); p.add(if (((bytes[i] shr bit) and 1) == 1) 1432 else 436) }
        }
        p.add(500); p.add(2886)
        p.add(3000); p.add(9000)
        for (i in 7..13) {
            for (bit in 0..7) { p.add(500); p.add(if (((bytes[i] shr bit) and 1) == 1) 1432 else 436) }
        }
        p.add(500)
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
