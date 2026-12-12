package com.lloyd.universalremote

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.hardware.ConsumerIrManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ThermalArcView(context: Context) : View(context) {
    var progress: Float = 0.57f
    var active: Boolean = false
    var dark: Boolean = true
    var accentColor: Int = Color.parseColor("#38BDF8")

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val stroke = 10f * resources.displayMetrics.density
        trackPaint.strokeWidth = stroke
        arcPaint.strokeWidth = stroke

        val pad = stroke * 1.4f
        val size = minOf(width.toFloat(), height * 1.7f) - pad * 2
        val left = (width - size) / 2f
        val top = pad
        rect.set(left, top, left + size, top + size)

        trackPaint.color = Color.parseColor(if (dark) "#1E293B" else "#660D261A")
        canvas.drawArc(rect, 165f, 210f, false, trackPaint)

        arcPaint.color = if (active) accentColor else Color.parseColor("#64748B")
        val sweep = (210f * progress.coerceIn(0.05f, 1f))
        canvas.drawArc(rect, 165f, sweep, false, arcPaint)
    }
}

class AirflowVisualizerView(context: Context) : View(context) {
    var active: Boolean = false
    var louverAngleDeg: Float = 25f
    var waveColor: Int = Color.parseColor("#38BDF8")

    private val louverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 10f
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#334155")
    }
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val cy = 18f
        canvas.drawLine(24f, cy, w - 24f, cy + (louverAngleDeg / 6f), louverPaint)

        if (active) {
            wavePaint.color = waveColor
            for (i in 0..2) {
                val x = w * (0.22f + i * 0.28f)
                canvas.drawLine(x, 34f, x - 10f, 58f, wavePaint)
                canvas.drawLine(x + 14f, 34f, x + 4f, 58f, wavePaint)
            }
        }
    }
}

class MainActivity : AppCompatActivity() {

    private var irManager: ConsumerIrManager? = null
    private var hasIrBlaster = false
    private val state = RemoteState()

    private val rooms = mutableListOf("Living Room", "Bedroom", "Room 3")
    private var roomIdx = 0
    private var isDarkMode = true
    private var unitFahrenheit = false
    private var soundEnabled = true

    private val fanLevels = listOf("AUTO", "SILENT", "LOW", "MEDIUM", "HIGH")
    private val vSwings = listOf("AUTO", "P1", "P2", "P3", "P4", "P5")
    private val hSwings = listOf("AUTO", "LEFT", "C-LEFT", "CTR", "C-RIGHT", "RIGHT")
    private val sixInOneLabels = listOf("OFF", "C1 (40%)", "C2 (60%)", "C3 (80%)", "C4 (100%)", "C5 (110%)")
    private val codebases = listOf("LLOYD-HAVELLS", "OEM-GREE", "OEM-MIDEA", "OEM-HAIER", "OEM-TCL", "OEM-KELVINATOR")

    private var savedMyMode = Triple("COOL", 24, "AUTO")
    private var activeTab = 0
    private val handler = Handler(Looper.getMainLooper())
    private var toneGen: ToneGenerator? = null
    private var sleepTimer: CountDownTimer? = null

    private lateinit var thermalArcView: ThermalArcView
    private lateinit var airflowView: AirflowVisualizerView

    private lateinit var rootContainer: LinearLayout
    private lateinit var tvIrStatus: TextView
    private lateinit var tvProfile: TextView
    private lateinit var tvBrandLabel: TextView
    private lateinit var tvComfortBadge: TextView
    private lateinit var tvIrLedDot: TextView
    private lateinit var tvLcdPower: TextView
    private lateinit var tvLcdIcons: TextView
    private lateinit var tvLcdProtocolBadge: TextView
    private lateinit var tvLcdTemp: TextView
    private lateinit var tvLcdSetLabel: TextView
    private lateinit var tvLcdMode: TextView
    private lateinit var tvLcdDetails: TextView
    private lateinit var tvMyModeSaved: TextView
    private lateinit var tvIndoorLed: TextView
    private lateinit var tvIndoorStatus: TextView
    private lateinit var tvAutoOffLabel: TextView
    private lateinit var tvHexFrame: TextView

    private lateinit var lcdCard: LinearLayout
    private lateinit var tabContainer: LinearLayout
    private lateinit var indoorUnitCard: LinearLayout
    private lateinit var viewRemote: LinearLayout
    private lateinit var viewPresets: LinearLayout
    private lateinit var viewDiagnostics: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        irManager = getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
        hasIrBlaster = irManager?.hasIrEmitter() == true
        toneGen = runCatching { ToneGenerator(AudioManager.STREAM_SYSTEM, 45) }.getOrNull()

        bindViews()
        loadRoomState()

        tvIrStatus.text = if (hasIrBlaster) "IR BLASTER READY • 38 KHZ" else "PREVIEW MODE • NO IR HARDWARE"

        bindTopControls()
        bindTabs()
        bindButtons()
        bindPresets()
        render()
    }

    override fun onDestroy() {
        sleepTimer?.cancel()
        toneGen?.release()
        super.onDestroy()
    }

    private fun bindViews() {
        rootContainer = findViewById(R.id.rootContainer)
        tvIrStatus = findViewById(R.id.tvIrStatus)
        tvProfile = findViewById(R.id.tvProfile)
        tvBrandLabel = findViewById(R.id.tvBrandLabel)
        tvComfortBadge = findViewById(R.id.tvComfortBadge)
        tvIrLedDot = findViewById(R.id.tvIrLedDot)
        tvLcdPower = findViewById(R.id.tvLcdPower)
        tvLcdIcons = findViewById(R.id.tvLcdIcons)
        tvLcdProtocolBadge = findViewById(R.id.tvLcdProtocolBadge)
        tvLcdTemp = findViewById(R.id.tvLcdTemp)
        tvLcdSetLabel = findViewById(R.id.tvLcdSetLabel)
        tvLcdMode = findViewById(R.id.tvLcdMode)
        tvLcdDetails = findViewById(R.id.tvLcdDetails)
        tvMyModeSaved = findViewById(R.id.tvMyModeSaved)
        tvIndoorLed = findViewById(R.id.tvIndoorLed)
        tvIndoorStatus = findViewById(R.id.tvIndoorStatus)
        tvAutoOffLabel = findViewById(R.id.tvAutoOffLabel)
        tvHexFrame = findViewById(R.id.tvHexFrame)
        lcdCard = findViewById(R.id.lcdCard)
        tabContainer = findViewById(R.id.tabContainer)
        indoorUnitCard = findViewById(R.id.indoorUnitCard)
        viewRemote = findViewById(R.id.viewRemote)
        viewPresets = findViewById(R.id.viewPresets)
        viewDiagnostics = findViewById(R.id.viewDiagnostics)

        thermalArcView = ThermalArcView(this)
        findViewById<FrameLayout>(R.id.thermalArcHost).addView(thermalArcView, 0)

        airflowView = AirflowVisualizerView(this)
        findViewById<FrameLayout>(R.id.airflowCanvasHost).addView(airflowView)
    }

    private fun dp(value: Int): Float = value * resources.displayMetrics.density

    private fun make3DKey(topHex: String, botHex: String, strokeHex: String, radiusDp: Int = 13, rippleHex: String = "#3338BDF8"): RippleDrawable {
        val shadow = GradientDrawable().apply {
            cornerRadius = dp(radiusDp)
            setColor(Color.parseColor(if (isDarkMode) "#02050A" else "#94A3B8"))
        }
        val face = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor(topHex), Color.parseColor(botHex))
        ).apply {
            cornerRadius = dp(radiusDp)
            setStroke(dp(1).toInt(), Color.parseColor(strokeHex))
        }
        val layered = LayerDrawable(arrayOf(shadow, face)).apply {
            setLayerInset(0, 0, dp(2).toInt(), 0, 0)
            setLayerInset(1, 0, 0, 0, dp(2).toInt())
        }
        return RippleDrawable(ColorStateList.valueOf(Color.parseColor(rippleHex)), layered, null)
    }

    private fun styleKey(id: Int, topHex: String, botHex: String, strokeHex: String, textHex: String? = null, radiusDp: Int = 13) {
        val btn = findViewById<Button>(id)
        btn.backgroundTintList = null
        btn.background = make3DKey(topHex, botHex, strokeHex, radiusDp)
        if (textHex != null) btn.setTextColor(Color.parseColor(textHex))
    }

    private fun roomKey(suffix: String): String = "room_${roomIdx}_$suffix"

    private fun loadRoomState() {
        val prefs = getSharedPreferences("lloyd_pro_remote", Context.MODE_PRIVATE)
        isDarkMode = prefs.getBoolean("dark_mode", true)
        unitFahrenheit = prefs.getBoolean("unit_f", false)
        soundEnabled = prefs.getBoolean("sound", true)
        roomIdx = prefs.getInt("active_room", 0).coerceIn(0, 2)
        for (i in 0..2) {
            rooms[i] = prefs.getString("room_name_$i", rooms[i]) ?: rooms[i]
        }

        val profName = prefs.getString(roomKey("profile"), AcProfile.SPLIT_INVERTER.name)
        state.profile = runCatching { AcProfile.valueOf(profName ?: "") }.getOrDefault(AcProfile.SPLIT_INVERTER)
        state.codebase = prefs.getString(roomKey("codebase"), state.profile.defaultCodebase) ?: "LLOYD-HAVELLS"
        state.tempC = prefs.getInt(roomKey("tempC"), 24)
        state.mode = prefs.getString(roomKey("mode"), "COOL") ?: "COOL"
    }

    private fun savePrefs() {
        getSharedPreferences("lloyd_pro_remote", Context.MODE_PRIVATE).edit()
            .putBoolean("dark_mode", isDarkMode)
            .putBoolean("unit_f", unitFahrenheit)
            .putBoolean("sound", soundEnabled)
            .putInt("active_room", roomIdx)
            .putString("room_name_0", rooms[0])
            .putString("room_name_1", rooms[1])
            .putString("room_name_2", rooms[2])
            .putString(roomKey("profile"), state.profile.name)
            .putString(roomKey("codebase"), state.codebase)
            .putInt(roomKey("tempC"), state.tempC)
            .putString(roomKey("mode"), state.mode)
            .apply()
    }

    private fun feedbackTap() {
        val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        if (v != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(18)
            }
        }
        if (soundEnabled) {
            runCatching { toneGen?.startTone(ToneGenerator.TONE_PROP_BEEP, 35) }
        }
    }

    private fun bindTopControls() {
        findViewById<Button>(R.id.btnThemeToggle).setOnClickListener {
            feedbackTap(); isDarkMode = !isDarkMode; savePrefs(); render()
        }
        findViewById<Button>(R.id.btnUnitToggle).setOnClickListener {
            feedbackTap(); unitFahrenheit = !unitFahrenheit; savePrefs(); render()
        }
        findViewById<Button>(R.id.btnSoundToggle).setOnClickListener {
            soundEnabled = !soundEnabled; if (soundEnabled) feedbackTap(); savePrefs(); render()
        }
        val roomBtnIds = listOf(R.id.btnRoom1, R.id.btnRoom2, R.id.btnRoom3)
        roomBtnIds.forEachIndexed { idx, btnId ->
            val b = findViewById<Button>(btnId)
            b.setOnClickListener {
                if (roomIdx != idx) {
                    feedbackTap(); savePrefs(); roomIdx = idx; loadRoomState(); render()
                    toast("Switched to ${rooms[roomIdx]}")
                }
            }
            b.setOnLongClickListener { showRenameRoomDialog(idx); true }
        }
        findViewById<Button>(R.id.btnRenameRoom).setOnClickListener {
            feedbackTap(); showRenameRoomDialog(roomIdx)
        }
    }

    private fun showRenameRoomDialog(idx: Int) {
        val input = EditText(this).apply {
            setText(rooms[idx])
            setSelection(text.length)
            hint = "Enter room name"
        }
        AlertDialog.Builder(this)
            .setTitle("Customize Room ${idx + 1}")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    rooms[idx] = newName; savePrefs(); render(); toast("Renamed to $newName")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun bindTabs() {
        findViewById<Button>(R.id.tabRemote).setOnClickListener { showTab(0) }
        findViewById<Button>(R.id.tabPresets).setOnClickListener { showTab(1) }
        findViewById<Button>(R.id.tabDiag).setOnClickListener { showTab(2) }
    }

    private fun showTab(index: Int) {
        feedbackTap()
        activeTab = index
        viewRemote.visibility = if (index == 0) View.VISIBLE else View.GONE
        viewPresets.visibility = if (index == 1) View.VISIBLE else View.GONE
        viewDiagnostics.visibility = if (index == 2) View.VISIBLE else View.GONE
        render()
    }

    private fun startAutoOff(minutes: Int) {
        sleepTimer?.cancel()
        if (minutes <= 0) {
            tvAutoOffLabel.text = "AUTO-OFF COUNTDOWN (SLEEP GUARD)"
            toast("Auto-Off cleared")
            return
        }
        sleepTimer = object : CountDownTimer(minutes * 60_000L, 1000L) {
            override fun onTick(ms: Long) {
                val m = ms / 60_000
                val s = (ms % 60_000) / 1000
                tvAutoOffLabel.text = "AUTO-OFF IN ${m}m ${s}s"
            }
            override fun onFinish() {
                tvAutoOffLabel.text = "AUTO-OFF COMPLETE"
                if (state.power) {
                    state.power = false
                    transmit("Auto-Off Sleep Guard")
                }
            }
        }.start()
        toast("AC will auto-turn OFF in $minutes min")
    }

    private fun bindPresets() {
        findViewById<Button>(R.id.btnOff30m).setOnClickListener { feedbackTap(); startAutoOff(30) }
        findViewById<Button>(R.id.btnOff1h).setOnClickListener { feedbackTap(); startAutoOff(60) }
        findViewById<Button>(R.id.btnOff2h).setOnClickListener { feedbackTap(); startAutoOff(120) }
        findViewById<Button>(R.id.btnOffCancel).setOnClickListener { feedbackTap(); startAutoOff(0) }

        findViewById<Button>(R.id.presetChill).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.power = true; state.mode = "COOL"; state.tempC = 18; state.fan = "HIGH"; state.turbo = true; state.eco = false
            transmit("Preset: Instant Chill")
        }
        findViewById<Button>(R.id.presetBee24).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.power = true; state.mode = "COOL"; state.tempC = 24; state.fan = "AUTO"; state.turbo = false; state.sixInOneIdx = 2
            transmit("Preset: BEE Saver 24°C")
        }
        findViewById<Button>(R.id.presetSleep).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.power = true; state.mode = "COOL"; state.tempC = 26; state.fan = "SILENT"; state.sleep = true; state.silent = true
            transmit("Preset: Quiet Sleep")
        }
        findViewById<Button>(R.id.presetDry).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.power = true; state.mode = "DRY"; state.tempC = 25; state.fan = "LOW"; state.turbo = false
            transmit("Preset: Monsoon Dry")
        }
        findViewById<Button>(R.id.btnTestPowerAll).setOnClickListener {
            val next = (codebases.indexOf(state.codebase) + 1) % codebases.size
            state.codebase = codebases[next]
            state.power = true; state.mode = "COOL"; state.tempC = 24
            transmit("Test Power (${state.codebase})")
            toast("Sent Power ON using ${state.codebase}")
        }
        findViewById<Button>(R.id.btnLockPairedCode).setOnClickListener {
            feedbackTap()
            savePrefs()
            toast("Locked ${state.codebase} for ${rooms[roomIdx]}!")
            showTab(0)
        }
    }

    private fun setQuickTemp(t: Int) {
        if (!checkUnlocked()) return
        state.power = true
        if (state.mode == "FAN" || state.eco) state.mode = "COOL"
        state.eco = false
        state.tempC = t
        state.lastTempC = t
        transmit("Quick Temp ${t}°C")
    }

    private fun bindButtons() {
        findViewById<Button>(R.id.chip18).setOnClickListener { setQuickTemp(18) }
        findViewById<Button>(R.id.chip22).setOnClickListener { setQuickTemp(22) }
        findViewById<Button>(R.id.chip24).setOnClickListener { setQuickTemp(24) }
        findViewById<Button>(R.id.chip26).setOnClickListener { setQuickTemp(26) }

        findViewById<Button>(R.id.btnSwitchProfile).setOnClickListener {
            val all = AcProfile.values()
            state.profile = all[(all.indexOf(state.profile) + 1) % all.size]
            state.codebase = state.profile.defaultCodebase
            if (state.mode !in state.profile.modes) state.mode = "COOL"
            transmit("Model: ${state.profile.displayName}")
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
                state.lastTempC = state.tempC; state.power = false; state.iceClean = false
            }
            transmit(if (state.power) "Power ON" else "Power OFF")
        }
        findViewById<Button>(R.id.btnTempUp).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            if (state.mode in listOf("FAN", "Ai/AUTO", "AUTO") || state.eco) return@setOnClickListener toast("Temp locked in ${if (state.eco) "ECO" else state.mode}")
            val maxT = if (state.humidityMode) 26 else 30
            if (state.tempC < maxT) state.tempC++
            state.lastTempC = state.tempC
            transmit("Temp + (${state.tempC}°C)")
        }
        findViewById<Button>(R.id.btnTempDown).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            if (state.mode in listOf("FAN", "Ai/AUTO", "AUTO") || state.eco) return@setOnClickListener toast("Temp locked in ${if (state.eco) "ECO" else state.mode}")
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
            state.turbo = false; state.silent = state.fan == "SILENT"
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
            state.eco = false; state.turbo = state.sixInOneIdx == 5
            transmit("6-in-1: ${sixInOneLabels[state.sixInOneIdx]}")
        }
        findViewById<Button>(R.id.btnTurbo).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            state.turbo = !state.turbo
            if (state.turbo) { state.eco = false; state.silent = false; state.dg = false; state.fan = "HIGH"; state.mode = "COOL" }
            transmit(if (state.turbo) "Turbo ON" else "Turbo OFF")
        }
        findViewById<Button>(R.id.btnEco).setOnClickListener {
            if (!checkUnlocked() || !checkPower()) return@setOnClickListener
            state.eco = !state.eco
            if (state.eco) { state.turbo = false; state.sixInOneIdx = 0; state.tempC = 24 }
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
            state.dg = !state.dg; if (state.dg) state.turbo = false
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
            state.power = true; state.mode = savedMyMode.first; state.tempC = savedMyMode.second; state.fan = savedMyMode.third
            transmit("Recall My Mode")
        }
        findViewById<Button>(R.id.btnSaveMyMode).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            feedbackTap(); savedMyMode = Triple(state.mode, state.tempC, state.fan); render()
            toast("Saved ${state.mode} ${formatTemp(state.tempC)} to My Mode")
        }
        findViewById<Button>(R.id.btnTimerOn).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.timerOnHours = (state.timerOnHours + 1) % 13; transmit("Timer ON: ${state.timerOnHours}h")
        }
        findViewById<Button>(R.id.btnTimerOff).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.timerOffHours = (state.timerOffHours + 1) % 13; transmit("Timer OFF: ${state.timerOffHours}h")
        }
        findViewById<Button>(R.id.btnDisplay).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.displayOn = !state.displayOn; transmit(if (state.displayOn) "Display ON" else "Display OFF")
        }
        findViewById<Button>(R.id.btnWifi).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.wifiOn = !state.wifiOn; transmit(if (state.wifiOn) "WiFi ON" else "WiFi OFF")
        }
        findViewById<Button>(R.id.btnFilter).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            transmit("Filter Clean Reset"); toast("Filter reminder reset")
        }
        findViewById<Button>(R.id.btnLock).setOnClickListener {
            feedbackTap(); state.childLock = !state.childLock; render()
            toast(if (state.childLock) "Child Lock ON" else "Child Lock Unlocked")
        }
        findViewById<Button>(R.id.btnReset).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.power = true; state.mode = "COOL"; state.tempC = 24; state.fan = "AUTO"
            state.vSwing = "P3"; state.hSwing = "CTR"; state.sixInOneIdx = 0
            state.turbo = false; state.eco = false; state.sleep = false; state.silent = false
            state.dg = false; state.iceClean = false; state.puroAir = false
            transmit("Factory Reset (24°C COOL)")
        }
    }

    private fun checkUnlocked(): Boolean {
        if (state.childLock) { toast("Child Lock ON — tap LOCK to unlock"); return false }
        return true
    }

    private fun checkPower(): Boolean {
        if (!state.power) { toast("Turn Power ON first"); return false }
        return true
    }

    private fun formatTemp(c: Int): String = if (unitFahrenheit) "${((c * 9) / 5) + 32}°F" else "${c}°C"

    private fun transmit(action: String) {
        feedbackTap()
        val bytes = LloydIrEncoder.buildBytes(state)
        val pattern = LloydIrEncoder.toPulsePattern(bytes, state.codebase)
        if (hasIrBlaster) {
            runCatching { irManager?.transmit(LloydIrEncoder.CARRIER_FREQUENCY_HZ, pattern) }
                .onFailure { toast("IR error: ${it.message}") }
        }
        tvIrLedDot.setTextColor(Color.parseColor("#EF4444"))
        handler.postDelayed({ tvIrLedDot.setTextColor(Color.parseColor("#475569")) }, 280)
        tvHexFrame.text = "Action: $action\nProtocol: ${state.codebase} @ 38kHz (${pattern.size} pulses)\nHex: ${LloydIrEncoder.formatHex(bytes)}"
        savePrefs()
        render()
    }

    private fun render() {
        val dark = isDarkMode
        rootContainer.setBackgroundColor(Color.parseColor(if (dark) "#060B14" else "#E2E8F0"))

        findViewById<Button>(R.id.btnThemeToggle).text = if (dark) "☀️" else "🌙"
        findViewById<Button>(R.id.btnUnitToggle).text = if (unitFahrenheit) "°F" else "°C"
        findViewById<Button>(R.id.btnSoundToggle).text = if (soundEnabled) "🔊" else "🔇"

        tvProfile.text = "${rooms[roomIdx]} • ${state.profile.displayName}"
        tvProfile.setTextColor(Color.parseColor(if (dark) "#F8FAFC" else "#0F172A"))
        tvIrStatus.setTextColor(Color.parseColor(if (dark) "#38BDF8" else "#0284C7"))

        findViewById<Button>(R.id.btnSwitchProfile).text = "${state.profile.displayName.split(" ").take(2).joinToString(" ")} ▾"
        findViewById<Button>(R.id.btnCycleCodebase).text = state.codebase

        val topFill1 = if (dark) "#1A253A" else "#FFFFFF"
        val topFill2 = if (dark) "#0F172A" else "#F1F5F9"
        val topStroke = if (dark) "#2B3B58" else "#CBD5E1"
        val topText = if (dark) "#F8FAFC" else "#0F172A"
        styleKey(R.id.btnThemeToggle, topFill1, topFill2, topStroke, topText, 10)
        styleKey(R.id.btnUnitToggle, topFill1, topFill2, topStroke, topText, 10)
        styleKey(R.id.btnSoundToggle, topFill1, topFill2, topStroke, topText, 10)
        styleKey(R.id.btnRenameRoom, topFill1, topFill2, topStroke, topText, 10)
        styleKey(R.id.btnSwitchProfile, topFill1, topFill2, topStroke, topText, 10)
        styleKey(R.id.btnCycleCodebase, if (dark) "#0C2D48" else "#0284C7", if (dark) "#081C2E" else "#0369A1", "#38BDF8", "#FFFFFF", 10)

        listOf(R.id.btnRoom1, R.id.btnRoom2, R.id.btnRoom3).forEachIndexed { idx, id ->
            val btn = findViewById<Button>(id)
            btn.text = rooms[idx]
            if (idx == roomIdx) {
                styleKey(id, if (dark) "#0C2D48" else "#0284C7", if (dark) "#081C2E" else "#0369A1", "#38BDF8", "#FFFFFF", 10)
            } else {
                styleKey(id, topFill1, topFill2, topStroke, topText, 10)
            }
        }

        tabContainer.background = GradientDrawable().apply {
            cornerRadius = dp(12); setColor(Color.parseColor(if (dark) "#0F172A" else "#CBD5E1"))
        }
        listOf(R.id.tabRemote, R.id.tabPresets, R.id.tabDiag).forEachIndexed { idx, id ->
            val btn = findViewById<Button>(id)
            btn.backgroundTintList = null
            if (idx == activeTab) {
                btn.background = make3DKey("#0EA5E9", "#0284C7", "#38BDF8", 10); btn.setTextColor(Color.WHITE)
            } else {
                btn.background = GradientDrawable().apply { setColor(Color.TRANSPARENT) }
                btn.setTextColor(Color.parseColor(if (dark) "#94A3B8" else "#334155"))
            }
        }

        viewRemote.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (dark) intArrayOf(Color.parseColor("#111B2E"), Color.parseColor("#0A101D"))
            else intArrayOf(Color.parseColor("#FFFFFF"), Color.parseColor("#E2E8F0"))
        ).apply {
            cornerRadius = dp(26); setStroke(dp(1).toInt(), Color.parseColor(if (dark) "#24344D" else "#CBD5E1"))
        }
        tvBrandLabel.setTextColor(Color.parseColor(if (dark) "#64748B" else "#475569"))
        findViewById<TextView>(R.id.tvSignatureFooter)?.setTextColor(Color.parseColor(if (dark) "#94A3B8" else "#475569"))

        // Comfort Zone Indicator
        tvComfortBadge.text = when {
            !state.power -> "STANDBY"
            state.tempC in 24..26 -> "★ OPTIMAL SAVING"
            state.tempC < 21 -> "⚡ HIGH COOLING"
            else -> "COMFORT"
        }
        tvComfortBadge.setTextColor(Color.parseColor(when {
            !state.power -> "#64748B"
            state.tempC in 24..26 -> "#10B981"
            state.tempC < 21 -> "#F59E0B"
            else -> "#38BDF8"
        }))

        // LCD Card + Thermal Arc
        val arcAccent = when {
            !state.power -> Color.parseColor("#64748B")
            state.mode == "HEAT" -> Color.parseColor("#F97316")
            state.eco -> Color.parseColor("#10B981")
            else -> Color.parseColor("#38BDF8")
        }
        thermalArcView.progress = (state.tempC - 16) / 14f
        thermalArcView.active = state.power
        thermalArcView.dark = dark
        thermalArcView.accentColor = arcAccent
        thermalArcView.invalidate()

        if (dark) {
            val (c1, c2, border) = when {
                !state.power -> Triple("#0B1322", "#070C16", "#1E293B")
                state.mode == "HEAT" -> Triple("#2E1711", "#160B0A", "#EA580C")
                state.eco -> Triple("#0A2920", "#071614", "#10B981")
                else -> Triple("#0C2B42", "#081726", "#0EA5E9")
            }
            lcdCard.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor(c1), Color.parseColor(c2))).apply {
                cornerRadius = dp(18); setStroke(dp(1).toInt(), Color.parseColor(border))
            }
            tvLcdTemp.setTextColor(Color.parseColor("#F8FAFC"))
            tvLcdMode.setTextColor(Color.parseColor("#38BDF8"))
            tvLcdDetails.setTextColor(Color.parseColor("#94A3B8"))
        } else {
            lcdCard.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#BCE5CC"), Color.parseColor("#9AD3B2"))).apply {
                cornerRadius = dp(18); setStroke(dp(2).toInt(), Color.parseColor("#475569"))
            }
            tvLcdTemp.setTextColor(Color.parseColor("#0D261A"))
            tvLcdMode.setTextColor(Color.parseColor("#0F5132"))
            tvLcdDetails.setTextColor(Color.parseColor("#1C3D2B"))
        }

        val timeNow = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
        tvLcdProtocolBadge.text = state.codebase
        tvLcdPower.text = if (state.power) "● ON" else "○ STANDBY"
        tvLcdPower.setTextColor(Color.parseColor(if (state.power) (if (dark) "#34D399" else "#065F46") else "#64748B"))
        tvLcdIcons.text = listOfNotNull(
            if (state.wifiOn) "WiFi" else null,
            if (state.childLock) "🔒" else null,
            if (state.displayOn) "💡" else null
        ).joinToString("  ")
        tvLcdTemp.text = if (state.mode == "FAN") "--" else formatTemp(state.tempC)
        tvLcdTemp.alpha = if (state.power) 1.0f else 0.35f
        tvLcdSetLabel.text = timeNow

        val emoji = when (state.mode) {
            "COOL" -> "❄️"; "DRY" -> "💧"; "FAN" -> "🌀"; "HEAT" -> "☀️"; else -> "🤖"
        }
        tvLcdMode.text = "$emoji ${state.mode}  •  FAN ${state.fan}"
        val extras = listOfNotNull(
            if (state.sixInOneIdx > 0) sixInOneLabels[state.sixInOneIdx] else null,
            if (state.turbo) "TURBO" else null,
            if (state.eco) "ECO" else null,
            if (state.sleep) "SLEEP" else null,
            if (state.dg) "DG" else null,
            if (state.iceClean) "ICE-CL" else null,
            if (state.puroAir) "PURO" else null
        ).joinToString(" • ")
        tvLcdDetails.text = "V:${state.vSwing} | H:${state.hSwing}" + if (extras.isNotEmpty()) " • $extras" else ""

        // Quick Temp Chips
        val kTop = if (dark) "#1C2942" else "#FFFFFF"
        val kBot = if (dark) "#111A2B" else "#F1F5F9"
        val kStroke = if (dark) "#2B3E5E" else "#CBD5E1"
        val kText = if (dark) "#E2E8F0" else "#1E293B"
        listOf(18 to R.id.chip18, 22 to R.id.chip22, 24 to R.id.chip24, 26 to R.id.chip26).forEach { (temp, id) ->
            val selected = state.power && state.tempC == temp
            if (selected) styleKey(id, "#0EA5E9", "#0284C7", "#38BDF8", "#FFFFFF", 10)
            else styleKey(id, kTop, kBot, kStroke, kText, 10)
        }

        // Power Button
        val btnPower = findViewById<Button>(R.id.btnPower)
        btnPower.backgroundTintList = null
        if (state.power) {
            btnPower.text = "⏻\nON"
            btnPower.background = make3DKey("#22C55E", "#15803D", "#4ADE80", 15, "#44FFFFFF")
        } else {
            btnPower.text = "⏻\nPOWER"
            btnPower.background = make3DKey("#EF4444", "#B91C1C", "#F87171", 15, "#44FFFFFF")
        }

        styleKey(R.id.btnTempUp, kTop, kBot, kStroke, kText, 15)
        styleKey(R.id.btnTempDown, kTop, kBot, kStroke, kText, 15)
        styleKey(R.id.btnMode, kTop, kBot, kStroke, kText)
        styleKey(R.id.btnFan, kTop, kBot, kStroke, kText)
        styleKey(R.id.btnVSwing, kTop, kBot, kStroke, kText)
        styleKey(R.id.btnHSwing, kTop, kBot, kStroke, kText)
        styleKey(R.id.btnMyMode, kTop, kBot, kStroke, "#F472B6")
        styleKey(R.id.btnFilter, kTop, kBot, kStroke, kText)
        styleKey(R.id.btnReset, kTop, kBot, kStroke, "#F87171")
        styleKey(R.id.btnSaveMyMode, kTop, kBot, kStroke, kText, 10)

        fun setToggleKey(id: Int, active: Boolean, activeAccent: String, idleText: String) {
            if (active) styleKey(id, if (dark) "#0F2D4A" else "#DBEAFE", if (dark) "#091E33" else "#BFDBFE", activeAccent, if (dark) "#FFFFFF" else "#1E40AF")
            else styleKey(id, kTop, kBot, kStroke, idleText)
        }
        setToggleKey(R.id.btn6in1, state.sixInOneIdx > 0, "#FBBF24", "#FBBF24")
        setToggleKey(R.id.btnTurbo, state.turbo, "#F87171", "#F87171")
        setToggleKey(R.id.btnEco, state.eco, "#34D399", "#34D399")
        setToggleKey(R.id.btnSleep, state.sleep, "#C084FC", "#C084FC")
        setToggleKey(R.id.btnSilent, state.silent, "#2DD4BF", "#2DD4BF")
        setToggleKey(R.id.btnDg, state.dg, "#FBBF24", "#FBBF24")
        setToggleKey(R.id.btnIceClean, state.iceClean, "#38BDF8", "#38BDF8")
        setToggleKey(R.id.btnHumidity, state.humidityMode, "#38BDF8", "#38BDF8")
        setToggleKey(R.id.btnIaq, state.puroAir, "#34D399", "#34D399")
        setToggleKey(R.id.btnTimerOn, state.timerOnHours > 0, "#38BDF8", kText)
        setToggleKey(R.id.btnTimerOff, state.timerOffHours > 0, "#38BDF8", kText)
        setToggleKey(R.id.btnDisplay, state.displayOn, "#64748B", kText)
        setToggleKey(R.id.btnWifi, state.wifiOn, "#38BDF8", "#38BDF8")
        setToggleKey(R.id.btnLock, state.childLock, "#FBBF24", "#FBBF24")

        tvMyModeSaved.text = "Saved: ${savedMyMode.first} ${formatTemp(savedMyMode.second)}"

        // Indoor Unit & Animated Louver
        indoorUnitCard.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (dark) intArrayOf(Color.parseColor("#162238"), Color.parseColor("#0D1524"))
            else intArrayOf(Color.parseColor("#FFFFFF"), Color.parseColor("#E2E8F0"))
        ).apply {
            cornerRadius = dp(18); setStroke(dp(1).toInt(), Color.parseColor(if (dark) "#2B3E5E" else "#CBD5E1"))
        }
        tvIndoorLed.background = GradientDrawable().apply { cornerRadius = dp(8); setColor(Color.parseColor("#020617")) }
        tvIndoorLed.text = when {
            !state.power -> "--"; !state.displayOn -> "••"; state.iceClean -> "CL"
            state.dg -> "dg"; state.puroAir -> "Pu"; state.mode == "FAN" -> "FN"
            else -> formatTemp(state.tempC)
        }
        airflowView.active = state.power
        airflowView.louverAngleDeg = when (state.vSwing) {
            "P1" -> 5f; "P2" -> 15f; "P3" -> 25f; "P4" -> 40f; "P5" -> 55f; else -> 30f
        }
        airflowView.waveColor = if (state.mode == "HEAT") Color.parseColor("#F97316") else Color.parseColor("#38BDF8")
        airflowView.invalidate()

        val watts = if (!state.power) 0 else if (state.mode == "FAN") 45 else if (state.turbo) 1580 else if (state.eco) 690 else if (state.dg) 620 else if (state.sixInOneIdx > 0) (1150 * (listOf(100, 40, 60, 80, 100, 110)[state.sixInOneIdx]) / 100) else 930
        tvIndoorStatus.text = if (state.power) "${state.mode} • Fan ${state.fan} • $watts W" else "Standby • 0 W"

        listOf(R.id.btnOff30m, R.id.btnOff1h, R.id.btnOff2h, R.id.btnOffCancel).forEach {
            styleKey(it, kTop, kBot, kStroke, kText, 10)
        }
        listOf(R.id.presetChill, R.id.presetBee24, R.id.presetSleep, R.id.presetDry).forEach {
            styleKey(it, kTop, kBot, kStroke, kText, 14)
        }
        styleKey(R.id.btnTestPowerAll, "#0EA5E9", "#0284C7", "#38BDF8", "#FFFFFF", 14)
        styleKey(R.id.btnLockPairedCode, "#16A34A", "#15803D", "#4ADE80", "#FFFFFF", 14)
        tvHexFrame.background = GradientDrawable().apply {
            cornerRadius = dp(14); setColor(Color.parseColor("#020617")); setStroke(dp(1).toInt(), Color.parseColor("#1E293B"))
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
