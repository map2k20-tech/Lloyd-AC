package com.lloyd.universalremote

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.hardware.ConsumerIrManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private var irManager: ConsumerIrManager? = null
    private var hasIrBlaster = false
    private val state = RemoteState()

    private val fanLevels = listOf("AUTO", "SILENT", "LOW", "MEDIUM", "HIGH")
    private val vSwings = listOf("AUTO", "P1", "P2", "P3", "P4", "P5")
    private val hSwings = listOf("AUTO", "LEFT", "C-LEFT", "CTR", "C-RIGHT", "RIGHT")
    private val sixInOneLabels = listOf("OFF", "C1 (40%)", "C2 (60%)", "C3 (80%)", "C4 (100%)", "C5 (110%)")
    private val codebases = listOf("PULSE-01", "OEM-GREE", "OEM-HAIER", "OEM-MIDEA")

    private var savedMyMode = Triple("COOL", 24, "AUTO")
    private var activeTab = 0

    private lateinit var tvIrStatus: TextView
    private lateinit var tvProfile: TextView
    private lateinit var tvLcdPower: TextView
    private lateinit var tvLcdProtocolBadge: TextView
    private lateinit var tvLcdTemp: TextView
    private lateinit var tvLcdMode: TextView
    private lateinit var tvLcdDetails: TextView
    private lateinit var tvHexFrame: TextView
    private lateinit var lcdCard: LinearLayout
    private lateinit var tabContainer: LinearLayout

    private lateinit var viewRemote: LinearLayout
    private lateinit var viewPresets: LinearLayout
    private lateinit var viewDiagnostics: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        irManager = getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
        hasIrBlaster = irManager?.hasIrEmitter() == true

        loadPrefs()

        tvIrStatus = findViewById(R.id.tvIrStatus)
        tvProfile = findViewById(R.id.tvProfile)
        tvLcdPower = findViewById(R.id.tvLcdPower)
        tvLcdProtocolBadge = findViewById(R.id.tvLcdProtocolBadge)
        tvLcdTemp = findViewById(R.id.tvLcdTemp)
        tvLcdMode = findViewById(R.id.tvLcdMode)
        tvLcdDetails = findViewById(R.id.tvLcdDetails)
        tvHexFrame = findViewById(R.id.tvHexFrame)
        lcdCard = findViewById(R.id.lcdCard)
        tabContainer = findViewById(R.id.tabContainer)

        viewRemote = findViewById(R.id.viewRemote)
        viewPresets = findViewById(R.id.viewPresets)
        viewDiagnostics = findViewById(R.id.viewDiagnostics)

        tvIrStatus.text = if (hasIrBlaster) {
            "IR BLASTER READY • 38 KHZ"
        } else {
            "PREVIEW MODE • NO IR HARDWARE"
        }

        styleStaticSurfaces()
        bindTabs()
        bindButtons()
        bindPresets()
        render()
    }

    private fun dp(value: Int): Float = value * resources.displayMetrics.density

    private fun makeGlassButton(fillHex: String, strokeHex: String, radiusDp: Int = 14): RippleDrawable {
        val shape = GradientDrawable().apply {
            cornerRadius = dp(radiusDp)
            setColor(Color.parseColor(fillHex))
            setStroke(dp(1).toInt(), Color.parseColor(strokeHex))
        }
        return RippleDrawable(ColorStateList.valueOf(Color.parseColor("#3338BDF8")), shape, null)
    }

    private fun styleButton(id: Int, fillHex: String = "#111A2B", strokeHex: String = "#1F2D45", radiusDp: Int = 14) {
        val btn = findViewById<Button>(id)
        btn.backgroundTintList = null
        btn.background = makeGlassButton(fillHex, strokeHex, radiusDp)
    }

    private fun styleStaticSurfaces() {
        tabContainer.background = GradientDrawable().apply {
            cornerRadius = dp(14)
            setColor(Color.parseColor("#0F172A"))
            setStroke(dp(1).toInt(), Color.parseColor("#1E293B"))
        }
        tvHexFrame.background = GradientDrawable().apply {
            cornerRadius = dp(16)
            setColor(Color.parseColor("#050A12"))
            setStroke(dp(1).toInt(), Color.parseColor("#1E293B"))
        }
        styleButton(R.id.btnSwitchProfile, "#111A2B", "#26354D", 18)
        styleButton(R.id.btnCycleCodebase, "#0C2438", "#0284C7", 18)
        styleButton(R.id.btnTempUp, "#162238", "#2B3E5E", 14)
        styleButton(R.id.btnTempDown, "#162238", "#2B3E5E", 14)

        listOf(R.id.presetChill, R.id.presetBee24, R.id.presetSleep, R.id.presetDry).forEach {
            styleButton(it, "#111A2B", "#23324D", 16)
        }
        styleButton(R.id.btnTestPowerAll, "#0284C7", "#38BDF8", 16)
    }

    private fun loadPrefs() {
        val prefs = getSharedPreferences("lloyd_remote", Context.MODE_PRIVATE)
        val profName = prefs.getString("profile", AcProfile.SPLIT_INVERTER.name)
        state.profile = runCatching { AcProfile.valueOf(profName ?: "") }.getOrDefault(AcProfile.SPLIT_INVERTER)
        state.codebase = prefs.getString("codebase", state.profile.defaultCodebase) ?: "PULSE-01"
        state.tempC = prefs.getInt("tempC", 24)
        state.mode = prefs.getString("mode", "COOL") ?: "COOL"
    }

    private fun savePrefs() {
        getSharedPreferences("lloyd_remote", Context.MODE_PRIVATE).edit()
            .putString("profile", state.profile.name)
            .putString("codebase", state.codebase)
            .putInt("tempC", state.tempC)
            .putString("mode", state.mode)
            .apply()
    }

    private fun vibrateTap() {
        val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(18)
        }
    }

    private fun bindTabs() {
        findViewById<Button>(R.id.tabRemote).setOnClickListener { showTab(0) }
        findViewById<Button>(R.id.tabPresets).setOnClickListener { showTab(1) }
        findViewById<Button>(R.id.tabDiag).setOnClickListener { showTab(2) }
    }

    private fun showTab(index: Int) {
        vibrateTap()
        activeTab = index
        viewRemote.visibility = if (index == 0) View.VISIBLE else View.GONE
        viewPresets.visibility = if (index == 1) View.VISIBLE else View.GONE
        viewDiagnostics.visibility = if (index == 2) View.VISIBLE else View.GONE
        renderTabs()
    }

    private fun renderTabs() {
        val tabs = listOf(R.id.tabRemote, R.id.tabPresets, R.id.tabDiag)
        tabs.forEachIndexed { idx, id ->
            val btn = findViewById<Button>(id)
            btn.backgroundTintList = null
            if (idx == activeTab) {
                btn.background = makeGlassButton("#1E293B", "#38BDF8", 11)
                btn.setTextColor(Color.WHITE)
            } else {
                btn.background = makeGlassButton("#00000000", "#00000000", 11)
                btn.setTextColor(Color.parseColor("#94A3B8"))
            }
        }
    }

    private fun bindPresets() {
        findViewById<Button>(R.id.presetChill).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.power = true; state.mode = "COOL"; state.tempC = 18; state.fan = "HIGH"; state.turbo = true; state.eco = false
            transmit("Preset: Instant Chill (18°C)")
        }
        findViewById<Button>(R.id.presetBee24).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.power = true; state.mode = "COOL"; state.tempC = 24; state.fan = "AUTO"; state.turbo = false; state.sixInOneIdx = 2
            transmit("Preset: BEE Saver 24°C (60%)")
        }
        findViewById<Button>(R.id.presetSleep).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.power = true; state.mode = "COOL"; state.tempC = 26; state.fan = "SILENT"; state.sleep = true; state.silent = true
            transmit("Preset: Quiet Sleep (26°C)")
        }
        findViewById<Button>(R.id.presetDry).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.power = true; state.mode = "DRY"; state.tempC = 25; state.fan = "LOW"; state.turbo = false
            transmit("Preset: Monsoon Dry")
        }
        findViewById<Button>(R.id.btnTestPowerAll).setOnClickListener {
            val next = (codebases.indexOf(state.codebase) + 1) % codebases.size
            state.codebase = codebases[next]
            state.power = true
            state.mode = "COOL"
            state.tempC = 24
            transmit("Test Power (${state.codebase})")
            toast("Sent Power ON using ${state.codebase}")
        }
    }

    private fun bindButtons() {
        findViewById<Button>(R.id.btnSwitchProfile).setOnClickListener {
            val all = AcProfile.values()
            state.profile = all[(state.profile.ordinal + 1) % all.size]
            state.codebase = state.profile.defaultCodebase
            if (state.mode !in state.profile.modes) state.mode = "COOL"
            transmit("Profile: ${state.profile.displayName}")
        }

        findViewById<Button>(R.id.btnCycleCodebase).setOnClickListener {
            val next = (codebases.indexOf(state.codebase) + 1) % codebases.size
            state.codebase = codebases[next]
            transmit("IR Protocol: ${state.codebase}")
        }

        findViewById<Button>(R.id.btnPower).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            if (!state.power) {
                state.power = true
                if (state.bee24Rule && state.mode in listOf("COOL", "DRY", "Ai/AUTO", "AUTO") && state.lastTempC < 24) {
                    state.tempC = 24
                }
            } else {
                state.lastTempC = state.tempC
                state.power = false
                state.iceClean = false
            }
            transmit(if (state.power) "Power ON" else "Power OFF")
        }

        findViewById<Button>(R.id.btnTempUp).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            if (state.mode in listOf("FAN", "Ai/AUTO", "AUTO") || state.eco) {
                toast("Temp locked in ${if (state.eco) "ECO" else state.mode} mode")
                return@setOnClickListener
            }
            val maxT = if (state.humidityMode) 26 else 30
            if (state.tempC < maxT) state.tempC++
            state.lastTempC = state.tempC
            transmit("Temp + (${state.tempC}°C)")
        }

        findViewById<Button>(R.id.btnTempDown).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            if (state.mode in listOf("FAN", "Ai/AUTO", "AUTO") || state.eco) {
                toast("Temp locked in ${if (state.eco) "ECO" else state.mode} mode")
                return@setOnClickListener
            }
            val minT = if (state.humidityMode) 22 else 16
            if (state.tempC > minT) state.tempC--
            state.lastTempC = state.tempC
            transmit("Temp - (${state.tempC}°C)")
        }

        findViewById<Button>(R.id.btnMode).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            val modes = state.profile.modes
            state.mode = modes[(modes.indexOf(state.mode) + 1) % modes.size]
            state.humidityMode = false
            transmit("Mode: ${state.mode}")
        }

        findViewById<Button>(R.id.btnFan).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            state.fan = fanLevels[(fanLevels.indexOf(state.fan) + 1) % fanLevels.size]
            state.turbo = false
            state.silent = state.fan == "SILENT"
            transmit("Fan: ${state.fan}")
        }

        findViewById<Button>(R.id.btnVSwing).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            state.vSwing = vSwings[(vSwings.indexOf(state.vSwing) + 1) % vSwings.size]
            transmit("V-Swing: ${state.vSwing}")
        }

        findViewById<Button>(R.id.btnHSwing).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            if (!state.profile.supportsHSwing) return@setOnClickListener toast("Not supported on ${state.profile.displayName}")
            state.hSwing = hSwings[(hSwings.indexOf(state.hSwing) + 1) % hSwings.size]
            transmit("H-Swing: ${state.hSwing}")
        }

        findViewById<Button>(R.id.btn6in1).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            if (!state.profile.supportsSixInOne) return@setOnClickListener toast("Not supported on ${state.profile.displayName}")
            state.sixInOneIdx = (state.sixInOneIdx + 1) % sixInOneLabels.size
            state.eco = false
            state.turbo = state.sixInOneIdx == 5
            transmit("6-in-1: ${sixInOneLabels[state.sixInOneIdx]}")
        }

        findViewById<Button>(R.id.btnTurbo).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            state.turbo = !state.turbo
            if (state.turbo) {
                state.eco = false; state.silent = false; state.dg = false; state.fan = "HIGH"; state.mode = "COOL"
            }
            transmit(if (state.turbo) "Turbo ON" else "Turbo OFF")
        }

        findViewById<Button>(R.id.btnEco).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            state.eco = !state.eco
            if (state.eco) {
                state.turbo = false; state.sixInOneIdx = 0; state.tempC = 24
            }
            transmit(if (state.eco) "Eco ON" else "Eco OFF")
        }

        findViewById<Button>(R.id.btnSleep).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            state.sleep = !state.sleep
            transmit(if (state.sleep) "Sleep ON" else "Sleep OFF")
        }

        findViewById<Button>(R.id.btnSilent).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            state.silent = !state.silent
            if (state.silent) { state.turbo = false; state.fan = "SILENT" } else state.fan = "AUTO"
            transmit(if (state.silent) "Silent ON" else "Silent OFF")
        }

        findViewById<Button>(R.id.btnDg).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            if (!state.profile.supportsDg) return@setOnClickListener toast("DG Mode not supported on this model")
            state.dg = !state.dg
            if (state.dg) state.turbo = false
            transmit(if (state.dg) "DG Mode ON" else "DG Mode OFF")
        }

        findViewById<Button>(R.id.btnIceClean).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            if (!state.profile.supportsIceClean) return@setOnClickListener toast("Ice Clean not supported on this model")
            state.iceClean = !state.iceClean
            transmit(if (state.iceClean) "Ice Clean ON" else "Ice Clean OFF")
        }

        findViewById<Button>(R.id.btnHumidity).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            state.humidityMode = !state.humidityMode
            if (state.humidityMode) state.tempC = state.tempC.coerceIn(22, 26)
            transmit(if (state.humidityMode) "Humidity ON" else "Humidity OFF")
        }

        findViewById<Button>(R.id.btnIaq).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            state.puroAir = !state.puroAir
            transmit(if (state.puroAir) "PuroAir ON" else "PuroAir OFF")
        }

        findViewById<Button>(R.id.btnMyMode).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.power = true
            state.mode = savedMyMode.first
            state.tempC = savedMyMode.second
            state.fan = savedMyMode.third
            transmit("Recall My Mode")
        }

        findViewById<Button>(R.id.btnMyMode).setOnLongClickListener {
            if (!checkUnlocked()) return@setOnLongClickListener true
            savedMyMode = Triple(state.mode, state.tempC, state.fan)
            toast("Saved ${state.mode} ${state.tempC}°C to My Mode")
            true
        }

        findViewById<Button>(R.id.btnTimerOn).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.timerOnHours = (state.timerOnHours + 1) % 13
            transmit("Timer ON: ${state.timerOnHours}h")
        }

        findViewById<Button>(R.id.btnTimerOff).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.timerOffHours = (state.timerOffHours + 1) % 13
            transmit("Timer OFF: ${state.timerOffHours}h")
        }

        findViewById<Button>(R.id.btnDisplay).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.displayOn = !state.displayOn
            transmit(if (state.displayOn) "Display ON" else "Display OFF")
        }

        findViewById<Button>(R.id.btnWifi).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.wifiOn = !state.wifiOn
            transmit(if (state.wifiOn) "WiFi ON" else "WiFi OFF")
        }

        findViewById<Button>(R.id.btnLock).setOnClickListener {
            vibrateTap()
            state.childLock = !state.childLock
            render()
            toast(if (state.childLock) "Child Lock ON" else "Child Lock Unlocked")
        }

        findViewById<Button>(R.id.btnReset).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.power = true
            state.mode = "COOL"
            state.tempC = 24
            state.fan = "AUTO"
            state.vSwing = "P3"
            state.hSwing = "CTR"
            state.sixInOneIdx = 0
            state.turbo = false
            state.eco = false
            state.sleep = false
            state.silent = false
            state.dg = false
            state.iceClean = false
            state.puroAir = false
            transmit("Factory Reset (24°C COOL)")
        }
    }

    private fun checkUnlocked(): Boolean {
        if (state.childLock) {
            toast("Child Lock ON — tap LOCK to unlock")
            return false
        }
        return true
    }

    private fun checkPower(): Boolean {
        if (!state.power) {
            toast("Turn Power ON first")
            return false
        }
        return true
    }

    private fun transmit(action: String) {
        vibrateTap()
        val bytes = LloydIrEncoder.buildBytes(state)
        val pattern = LloydIrEncoder.toPulsePattern(bytes)
        if (hasIrBlaster) {
            try {
                irManager?.transmit(LloydIrEncoder.CARRIER_FREQUENCY_HZ, pattern)
            } catch (e: Exception) {
                toast("IR error: ${e.message}")
            }
        }
        tvHexFrame.text = "Action: $action\nProtocol: ${state.codebase} @ 38kHz (${pattern.size} pulses)\nHex: ${LloydIrEncoder.formatHex(bytes)}"
        savePrefs()
        render()
    }

    private fun render() {
        renderTabs()
        tvProfile.text = state.profile.displayName
        tvLcdProtocolBadge.text = state.codebase
        tvLcdPower.text = if (state.power) "● ACTIVE" else "○ STANDBY"
        tvLcdPower.setTextColor(Color.parseColor(if (state.power) "#34D399" else "#94A3B8"))
        tvLcdTemp.text = if (state.mode == "FAN") "--" else "${state.tempC}°"

        // Dynamic Thermostat Card Gradient by Mode & Power
        val (topCol, botCol, borderCol) = when {
            !state.power -> Triple("#0D1524", "#090F1A", "#1E293B")
            state.mode == "HEAT" -> Triple("#2A1510", "#130B0B", "#EA580C")
            state.eco -> Triple("#0A241E", "#081414", "#10B981")
            state.sleep -> Triple("#1B1230", "#0E0B1A", "#8B5CF6")
            else -> Triple("#0B2538", "#0A1424", "#0EA5E9")
        }
        lcdCard.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor(topCol), Color.parseColor(botCol))
        ).apply {
            cornerRadius = dp(24)
            setStroke(dp(1).toInt(), Color.parseColor(borderCol))
        }

        // Power Orb Button
        findViewById<Button>(R.id.btnPower).apply {
            backgroundTintList = null
            background = if (state.power) {
                makeGlassButton("#16A34A", "#4ADE80", 32)
            } else {
                makeGlassButton("#DC2626", "#F87171", 32)
            }
        }

        val emoji = when (state.mode) {
            "COOL" -> "❄️"
            "DRY" -> "💧"
            "FAN" -> "🌀"
            "HEAT" -> "☀️"
            else -> "🤖"
        }
        tvLcdMode.text = "$emoji ${state.mode}  •  FAN ${state.fan}"
        val extras = listOfNotNull(
            if (state.sixInOneIdx > 0) sixInOneLabels[state.sixInOneIdx] else null,
            if (state.turbo) "TURBO" else null,
            if (state.eco) "ECO" else null,
            if (state.sleep) "SLEEP" else null,
            if (state.dg) "DG" else null,
            if (state.iceClean) "ICE-CL" else null,
            if (state.puroAir) "PURO" else null,
            if (state.childLock) "🔒 LOCK" else null,
            if (state.timerOnHours > 0) "TMR-ON ${state.timerOnHours}h" else null,
            if (state.timerOffHours > 0) "TMR-OFF ${state.timerOffHours}h" else null
        ).joinToString(" • ")
        tvLcdDetails.text = "V:${state.vSwing}  H:${state.hSwing}" + if (extras.isNotEmpty()) "  •  $extras" else ""

        // Tactile Active-State Glow on Grid Buttons
        fun setBtnGlow(id: Int, active: Boolean, activeFill: String, activeStroke: String) {
            styleButton(id, if (active) activeFill else "#111A2B", if (active) activeStroke else "#1F2D45", 14)
        }
        styleButton(R.id.btnMode)
        styleButton(R.id.btnFan)
        styleButton(R.id.btnVSwing)
        styleButton(R.id.btnHSwing)
        setBtnGlow(R.id.btn6in1, state.sixInOneIdx > 0, "#2A200B", "#FBBF24")
        setBtnGlow(R.id.btnTurbo, state.turbo, "#2E1014", "#F87171")
        setBtnGlow(R.id.btnEco, state.eco, "#0B291E", "#34D399")
        setBtnGlow(R.id.btnSleep, state.sleep, "#221336", "#C084FC")
        setBtnGlow(R.id.btnSilent, state.silent, "#10282B", "#2DD4BF")
        setBtnGlow(R.id.btnDg, state.dg, "#2A200B", "#FBBF24")
        setBtnGlow(R.id.btnIceClean, state.iceClean, "#0B2638", "#38BDF8")
        setBtnGlow(R.id.btnHumidity, state.humidityMode, "#0B2638", "#38BDF8")
        setBtnGlow(R.id.btnIaq, state.puroAir, "#0B291E", "#34D399")
        styleButton(R.id.btnMyMode)
        setBtnGlow(R.id.btnTimerOn, state.timerOnHours > 0, "#1E293B", "#94A3B8")
        setBtnGlow(R.id.btnTimerOff, state.timerOffHours > 0, "#1E293B", "#94A3B8")
        setBtnGlow(R.id.btnDisplay, state.displayOn, "#162033", "#475569")
        setBtnGlow(R.id.btnWifi, state.wifiOn, "#0B2638", "#38BDF8")
        setBtnGlow(R.id.btnLock, state.childLock, "#2A200B", "#FBBF24")
        styleButton(R.id.btnReset)
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
