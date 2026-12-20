package com.lloyd.universalremote

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.ConsumerIrManager
import android.widget.RemoteViews
import android.widget.Toast

class AcRemoteWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_POWER = "com.lloyd.universalremote.WIDGET_POWER"
        const val ACTION_TEMP_UP = "com.lloyd.universalremote.WIDGET_UP"
        const val ACTION_TEMP_DOWN = "com.lloyd.universalremote.WIDGET_DOWN"
        const val ACTION_BEE_24 = "com.lloyd.universalremote.WIDGET_24"

        fun updateAllWidgets(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, AcRemoteWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                AcRemoteWidgetProvider().onUpdate(context, mgr, ids)
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val prefs = context.getSharedPreferences("lloyd_pro_remote", Context.MODE_PRIVATE)
        val roomIdx = prefs.getInt("active_room", 0).coerceAtLeast(0)
        val roomName = prefs.getString("room_name_$roomIdx", "Room ${roomIdx + 1}") ?: "Room ${roomIdx + 1}"
        val tempC = prefs.getInt("room_${roomIdx}_tempC", 24)
        val power = prefs.getBoolean("room_${roomIdx}_power", false)
        val mode = prefs.getString("room_${roomIdx}_mode", "COOL") ?: "COOL"

        for (id in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_ac_remote)
            views.setTextViewText(R.id.widgetRoomTitle, roomName)
            views.setTextViewText(R.id.widgetTempStatus, if (power) "${tempC}°C • $mode" else "${tempC}°C • OFF")

            views.setOnClickPendingIntent(R.id.widgetBtnPower, pending(context, ACTION_POWER, 1))
            views.setOnClickPendingIntent(R.id.widgetBtnUp, pending(context, ACTION_TEMP_UP, 2))
            views.setOnClickPendingIntent(R.id.widgetBtnDown, pending(context, ACTION_TEMP_DOWN, 3))
            views.setOnClickPendingIntent(R.id.widgetBtnBee24, pending(context, ACTION_BEE_24, 4))

            val openIntent = Intent(context, MainActivity::class.java)
            val openPi = PendingIntent.getActivity(context, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(R.id.widgetRoomTitle, openPi)

            appWidgetManager.updateAppWidget(id, views)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in listOf(ACTION_POWER, ACTION_TEMP_UP, ACTION_TEMP_DOWN, ACTION_BEE_24)) return

        val prefs = context.getSharedPreferences("lloyd_pro_remote", Context.MODE_PRIVATE)
        val roomIdx = prefs.getInt("active_room", 0).coerceAtLeast(0)
        val rk = { s: String -> "room_${roomIdx}_$s" }

        val state = RemoteState(
            codebase = prefs.getString(rk("codebase"), "LLOYD-HAVELLS") ?: "LLOYD-HAVELLS",
            power = prefs.getBoolean(rk("power"), false),
            mode = prefs.getString(rk("mode"), "COOL") ?: "COOL",
            tempC = prefs.getInt(rk("tempC"), 24),
            fan = prefs.getString(rk("fan"), "AUTO") ?: "AUTO"
        )

        when (action) {
            ACTION_POWER -> {
                state.power = !state.power
                if (state.power && state.tempC < 24 && state.mode in listOf("COOL", "DRY", "Ai/AUTO")) {
                    state.tempC = 24
                }
            }
            ACTION_TEMP_UP -> {
                state.power = true
                state.tempC = (state.tempC + 1).coerceIn(16, 30)
            }
            ACTION_TEMP_DOWN -> {
                state.power = true
                state.tempC = (state.tempC - 1).coerceIn(16, 30)
            }
            ACTION_BEE_24 -> {
                state.power = true
                state.mode = "COOL"
                state.tempC = 24
            }
        }

        prefs.edit()
            .putBoolean(rk("power"), state.power)
            .putInt(rk("tempC"), state.tempC)
            .putString(rk("mode"), state.mode)
            .apply()

        val ir = context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
        if (ir?.hasIrEmitter() == true) {
            val bytes = LloydIrEncoder.buildBytes(state)
            val pattern = LloydIrEncoder.toPulsePattern(bytes, state.codebase)
            runCatching { ir.transmit(LloydIrEncoder.CARRIER_FREQUENCY_HZ, pattern) }
        } else {
            Toast.makeText(context, "No IR blaster on this phone", Toast.LENGTH_SHORT).show()
        }

        updateAllWidgets(context)
    }

    private fun pending(context: Context, action: String, reqCode: Int): PendingIntent {
        val i = Intent(context, AcRemoteWidgetProvider::class.java).apply { this.action = action }
        return PendingIntent.getBroadcast(context, reqCode, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
