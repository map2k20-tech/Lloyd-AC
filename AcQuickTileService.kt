package com.lloyd.universalremote

import android.content.Context
import android.hardware.ConsumerIrManager
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class AcQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTile()
    }

    override fun onClick() {
        super.onClick()
        val prefs = getSharedPreferences("lloyd_pro_remote", Context.MODE_PRIVATE)
        val roomIdx = prefs.getInt("active_room", 0).coerceIn(0, 2)
        val rk = { s: String -> "room_${roomIdx}_$s" }

        val state = RemoteState(
            codebase = prefs.getString(rk("codebase"), "LLOYD-HAVELLS") ?: "LLOYD-HAVELLS",
            power = !prefs.getBoolean(rk("power"), false),
            mode = prefs.getString(rk("mode"), "COOL") ?: "COOL",
            tempC = prefs.getInt(rk("tempC"), 24),
            fan = prefs.getString(rk("fan"), "AUTO") ?: "AUTO"
        )
        if (state.power && state.tempC < 24 && state.mode in listOf("COOL", "DRY", "Ai/AUTO")) {
            state.tempC = 24
        }

        prefs.edit()
            .putBoolean(rk("power"), state.power)
            .putInt(rk("tempC"), state.tempC)
            .apply()

        val ir = getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
        if (ir?.hasIrEmitter() == true) {
            val bytes = LloydIrEncoder.buildBytes(state)
            val pattern = LloydIrEncoder.toPulsePattern(bytes, state.codebase)
            runCatching { ir.transmit(LloydIrEncoder.CARRIER_FREQUENCY_HZ, pattern) }
        }

        AcRemoteWidgetProvider.updateAllWidgets(this)
        syncTile()
    }

    private fun syncTile() {
        val prefs = getSharedPreferences("lloyd_pro_remote", Context.MODE_PRIVATE)
        val roomIdx = prefs.getInt("active_room", 0).coerceIn(0, 2)
        val roomName = prefs.getString("room_name_$roomIdx", "AC") ?: "AC"
        val power = prefs.getBoolean("room_${roomIdx}_power", false)
        val tempC = prefs.getInt("room_${roomIdx}_tempC", 24)

        qsTile?.apply {
            label = "$roomName ${tempC}°C"
            state = if (power) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }
}
