package com.lloyd.universalremote

import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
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
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.text.Editable
import android.text.TextWatcher
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

class ThermalArcView(context: Context) : View(context) {
    var tempC: Int = 24
    var active: Boolean = false
    var accentColor: Int = Color.parseColor("#38BDF8")
    var trackColor: Int = Color.parseColor("#1E293B")

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val stroke = 10f * resources.displayMetrics.density
        val pad = stroke + 6f * resources.displayMetrics.density
        val size = minOf(width.toFloat(), height.toFloat() * 1.15f) - pad * 2
        val cx = width / 2f
        val cy = height * 0.64f
        rect.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)

        trackPaint.strokeWidth = stroke
        trackPaint.color = trackColor
        canvas.drawArc(rect, 150f, 240f, false, trackPaint)

        val frac = ((tempC - 16) / 14f).coerceIn(0f, 1f)
        progressPaint.strokeWidth = stroke
        progressPaint.color = if (active) accentColor else Color.parseColor("#475569")
        canvas.drawArc(rect, 150f, 240f * frac, false, progressPaint)
    }
}

class AirflowVisualizerView(context: Context) : View(context) {
    var active: Boolean = false
    var louverAngleDeg: Float = 25f
    var waveColor: Int = Color.parseColor("#38BDF8")

    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val vanePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
    }
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 4f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val w = width.toFloat()
        bodyPaint.color = Color.parseColor("#1E293B")
        canvas.drawRoundRect(RectF(8 * d, 4 * d, w - 8 * d, 24 * d), 8 * d, 8 * d, bodyPaint)

        vanePaint.color = if (active) Color.parseColor("#CBD5E1") else Color.parseColor("#475569")
        val rad = Math.toRadians(louverAngleDeg.toDouble())
        val vx = w / 2f
        val vy = 24 * d
        val dx = (cos(rad) * 18 * d).toFloat()
        val dy = (sin(rad) * 18 * d).toFloat()
        canvas.drawLine(vx - dx / 2f, vy, vx + dx / 2f, vy + dy, vanePaint)

        if (active) {
            wavePaint.color = waveColor
            for (i in -2..2) {
                val startX = w / 2f + i * 28 * d
                val endX = startX + (cos(rad) * 10 * d).toFloat()
                canvas.drawLine(startX, 29 * d, endX, 56 * d, wavePaint)
            }
        }
    }
}

class MainActivity : AppCompatActivity() {

    private var irManager: ConsumerIrManager? = null
    private var hasIrBlaster = false
    private val state = RemoteState()

    private val rooms = mutableListOf<String>()
    private var roomIdx = 0
    private var isDarkMode = true
    private var unitFahrenheit = false
    private var soundEnabled = true
    private var showingHomeGrid = true

    private val fanLevels = listOf("AUTO", "SILENT", "LOW", "MEDIUM", "HIGH")
    private val vSwings = listOf("AUTO", "P1", "P2", "P3", "P4", "P5")
    private val hSwings = listOf("AUTO", "LEFT", "C-LEFT", "CTR", "C-RIGHT", "RIGHT")
    private val sixInOneLabels = listOf("OFF", "C1 (40%)", "C2 (60%)", "C3 (80%)", "C4 (100%)", "C5 (110%)")
    private val codebases = LloydIrEncoder.allCodebases

    private var selectedBrandIdx = 1
    private var activeTab = 0
    private var savedMyMode = Pair("COOL", 24)
    private var toneGen: ToneGenerator? = null
    private var sleepTimer: CountDownTimer? = null
    private val sweepHandler = Handler(Looper.getMainLooper())
    private var sweepRunnable: Runnable? = null
    private var isSweeping = false
    private var sweepStep = 0
    private val curveRunnables = mutableListOf<Runnable>()

    // Views
    private lateinit var rootContainer: View
    private lateinit var homeGridScreen: LinearLayout
    private lateinit var remoteScreen: LinearLayout
    private lateinit var homeRoomsGrid: LinearLayout
    private lateinit var tvIrStatus: TextView
    private lateinit var tvProfile: TextView
    private lateinit var tvBrandLabel: TextView
    private lateinit var tvComfortBadge: TextView
    private lateinit var tvIrLedDot: TextView
    private lateinit var tvIrCodeMini: TextView
    private lateinit var tvLcdPower: TextView
    private lateinit var tvLcdIcons: TextView
    private lateinit var tvLcdTemp: TextView
    private lateinit var tvLcdModeFan: TextView
    private lateinit var tvLcdSwing: TextView
    private lateinit var tvLcdClock: TextView
    private lateinit var tvMyModeSaved: TextView
    private lateinit var tvIndoorLed: TextView
    private lateinit var tvIndoorStatus: TextView
    private lateinit var tvAutoOffLabel: TextView
    private lateinit var tvHexFrame: TextView
    private lateinit var btnPower: Button
    private lateinit var btnSoundToggle: ImageButton
    private lateinit var lcdCard: LinearLayout
    private lateinit var indoorUnitCard: LinearLayout
    private lateinit var tabContainer: LinearLayout
    private lateinit var viewRemote: LinearLayout
    private lateinit var viewPresets: LinearLayout
    private lateinit var viewDiagnostics: LinearLayout
    private lateinit var thermalArcView: ThermalArcView
    private lateinit var airflowView: AirflowVisualizerView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        irManager = getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
        hasIrBlaster = irManager?.hasIrEmitter() == true
        toneGen = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 65) }.getOrNull()

        bindViews()
        loadAllPrefs()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!showingHomeGrid) {
                    stopSweep()
                    showingHomeGrid = true
                    render()
                } else {
                    finish()
                }
            }
        })

        val carrierInfo = if (hasIrBlaster) {
            val ranges = runCatching { irManager?.carrierFrequencies }.getOrNull()
            val has38k = ranges?.any { 38000 in it.minFrequency..it.maxFrequency } ?: true
            if (has38k) "IR BLASTER READY • 38 KHZ" else "IR BLASTER READY"
        } else {
            "NO IR BLASTER • TAP FOR HELP"
        }
        tvIrStatus.text = carrierInfo
        tvIrStatus.setOnClickListener {
            if (!hasIrBlaster) {
                AlertDialog.Builder(this)
                    .setTitle("No Built-In IR Blaster Detected")
                    .setMessage("This phone does not have an infrared (IR) transmitter, so no IR remote app can control an AC directly.\n\nOptions:\n• Use a phone with a built-in IR blaster (e.g., Xiaomi/Poco/Redmi/OnePlus)\n• Plug in a USB-C IR blaster adapter\n• Or use your AC's official Wi-Fi app if your unit supports Wi-Fi.")
                    .setPositiveButton("Got It", null)
                    .show()
            } else {
                toast("Point top of phone at AC (3–5m line-of-sight)")
            }
        }
        findViewById<TextView>(R.id.tvIrChecklist).text = if (hasIrBlaster) {
            "✓ IR Hardware: Ready (38 kHz)\n✓ Privacy: Offline • Zero Ads • Zero Tracking\n• Tip: Point top edge of phone directly at AC (within 3–5 m) and remove thick cases covering the IR window."
        } else {
            "✕ IR Hardware: Not detected on this phone\n✓ Privacy: Offline • Zero Ads • Zero Tracking\n• Tip: An IR blaster (built-in or USB-C) is required to send AC signals."
        }

        bindHomeControls()
        bindTopControls()
        bindTabs()
        bindButtons()
        bindPresets()
        render()

        val prefs = getSharedPreferences("lloyd_pro_remote", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("has_completed_setup", false)) {
            showBrandPickerDialog(isFirstSetup = true, isAddingNewAc = false)
        }
    }

    override fun onDestroy() {
        sleepTimer?.cancel()
        stopSweep()
        stopSleepCurve()
        toneGen?.release()
        super.onDestroy()
    }

    private fun bindViews() {
        rootContainer = findViewById(R.id.rootContainer)
        homeGridScreen = findViewById(R.id.homeGridScreen)
        remoteScreen = findViewById(R.id.remoteScreen)
        homeRoomsGrid = findViewById(R.id.homeRoomsGrid)
        tvIrStatus = findViewById(R.id.tvIrStatus)
        tvProfile = findViewById(R.id.tvProfile)
        tvBrandLabel = findViewById(R.id.tvBrandLabel)
        tvComfortBadge = findViewById(R.id.tvComfortBadge)
        tvIrLedDot = findViewById(R.id.tvIrLedDot)
        tvIrCodeMini = findViewById(R.id.tvIrCodeMini)
        tvLcdPower = findViewById(R.id.tvLcdPower)
        tvLcdIcons = findViewById(R.id.tvLcdIcons)
        tvLcdTemp = findViewById(R.id.tvLcdTemp)
        tvLcdModeFan = findViewById(R.id.tvLcdModeFan)
        tvLcdSwing = findViewById(R.id.tvLcdSwing)
        tvLcdClock = findViewById(R.id.tvLcdClock)
        tvMyModeSaved = findViewById(R.id.tvMyModeSaved)
        tvIndoorLed = findViewById(R.id.tvIndoorLed)
        tvIndoorStatus = findViewById(R.id.tvIndoorStatus)
        tvAutoOffLabel = findViewById(R.id.tvAutoOffLabel)
        tvHexFrame = findViewById(R.id.tvHexFrame)
        btnPower = findViewById(R.id.btnPower)
        btnSoundToggle = findViewById(R.id.btnSoundToggle)
        lcdCard = findViewById(R.id.lcdCard)
        indoorUnitCard = findViewById(R.id.indoorUnitCard)
        tabContainer = findViewById(R.id.tabContainer)
        viewRemote = findViewById(R.id.viewRemote)
        viewPresets = findViewById(R.id.viewPresets)
        viewDiagnostics = findViewById(R.id.viewDiagnostics)

        thermalArcView = ThermalArcView(this)
        findViewById<FrameLayout>(R.id.thermalArcHost).addView(thermalArcView, 0)

        airflowView = AirflowVisualizerView(this)
        findViewById<FrameLayout>(R.id.airflowCanvasHost).addView(airflowView)
    }

    private fun dp(value: Int): Float = value * resources.displayMetrics.density

    private fun make3DKey(topHex: String, botHex: String, strokeHex: String, radiusDp: Int = 12, rippleHex: String = "#3338BDF8"): RippleDrawable {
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
            setLayerInset(1, 0, 0, 0, dp(2).toInt())
        }
        val mask = GradientDrawable().apply { cornerRadius = dp(radiusDp); setColor(Color.WHITE) }
        return RippleDrawable(ColorStateList.valueOf(Color.parseColor(rippleHex)), layered, mask)
    }

    private fun styleKey(id: Int, topHex: String, botHex: String, strokeHex: String, textHex: String? = null, radiusDp: Int = 12) {
        val btn = findViewById<Button>(id) ?: return
        btn.backgroundTintList = null
        btn.background = make3DKey(topHex, botHex, strokeHex, radiusDp)
        if (textHex != null) btn.setTextColor(Color.parseColor(textHex))
    }

    private fun roomKey(suffix: String): String = "room_${roomIdx}_$suffix"

    private fun loadAllPrefs() {
        val prefs = getSharedPreferences("lloyd_pro_remote", Context.MODE_PRIVATE)
        isDarkMode = prefs.getBoolean("dark_mode", true)
        unitFahrenheit = prefs.getBoolean("unit_f", false)
        soundEnabled = prefs.getBoolean("sound", true)

        val count = prefs.getInt("room_count", 3).coerceAtLeast(1)
        rooms.clear()
        val defaults = listOf("Living Room", "Bedroom", "Guest Room")
        for (i in 0 until count) {
            val fallback = defaults.getOrElse(i) { "Room ${i + 1}" }
            rooms.add(prefs.getString("room_name_$i", fallback) ?: fallback)
        }
        roomIdx = prefs.getInt("active_room", 0).coerceIn(0, rooms.lastIndex)
        loadRoomState(restoreActiveRoom = false)
    }

    private fun loadRoomState(restoreActiveRoom: Boolean = true) {
        val prefs = getSharedPreferences("lloyd_pro_remote", Context.MODE_PRIVATE)
        if (restoreActiveRoom && rooms.isNotEmpty()) {
            roomIdx = prefs.getInt("active_room", 0).coerceIn(0, rooms.lastIndex)
        }
        val profName = prefs.getString(roomKey("profile"), AcProfile.SPLIT_INVERTER.name)
        state.profile = runCatching { AcProfile.valueOf(profName ?: "") }.getOrDefault(AcProfile.SPLIT_INVERTER)
        state.brandName = prefs.getString(roomKey("brandName"), "Lloyd (Havells)") ?: "Lloyd (Havells)"
        state.codebase = prefs.getString(roomKey("codebase"), state.profile.defaultCodebase) ?: "LLOYD-HAVELLS"
        selectedBrandIdx = LloydIrEncoder.indianBrands.indexOfFirst { it.name == state.brandName }.let { if (it >= 0) it else 1 }
        state.tempC = prefs.getInt(roomKey("tempC"), 24)
        state.mode = prefs.getString(roomKey("mode"), "COOL") ?: "COOL"
        state.power = prefs.getBoolean(roomKey("power"), false)
        state.fan = prefs.getString(roomKey("fan"), "AUTO") ?: "AUTO"
        state.vSwing = prefs.getString(roomKey("vSwing"), "P3") ?: "P3"
        state.hSwing = prefs.getString(roomKey("hSwing"), "CTR") ?: "CTR"
        state.sixInOneIdx = prefs.getInt(roomKey("sixInOneIdx"), 0)
        state.turbo = prefs.getBoolean(roomKey("turbo"), false)
        state.eco = prefs.getBoolean(roomKey("eco"), false)
        state.sleep = prefs.getBoolean(roomKey("sleep"), false)
        state.silent = prefs.getBoolean(roomKey("silent"), false)
        state.dg = prefs.getBoolean(roomKey("dg"), false)
        state.iceClean = prefs.getBoolean(roomKey("iceClean"), false)
        state.puroAir = prefs.getBoolean(roomKey("puroAir"), false)
        state.humidityMode = prefs.getBoolean(roomKey("humidityMode"), false)
        state.displayOn = prefs.getBoolean(roomKey("displayOn"), true)
        state.wifiOn = prefs.getBoolean(roomKey("wifiOn"), true)
        state.childLock = prefs.getBoolean(roomKey("childLock"), false)
        state.timerOnHours = prefs.getInt(roomKey("timerOnHours"), 0)
        state.timerOffHours = prefs.getInt(roomKey("timerOffHours"), 0)
    }

    private fun savePrefs() {
        val editor = getSharedPreferences("lloyd_pro_remote", Context.MODE_PRIVATE).edit()
            .putBoolean("dark_mode", isDarkMode)
            .putBoolean("unit_f", unitFahrenheit)
            .putBoolean("sound", soundEnabled)
            .putInt("room_count", rooms.size)
            .putInt("active_room", roomIdx)
        for (i in rooms.indices) {
            editor.putString("room_name_$i", rooms[i])
        }
        editor.putString(roomKey("profile"), state.profile.name)
            .putString(roomKey("brandName"), state.brandName)
            .putString(roomKey("codebase"), state.codebase)
            .putInt(roomKey("tempC"), state.tempC)
            .putString(roomKey("mode"), state.mode)
            .putBoolean(roomKey("power"), state.power)
            .putString(roomKey("fan"), state.fan)
            .putString(roomKey("vSwing"), state.vSwing)
            .putString(roomKey("hSwing"), state.hSwing)
            .putInt(roomKey("sixInOneIdx"), state.sixInOneIdx)
            .putBoolean(roomKey("turbo"), state.turbo)
            .putBoolean(roomKey("eco"), state.eco)
            .putBoolean(roomKey("sleep"), state.sleep)
            .putBoolean(roomKey("silent"), state.silent)
            .putBoolean(roomKey("dg"), state.dg)
            .putBoolean(roomKey("iceClean"), state.iceClean)
            .putBoolean(roomKey("puroAir"), state.puroAir)
            .putBoolean(roomKey("humidityMode"), state.humidityMode)
            .putBoolean(roomKey("displayOn"), state.displayOn)
            .putBoolean(roomKey("wifiOn"), state.wifiOn)
            .putBoolean(roomKey("childLock"), state.childLock)
            .putInt(roomKey("timerOnHours"), state.timerOnHours)
            .putInt(roomKey("timerOffHours"), state.timerOffHours)
            .apply()
        AcRemoteWidgetProvider.updateAllWidgets(this)
    }

    private fun deleteRoom(idx: Int) {
        if (rooms.size <= 1) {
            toast("Keep at least 1 AC room")
            return
        }
        val prefs = getSharedPreferences("lloyd_pro_remote", Context.MODE_PRIVATE)
        val keys = listOf("profile", "brandName", "codebase", "tempC", "mode", "power", "fan", "vSwing", "hSwing", "sixInOneIdx", "turbo", "eco", "sleep", "silent", "dg", "iceClean", "puroAir", "humidityMode", "displayOn", "wifiOn", "childLock", "timerOnHours", "timerOffHours")
        val edit = prefs.edit()
        for (i in idx until rooms.lastIndex) {
            edit.putString("room_name_$i", rooms[i + 1])
            for (k in keys) {
                val nextVal = prefs.all["room_${i + 1}_$k"]
                when (nextVal) {
                    is String -> edit.putString("room_${i}_$k", nextVal)
                    is Int -> edit.putInt("room_${i}_$k", nextVal)
                    is Boolean -> edit.putBoolean("room_${i}_$k", nextVal)
                    else -> edit.remove("room_${i}_$k")
                }
            }
        }
        val last = rooms.lastIndex
        edit.remove("room_name_$last")
        for (k in keys) edit.remove("room_${last}_$k")
        rooms.removeAt(idx)
        edit.putInt("room_count", rooms.size)
        roomIdx = roomIdx.coerceIn(0, rooms.lastIndex)
        edit.putInt("active_room", roomIdx)
        edit.apply()
        loadRoomState(restoreActiveRoom = false)
        render()
        toast("AC removed")
    }

    private fun feedbackTap() {
        rootContainer.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        val vib = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vib?.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vib?.vibrate(18)
        }
        if (soundEnabled) {
            runCatching { toneGen?.startTone(ToneGenerator.TONE_PROP_BEEP, 35) }
        }
    }

    private fun bindHomeControls() {
        findViewById<Button>(R.id.btnHomeTheme).setOnClickListener {
            feedbackTap(); isDarkMode = !isDarkMode; savePrefs(); render()
        }
        findViewById<Button>(R.id.btnAddAcTop).setOnClickListener {
            feedbackTap(); showBrandPickerDialog(isFirstSetup = false, isAddingNewAc = true)
        }
    }

    private fun bindTopControls() {
        findViewById<Button>(R.id.btnBackToRooms).setOnClickListener {
            feedbackTap(); stopSweep(); showingHomeGrid = true; render()
        }
        findViewById<Button>(R.id.btnThemeToggle).setOnClickListener {
            feedbackTap(); isDarkMode = !isDarkMode; savePrefs(); render()
        }
        findViewById<Button>(R.id.btnUnitToggle).setOnClickListener {
            feedbackTap(); unitFahrenheit = !unitFahrenheit; savePrefs(); render()
        }
        btnSoundToggle.setOnClickListener {
            soundEnabled = !soundEnabled
            if (soundEnabled) feedbackTap()
            savePrefs()
            render()
            toast(if (soundEnabled) "Tap Sound ON" else "Tap Sound OFF")
        }
        findViewById<Button>(R.id.btnRenameRoom).setOnClickListener {
            feedbackTap(); showRenameRoomDialog(roomIdx)
        }
        findViewById<Button>(R.id.btnAddAcInTab).setOnClickListener {
            feedbackTap(); showBrandPickerDialog(isFirstSetup = false, isAddingNewAc = true)
        }
    }

    private fun brandLogoMeta(brandName: String): Pair<String, String> {
        return when {
            brandName.startsWith("Lloyd") -> "LLOYD" to "#D92626"
            brandName.startsWith("Voltas") -> "VOLTAS" to "#005BAC"
            brandName.startsWith("Daikin") -> "DAIKIN" to "#0097E0"
            brandName.startsWith("LG") -> "LG" to "#A50034"
            brandName.startsWith("Samsung") -> "SAMSUNG" to "#1428A0"
            brandName.startsWith("Blue Star") -> "BLUE★" to "#0054A6"
            brandName.startsWith("Hitachi") -> "HITACHI" to "#E60012"
            brandName.startsWith("Panasonic") -> "Pana" to "#004098"
            brandName.startsWith("O General") -> "O·GEN" to "#0F766E"
            brandName.startsWith("Godrej") -> "Godrej" to "#16A34A"
            brandName.startsWith("Carrier") -> "Carrier" to "#003087"
            brandName.startsWith("Haier") -> "Haier" to "#005AAB"
            brandName.startsWith("Whirlpool") -> "WP" to "#D97706"
            brandName.startsWith("TCL") -> "TCL" to "#E30613"
            brandName.startsWith("IFB") -> "IFB" to "#3730A3"
            brandName.startsWith("Midea") -> "Midea" to "#009FE3"
            brandName.startsWith("Kelvinator") -> "KELV" to "#0D9488"
            brandName.startsWith("Onida") -> "ONIDA" to "#7C3AED"
            brandName.startsWith("Croma") -> "croma" to "#00B59D"
            brandName.startsWith("Hisense") -> "Hisense" to "#00AAA6"
            else -> "ALL" to "#EAB308"
        }
    }

    private fun acTypeIcon(profile: AcProfile): String = when (profile) {
        AcProfile.SPLIT_INVERTER -> "❄️"
        AcProfile.HOT_COLD -> "🔥"
        AcProfile.WINDOW_AC -> "🪟"
        AcProfile.SMART_IAQ -> "📡"
        AcProfile.UNIVERSAL_ALL -> "🌐"
    }

    private fun showBrandPickerDialog(isFirstSetup: Boolean, isAddingNewAc: Boolean, forPairingOnly: Boolean = false) {
        val dark = isDarkMode
        val brands = LloydIrEncoder.indianBrands

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16).toInt(), dp(16).toInt(), dp(16).toInt(), dp(14).toInt())
            background = GradientDrawable().apply {
                cornerRadius = dp(24)
                setColor(Color.parseColor(if (dark) "#0B1220" else "#F8FAFC"))
                setStroke(dp(1).toInt(), Color.parseColor(if (dark) "#24344D" else "#CBD5E1"))
            }
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = when {
                isAddingNewAc -> "Add New AC"
                forPairingOnly -> "Select Indian AC Brand"
                else -> "Welcome! Choose Your AC"
            }
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(if (dark) "#F8FAFC" else "#0F172A"))
        })
        titleCol.addView(TextView(this).apply {
            text = "${brands.size} Indian brands  •  Tap a brand card"
            textSize = 11f
            setTextColor(Color.parseColor(if (dark) "#94A3B8" else "#64748B"))
        })
        headerRow.addView(titleCol)

        lateinit var dialog: AlertDialog
        if (!isFirstSetup) {
            val btnClose = TextView(this).apply {
                text = "✕"
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor(if (dark) "#CBD5E1" else "#334155"))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(if (dark) "#1A253A" else "#E2E8F0"))
                }
                layoutParams = LinearLayout.LayoutParams(dp(34).toInt(), dp(34).toInt())
                setOnClickListener { dialog.dismiss() }
            }
            headerRow.addView(btnClose)
        }
        container.addView(headerRow)

        val searchBox = EditText(this).apply {
            hint = "Search brand (e.g. Lloyd, Daikin, Voltas)..."
            setSingleLine(true)
            textSize = 13f
            setTextColor(Color.parseColor(if (dark) "#F8FAFC" else "#0F172A"))
            setHintTextColor(Color.parseColor("#64748B"))
            setPadding(dp(14).toInt(), dp(10).toInt(), dp(14).toInt(), dp(10).toInt())
            background = GradientDrawable().apply {
                cornerRadius = dp(14)
                setColor(Color.parseColor(if (dark) "#131D31" else "#FFFFFF"))
                setStroke(dp(1).toInt(), Color.parseColor(if (dark) "#2B3B58" else "#CBD5E1"))
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12).toInt()
                bottomMargin = dp(12).toInt()
            }
        }
        container.addView(searchBox)

        val scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(420).toInt())
            isVerticalScrollBarEnabled = false
        }
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scrollView.addView(grid)
        container.addView(scrollView)

        fun onBrandPicked(brand: IndianBrand, origIdx: Int) {
            feedbackTap()
            dialog.dismiss()
            if (forPairingOnly) {
                selectedBrandIdx = origIdx
                state.brandName = brand.name
                state.codebase = brand.protocols.first()
                savePrefs(); render(); blinkModelBadge()
                toast("Selected ${brand.name} — tap Auto-Sweep or Next")
                return
            }
            if (isAddingNewAc) {
                savePrefs()
                val shortName = brand.name.split(" ").first()
                rooms.add("$shortName AC")
                roomIdx = rooms.lastIndex
                state.tempC = 24; state.mode = "COOL"; state.power = false
            }
            selectedBrandIdx = origIdx
            state.brandName = brand.name
            state.codebase = brand.protocols.first()
            showAcTypePickerDialog(isFirstSetup, isAddingNewAc)
        }

        fun renderGrid(query: String) {
            grid.removeAllViews()
            val q = query.trim().lowercase(Locale.US)
            val filtered = brands.mapIndexed { idx, b -> idx to b }
                .filter { q.isEmpty() || it.second.name.lowercase(Locale.US).contains(q) }

            var i = 0
            while (i < filtered.size) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = dp(10).toInt()
                    }
                }
                for (col in 0..1) {
                    if (i + col < filtered.size) {
                        val (origIdx, brand) = filtered[i + col]
                        val (wordmark, hex) = brandLogoMeta(brand.name)
                        val isSelected = brand.name == state.brandName && !isAddingNewAc
                        val isAll = brand.name.startsWith("All Indian")

                        val card = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            gravity = Gravity.CENTER_HORIZONTAL
                            setPadding(dp(10).toInt(), dp(12).toInt(), dp(10).toInt(), dp(11).toInt())
                            background = GradientDrawable().apply {
                                cornerRadius = dp(16)
                                setColor(Color.parseColor(if (isSelected) (if (dark) "#2A2108" else "#FEF9C3") else (if (dark) "#131D31" else "#FFFFFF")))
                                setStroke(dp(if (isSelected) 2 else 1).toInt(), Color.parseColor(if (isSelected) "#FACC15" else (if (dark) "#24344D" else "#CBD5E1")))
                            }
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                                if (col == 0) marginEnd = dp(5).toInt() else marginStart = dp(5).toInt()
                            }
                            setOnClickListener { onBrandPicked(brand, origIdx) }
                        }

                        // Stylized Brand Wordmark Badge
                        val logoBadge = TextView(this).apply {
                            text = wordmark
                            textSize = if (wordmark.length > 5) 11f else 13f
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(Color.parseColor(if (isAll) "#0F172A" else "#FFFFFF"))
                            gravity = Gravity.CENTER
                            isSingleLine = true
                            background = GradientDrawable(
                                GradientDrawable.Orientation.TL_BR,
                                intArrayOf(Color.parseColor(hex), Color.parseColor(hex))
                            ).apply {
                                cornerRadius = dp(12)
                                setStroke(dp(1).toInt(), Color.parseColor("#33FFFFFF"))
                            }
                            layoutParams = LinearLayout.LayoutParams(dp(78).toInt(), dp(38).toInt()).apply {
                                bottomMargin = dp(8).toInt()
                            }
                        }

                        val tvName = TextView(this).apply {
                            text = brand.name.replace(" (Tata)", "").replace(" (Fujitsu)", "").replace(" (Havells)", "")
                            textSize = 12.5f
                            maxLines = 1
                            ellipsize = android.text.TextUtils.TruncateAt.END
                            gravity = Gravity.CENTER
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(Color.parseColor(if (dark) "#F8FAFC" else "#0F172A"))
                        }

                        val tvCodes = TextView(this).apply {
                            text = if (isSelected) "✓ Selected" else "${brand.protocols.size} IR codes"
                            textSize = 10f
                            gravity = Gravity.CENTER
                            setTextColor(Color.parseColor(if (isSelected) "#FACC15" else "#64748B"))
                            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                                topMargin = dp(2).toInt()
                            }
                        }

                        card.addView(logoBadge)
                        card.addView(tvName)
                        card.addView(tvCodes)
                        row.addView(card)
                    } else {
                        row.addView(View(this).apply {
                            layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(5).toInt() }
                        })
                    }
                }
                grid.addView(row)
                i += 2
            }
        }

        renderGrid("")
        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderGrid(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        dialog = AlertDialog.Builder(this)
            .setView(container)
            .setCancelable(!isFirstSetup)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
    }

    private fun showAcTypePickerDialog(isFirstSetup: Boolean, isAddingNewAc: Boolean) {
        val profiles = AcProfile.values()
        val adapter = object : BaseAdapter() {
            override fun getCount(): Int = profiles.size
            override fun getItem(position: Int): Any = profiles[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val p = profiles[position]
                val row = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14).toInt(), dp(12).toInt(), dp(14).toInt(), dp(12).toInt())
                }
                val icon = TextView(this@MainActivity).apply {
                    text = acTypeIcon(p); textSize = 20f; gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(dp(40).toInt(), dp(40).toInt()).apply { marginEnd = dp(12).toInt() }
                }
                val col = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
                col.addView(TextView(this@MainActivity).apply { text = p.displayName; textSize = 15f; setTypeface(null, Typeface.BOLD) })
                col.addView(TextView(this@MainActivity).apply { text = "Modes: ${p.modes.joinToString(", ")}"; textSize = 11f; setTextColor(Color.parseColor("#64748B")) })
                row.addView(icon); row.addView(col)
                return row
            }
        }

        AlertDialog.Builder(this)
            .setTitle("Select AC Type (${state.brandName})")
            .setAdapter(adapter) { _, which ->
                state.profile = profiles[which]
                if (!state.profile.modes.contains(state.mode)) state.mode = "COOL"
                if (isFirstSetup) {
                    getSharedPreferences("lloyd_pro_remote", Context.MODE_PRIVATE)
                        .edit().putBoolean("has_completed_setup", true).apply()
                }
                savePrefs()
                if (isAddingNewAc) {
                    showingHomeGrid = false
                    showRenameRoomDialog(roomIdx)
                }
                render()
                toast("Saved ${state.brandName} • ${state.profile.displayName}")
            }
            .setCancelable(!isFirstSetup)
            .show()
    }

    private fun showRoomOptionsDialog(idx: Int) {
        val options = arrayOf("Open Remote", "Rename AC / Room", "Change Brand / Type", "Delete AC")
        AlertDialog.Builder(this)
            .setTitle(rooms[idx])
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openRoom(idx)
                    1 -> showRenameRoomDialog(idx)
                    2 -> {
                        savePrefs(); roomIdx = idx; loadRoomState(false)
                        showBrandPickerDialog(isFirstSetup = false, isAddingNewAc = false)
                    }
                    3 -> deleteRoom(idx)
                }
            }
            .show()
    }

    private fun openRoom(idx: Int) {
        feedbackTap()
        savePrefs()
        roomIdx = idx
        loadRoomState(restoreActiveRoom = false)
        savePrefs()
        showingHomeGrid = false
        showTab(0)
        render()
    }

    private fun renderHomeGrid(dark: Boolean) {
        homeRoomsGrid.removeAllViews()
        val prefs = getSharedPreferences("lloyd_pro_remote", Context.MODE_PRIVATE)

        var i = 0
        while (i < rooms.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(12).toInt()
                }
            }
            for (col in 0..1) {
                val idx = i + col
                if (idx < rooms.size) {
                    val acName = rooms[idx]
                    val bName = if (idx == roomIdx) state.brandName else (prefs.getString("room_${idx}_brandName", "Lloyd (Havells)") ?: "Lloyd (Havells)")
                    val temp = if (idx == roomIdx) state.tempC else prefs.getInt("room_${idx}_tempC", 24)
                    val pwr = if (idx == roomIdx) state.power else prefs.getBoolean("room_${idx}_power", false)
                    val (code, hex) = brandLogoMeta(bName)

                    val card = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(16).toInt(), dp(16).toInt(), dp(16).toInt(), dp(16).toInt())
                        background = GradientDrawable().apply {
                            cornerRadius = dp(20)
                            setColor(Color.parseColor(if (dark) "#1A1D24" else "#FFFFFF"))
                            setStroke(dp(1).toInt(), Color.parseColor(if (pwr) "#38BDF8" else (if (dark) "#262B36" else "#CBD5E1")))
                        }
                        layoutParams = LinearLayout.LayoutParams(0, dp(138).toInt(), 1f).apply {
                            if (col == 0) marginEnd = dp(6).toInt() else marginStart = dp(6).toInt()
                        }
                        setOnClickListener { openRoom(idx) }
                        setOnLongClickListener { showRoomOptionsDialog(idx); true }
                    }

                    val topRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    val acIcon = ImageView(this).apply {
                        setImageResource(R.drawable.ic_ac_unit)
                        layoutParams = LinearLayout.LayoutParams(dp(44).toInt(), dp(28).toInt())
                    }
                    val spacer = View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }
                    val badge = TextView(this).apply {
                        text = code
                        textSize = 10f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor(hex)) }
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(24).toInt())
                        setPadding(dp(8).toInt(), 0, dp(8).toInt(), 0)
                        background = GradientDrawable().apply { cornerRadius = dp(12); setColor(Color.parseColor(hex)) }
                    }
                    topRow.addView(acIcon); topRow.addView(spacer); topRow.addView(badge)

                    val midSpacer = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, 0, 1f) }

                    val tvStatus = TextView(this).apply {
                        text = if (pwr) "● ON • ${formatTemp(temp)}" else "OFF • ${formatTemp(temp)}"
                        textSize = 11f
                        setTextColor(Color.parseColor(if (pwr) "#38BDF8" else "#64748B"))
                    }
                    val tvName = TextView(this).apply {
                        text = acName
                        textSize = 15f
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.parseColor(if (dark) "#F8FAFC" else "#0F172A"))
                    }

                    card.addView(topRow)
                    card.addView(midSpacer)
                    card.addView(tvStatus)
                    card.addView(tvName)
                    row.addView(card)
                } else {
                    row.addView(View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(138).toInt(), 1f).apply {
                            marginStart = dp(6).toInt()
                        }
                    })
                }
            }
            homeRoomsGrid.addView(row)
            i += 2
        }
    }

    private fun renderSavedAcsList(dark: Boolean) {
        val host = findViewById<LinearLayout>(R.id.savedAcsContainer) ?: return
        host.removeAllViews()
        val prefs = getSharedPreferences("lloyd_pro_remote", Context.MODE_PRIVATE)

        for (i in rooms.indices) {
            val isActive = (i == roomIdx)
            val acName = rooms[i]
            val bName = if (isActive) state.brandName else (prefs.getString("room_${i}_brandName", "Lloyd (Havells)") ?: "Lloyd (Havells)")
            val profStr = if (isActive) state.profile.name else (prefs.getString("room_${i}_profile", AcProfile.SPLIT_INVERTER.name) ?: AcProfile.SPLIT_INVERTER.name)
            val prof = runCatching { AcProfile.valueOf(profStr) }.getOrDefault(AcProfile.SPLIT_INVERTER)
            val temp = if (isActive) state.tempC else prefs.getInt("room_${i}_tempC", 24)
            val pwr = if (isActive) state.power else prefs.getBoolean("room_${i}_power", false)
            val (code, hex) = brandLogoMeta(bName)

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12).toInt(), dp(10).toInt(), dp(10).toInt(), dp(10).toInt())
                background = GradientDrawable().apply {
                    cornerRadius = dp(14)
                    setColor(Color.parseColor(if (isActive) (if (dark) "#0C2D48" else "#E0F2FE") else (if (dark) "#0F172A" else "#FFFFFF")))
                    setStroke(dp(1).toInt(), Color.parseColor(if (isActive) "#38BDF8" else (if (dark) "#1E293B" else "#CBD5E1")))
                }
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(8).toInt()
                }
                setOnClickListener { openRoom(i) }
                setOnLongClickListener { showRoomOptionsDialog(i); true }
            }

            val logo = TextView(this).apply {
                text = code; textSize = 9.5f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE); gravity = Gravity.CENTER; isSingleLine = true
                background = GradientDrawable().apply { cornerRadius = dp(10); setColor(Color.parseColor(hex)) }
                layoutParams = LinearLayout.LayoutParams(dp(56).toInt(), dp(32).toInt()).apply { marginEnd = dp(10).toInt() }
            }

            val infoCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            infoCol.addView(TextView(this).apply {
                text = if (isActive) "$acName  •  ✓ Active" else acName
                textSize = 14f; setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(if (dark) "#F8FAFC" else "#0F172A"))
            })
            infoCol.addView(TextView(this).apply {
                text = "${acTypeIcon(prof)} $bName • ${formatTemp(temp)} ${if (pwr) "ON" else "OFF"}"
                textSize = 11f; setTextColor(Color.parseColor(if (dark) "#94A3B8" else "#475569"))
            })

            val btnRename = Button(this).apply {
                text = "✏️"; textSize = 13f; backgroundTintList = null
                background = make3DKey(if (dark) "#1A253A" else "#F1F5F9", if (dark) "#0F172A" else "#E2E8F0", if (dark) "#2B3B58" else "#CBD5E1", 10)
                layoutParams = LinearLayout.LayoutParams(dp(40).toInt(), dp(36).toInt())
                setPadding(0, 0, 0, 0)
                setOnClickListener { feedbackTap(); showRenameRoomDialog(i) }
            }

            card.addView(logo); card.addView(infoCol); card.addView(btnRename)
            host.addView(card)
        }
    }

    private fun showRenameRoomDialog(idx: Int) {
        val input = EditText(this).apply {
            setText(rooms[idx])
            setSelection(text.length)
            hint = "Enter room / AC name"
            setPadding(dp(20).toInt(), dp(14).toInt(), dp(20).toInt(), dp(14).toInt())
        }
        AlertDialog.Builder(this)
            .setTitle("Rename AC / Room")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val clean = input.text.toString().trim()
                if (clean.isNotEmpty()) {
                    rooms[idx] = clean
                    savePrefs()
                    render()
                    toast("Renamed to $clean")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun bindTabs() {
        findViewById<Button>(R.id.tabRemote).setOnClickListener { feedbackTap(); showTab(0) }
        findViewById<Button>(R.id.tabPresets).setOnClickListener { feedbackTap(); showTab(1) }
        findViewById<Button>(R.id.tabDiag).setOnClickListener { feedbackTap(); showTab(2) }
    }

    private fun showTab(index: Int) {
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
            toast("Auto-off timer cleared")
            return
        }
        sleepTimer = object : CountDownTimer(minutes * 60_000L, 1000L) {
            override fun onTick(ms: Long) {
                val m = ms / 60_000L
                val s = (ms % 60_000L) / 1000L
                tvAutoOffLabel.text = "AUTO-OFF IN %02d:%02d".format(m, s)
            }
            override fun onFinish() {
                tvAutoOffLabel.text = "AUTO-OFF COUNTDOWN (SLEEP GUARD)"
                if (state.power) {
                    state.power = false
                    transmit("Sleep Guard Auto-Off")
                }
            }
        }.start()
        toast("AC will turn OFF automatically in $minutes min")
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

        findViewById<Button>(R.id.btnCurve8h).setOnClickListener { feedbackTap(); startSleepCurve(true) }
        findViewById<Button>(R.id.btnCurve4h).setOnClickListener { feedbackTap(); startSleepCurve(false) }
        findViewById<Button>(R.id.btnCurveStop).setOnClickListener { feedbackTap(); stopSleepCurve(); toast("Sleep curve stopped") }

        findViewById<Button>(R.id.btnSelectBrand).setOnClickListener {
            feedbackTap(); stopSweep()
            showBrandPickerDialog(isFirstSetup = false, isAddingNewAc = false, forPairingOnly = true)
        }
        findViewById<Button>(R.id.btnAutoSweep).setOnClickListener {
            feedbackTap()
            if (isSweeping) stopSweep() else startSweep()
        }
        findViewById<Button>(R.id.btnPrevProtocol).setOnClickListener {
            feedbackTap(); stopSweep()
            val list = activeBrandProtocols()
            val cur = list.indexOf(state.codebase).let { if (it < 0) 0 else it }
            val prev = (cur - 1 + list.size) % list.size
            testProtocolStep(list[prev], prev + 1, list.size)
        }
        findViewById<Button>(R.id.btnNextProtocol).setOnClickListener {
            feedbackTap(); stopSweep()
            val list = activeBrandProtocols()
            val cur = list.indexOf(state.codebase).let { if (it < 0) 0 else it }
            val next = (cur + 1) % list.size
            testProtocolStep(list[next], next + 1, list.size)
        }
        findViewById<Button>(R.id.btnLockPairedCode).setOnClickListener {
            feedbackTap(); stopSweep(); savePrefs()
            toast("Saved ${state.codebase} for ${rooms[roomIdx]}!")
            showTab(0)
        }
    }

    private fun activeBrandProtocols(): List<String> =
        LloydIrEncoder.indianBrands.getOrNull(selectedBrandIdx)?.protocols ?: LloydIrEncoder.allCodebases

    private fun blinkModelBadge() {
        val badge = findViewById<TextView>(R.id.tvSweepBadge) ?: return
        badge.clearAnimation()
        badge.startAnimation(AlphaAnimation(1.0f, 0.15f).apply {
            duration = 260; repeatMode = Animation.REVERSE; repeatCount = 3
        })
    }

    private fun testProtocolStep(code: String, stepNum: Int, total: Int) {
        state.codebase = code
        state.power = !state.power
        state.mode = "COOL"
        if (state.power && state.tempC < 24) state.tempC = 24
        transmit("Pair Test $stepNum/$total: $code")
        findViewById<TextView>(R.id.tvSweepBadge)?.text =
            "Testing $stepNum/$total: ${LloydIrEncoder.protocolLabel(code)}"
        blinkModelBadge()
    }

    private fun startSweep() {
        val list = activeBrandProtocols()
        isSweeping = true
        sweepStep = 0
        val btn = findViewById<Button>(R.id.btnAutoSweep)
        val runner = object : Runnable {
            override fun run() {
                if (!isSweeping) return
                if (sweepStep >= list.size) {
                    stopSweep()
                    toast("Sweep complete — tap Save if your AC turned on/off")
                    return
                }
                val code = list[sweepStep]
                testProtocolStep(code, sweepStep + 1, list.size)
                btn.text = "⏹ Stop Sweep (${sweepStep + 1}/${list.size}: $code)"
                sweepStep++
                sweepHandler.postDelayed(this, 2000L)
            }
        }
        sweepRunnable = runner
        sweepHandler.post(runner)
    }

    private fun stopSweep() {
        isSweeping = false
        sweepRunnable?.let { sweepHandler.removeCallbacks(it) }
        sweepRunnable = null
        findViewById<Button>(R.id.btnAutoSweep)?.text = "⚡ Auto-Sweep Brand Protocols"
    }

    private fun startSleepCurve(isEightHour: Boolean) {
        stopSleepCurve()
        val tv = findViewById<TextView>(R.id.tvCurveStatus)
        val steps = if (isEightHour) {
            listOf(Triple(0L, 22, "COOL"), Triple(60 * 60_000L, 24, "COOL"), Triple(3 * 60 * 60_000L, 26, "SILENT"), Triple(7 * 60 * 60_000L, 0, "OFF"))
        } else {
            listOf(Triple(0L, 23, "COOL"), Triple(2 * 60 * 60_000L, 25, "ECO"), Triple(4 * 60 * 60_000L, 0, "OFF"))
        }
        for ((delayMs, temp, label) in steps) {
            val r = Runnable {
                if (label == "OFF") {
                    state.power = false; transmit("Sleep Curve: Auto-Off"); tv.text = "Curve completed • AC turned OFF"
                } else {
                    state.power = true; state.mode = "COOL"; state.tempC = temp
                    state.silent = (label == "SILENT"); state.eco = (label == "ECO")
                    transmit("Sleep Curve: ${temp}°C $label")
                    tv.text = if (isEightHour) "8h Curve Active • Now ${temp}°C" else "4h Curve Active • Now ${temp}°C"
                }
            }
            curveRunnables.add(r)
            sweepHandler.postDelayed(r, delayMs)
        }
        toast(if (isEightHour) "Started 8h Smart Sleep Curve" else "Started 4h Quick Nap Curve")
    }

    private fun stopSleepCurve() {
        curveRunnables.forEach { sweepHandler.removeCallbacks(it) }
        curveRunnables.clear()
        findViewById<TextView>(R.id.tvCurveStatus)?.text = "Curve idle • 22°C → 24°C (+1h) → 26°C Silent (+3h) → Off (+7h)"
    }

    private fun setQuickTemp(t: Int) {
        if (!checkUnlocked()) return
        state.power = true
        if (state.mode == "FAN" || state.eco) state.mode = "COOL"
        state.eco = false
        state.tempC = t
        transmit("Quick ${formatTemp(t)}")
    }

    private fun bindButtons() {
        findViewById<Button>(R.id.btnQuick18).setOnClickListener { setQuickTemp(18) }
        findViewById<Button>(R.id.btnQuick22).setOnClickListener { setQuickTemp(22) }
        findViewById<Button>(R.id.btnQuick24).setOnClickListener { setQuickTemp(24) }
        findViewById<Button>(R.id.btnQuick26).setOnClickListener { setQuickTemp(26) }

        findViewById<Button>(R.id.btnSwitchProfile).setOnClickListener {
            feedbackTap()
            val names = AcProfile.values().map { it.displayName }.toTypedArray()
            AlertDialog.Builder(this).setTitle("Select AC Type").setItems(names) { _, idx ->
                state.profile = AcProfile.values()[idx]
                if (!state.profile.modes.contains(state.mode)) state.mode = "COOL"
                savePrefs(); render(); toast("Switched to ${state.profile.displayName}")
            }.show()
        }

        findViewById<Button>(R.id.btnCycleCodebase).setOnClickListener {
            feedbackTap()
            val next = (codebases.indexOf(state.codebase) + 1) % codebases.size
            state.codebase = codebases[next]
            savePrefs(); render()
            toast("IR Protocol: ${state.codebase}")
        }

        btnPower.setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            if (!state.power) {
                state.power = true; state.iceClean = false
                if (state.bee24Rule && state.lastTempC in 16..23 && state.mode in listOf("COOL", "DRY", "Ai/AUTO", "AUTO")) {
                    state.tempC = 24
                    toast("Power ON (BEE 24°C reset)")
                } else state.tempC = state.lastTempC
            } else {
                state.lastTempC = state.tempC; state.power = false
            }
            transmit(if (state.power) "Power ON" else "Power OFF")
        }

        findViewById<Button>(R.id.btnTempUp).setOnClickListener {
            if (!checkPower() || !checkUnlocked()) return@setOnClickListener
            if (state.mode == "FAN" || state.eco) return@setOnClickListener toast("Locked in ${if (state.eco) "ECO" else "FAN"} mode")
            state.tempC = (state.tempC + 1).coerceAtMost(30)
            transmit("Temp + (${formatTemp(state.tempC)})")
        }

        findViewById<Button>(R.id.btnTempDown).setOnClickListener {
            if (!checkPower() || !checkUnlocked()) return@setOnClickListener
            if (state.mode == "FAN" || state.eco) return@setOnClickListener toast("Locked in ${if (state.eco) "ECO" else "FAN"} mode")
            state.tempC = (state.tempC - 1).coerceAtLeast(16)
            transmit("Temp - (${formatTemp(state.tempC)})")
        }

        findViewById<Button>(R.id.btnMode).setOnClickListener {
            if (!checkPower() || !checkUnlocked()) return@setOnClickListener
            val list = state.profile.modes
            state.mode = list[(list.indexOf(state.mode) + 1) % list.size]
            state.turbo = false; state.eco = false; state.dg = false; state.iceClean = false
            transmit("Mode -> ${state.mode}")
        }

        findViewById<Button>(R.id.btnFan).setOnClickListener {
            if (!checkPower() || !checkUnlocked()) return@setOnClickListener
            state.fan = fanLevels[(fanLevels.indexOf(state.fan) + 1) % fanLevels.size]
            state.turbo = false; state.silent = state.fan == "SILENT"
            transmit("Fan -> ${state.fan}")
        }

        findViewById<Button>(R.id.btnVSwing).setOnClickListener {
            if (!checkPower() || !checkUnlocked()) return@setOnClickListener
            state.vSwing = vSwings[(vSwings.indexOf(state.vSwing) + 1) % vSwings.size]
            transmit("V-Swing -> ${state.vSwing}")
        }

        findViewById<Button>(R.id.btnHSwing).setOnClickListener {
            if (!checkPower() || !checkUnlocked()) return@setOnClickListener
            state.hSwing = hSwings[(hSwings.indexOf(state.hSwing) + 1) % hSwings.size]
            transmit("H-Swing -> ${state.hSwing}")
        }

        findViewById<Button>(R.id.btn6in1).setOnClickListener {
            if (!checkPower() || !checkUnlocked()) return@setOnClickListener
            state.sixInOneIdx = (state.sixInOneIdx + 1) % sixInOneLabels.size
            if (state.sixInOneIdx > 0) { state.turbo = false; state.eco = false; state.dg = false }
            transmit("6-in-1 -> ${sixInOneLabels[state.sixInOneIdx]}")
        }

        findViewById<Button>(R.id.btnTurbo).setOnClickListener {
            if (!checkPower() || !checkUnlocked()) return@setOnClickListener
            state.turbo = !state.turbo
            if (state.turbo) { state.mode = "COOL"; state.eco = false; state.silent = false; state.dg = false; state.sixInOneIdx = 0; state.fan = "HIGH" }
            transmit("Turbo -> ${if (state.turbo) "ON" else "OFF"}")
        }

        findViewById<Button>(R.id.btnEco).setOnClickListener {
            if (!checkPower() || !checkUnlocked()) return@setOnClickListener
            state.eco = !state.eco
            if (state.eco) { state.mode = "COOL"; state.tempC = 24; state.turbo = false; state.dg = false }
            transmit("Eco -> ${if (state.eco) "ON" else "OFF"}")
        }

        findViewById<Button>(R.id.btnSleep).setOnClickListener {
            if (!checkPower() || !checkUnlocked()) return@setOnClickListener
            state.sleep = !state.sleep
            transmit("Sleep -> ${if (state.sleep) "ON" else "OFF"}")
        }

        findViewById<Button>(R.id.btnSilent).setOnClickListener {
            if (!checkPower() || !checkUnlocked()) return@setOnClickListener
            state.silent = !state.silent; state.fan = if (state.silent) "SILENT" else "AUTO"; state.turbo = false
            transmit("Silent -> ${if (state.silent) "ON" else "OFF"}")
        }

        findViewById<Button>(R.id.btnDg).setOnClickListener {
            if (!checkPower() || !checkUnlocked()) return@setOnClickListener
            state.dg = !state.dg
            if (state.dg) { state.turbo = false; state.eco = false; state.sixInOneIdx = 0 }
            transmit("DG Mode -> ${if (state.dg) "ON" else "OFF"}")
        }

        findViewById<Button>(R.id.btnIceClean).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.power = true; state.iceClean = !state.iceClean
            transmit("Ice Clean -> ${if (state.iceClean) "ON" else "OFF"}")
        }

        findViewById<Button>(R.id.btnHumidity).setOnClickListener {
            if (!checkPower() || !checkUnlocked()) return@setOnClickListener
            state.humidityMode = !state.humidityMode
            transmit("Humidity -> ${if (state.humidityMode) "ON" else "OFF"}")
        }

        findViewById<Button>(R.id.btnIaq).setOnClickListener {
            if (!checkPower() || !checkUnlocked()) return@setOnClickListener
            state.puroAir = !state.puroAir
            transmit("IAQ / PuroAir -> ${if (state.puroAir) "ON" else "OFF"}")
        }

        findViewById<Button>(R.id.btnMyMode).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.power = true; state.mode = savedMyMode.first; state.tempC = savedMyMode.second
            transmit("My Mode (${savedMyMode.first} ${formatTemp(savedMyMode.second)})")
        }

        findViewById<Button>(R.id.btnSaveMyMode).setOnClickListener {
            feedbackTap(); savedMyMode = Pair(state.mode, state.tempC); render()
            toast("Saved My Mode: ${savedMyMode.first} ${formatTemp(savedMyMode.second)}")
        }

        findViewById<Button>(R.id.btnTimerOn).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.timerOnHours = (state.timerOnHours + 1) % 13
            transmit("Timer ON -> ${state.timerOnHours}h")
        }

        findViewById<Button>(R.id.btnTimerOff).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.timerOffHours = (state.timerOffHours + 1) % 13
            transmit("Timer OFF -> ${state.timerOffHours}h")
        }

        findViewById<Button>(R.id.btnDisplay).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.displayOn = !state.displayOn
            transmit("Display -> ${if (state.displayOn) "ON" else "OFF"}")
        }

        findViewById<Button>(R.id.btnWifi).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            state.wifiOn = !state.wifiOn
            transmit("WiFi -> ${if (state.wifiOn) "ON" else "OFF"}")
        }

        findViewById<Button>(R.id.btnFilter).setOnClickListener {
            if (!checkUnlocked()) return@setOnClickListener
            transmit("Filter Reset")
        }

        findViewById<Button>(R.id.btnLock).setOnClickListener {
            feedbackTap(); state.childLock = !state.childLock; savePrefs(); render()
            toast(if (state.childLock) "Child Lock ON" else "Child Lock OFF")
        }

        findViewById<Button>(R.id.btnReset).setOnClickListener {
            feedbackTap()
            state.power = false; state.mode = "COOL"; state.tempC = 24; state.fan = "AUTO"
            state.vSwing = "P3"; state.hSwing = "CTR"; state.sixInOneIdx = 0
            state.turbo = false; state.eco = false; state.sleep = false; state.silent = false
            state.dg = false; state.iceClean = false; state.puroAir = false; state.humidityMode = false
            state.childLock = false; state.displayOn = true; state.timerOnHours = 0; state.timerOffHours = 0
            transmit("Reset")
        }
    }

    private fun checkUnlocked(): Boolean {
        if (state.childLock) { toast("Child Lock active — tap LOCK to unlock"); return false }
        return true
    }

    private fun checkPower(): Boolean {
        if (!state.power) { toast("Press POWER to turn AC on"); return false }
        return true
    }

    private fun formatTemp(c: Int): String = if (unitFahrenheit) "${((c * 9) / 5) + 32}°F" else "${c}°C"

    private fun transmit(action: String) {
        feedbackTap()
        val bytes = LloydIrEncoder.buildBytes(state)
        val pattern = LloydIrEncoder.toPulsePattern(bytes, state.codebase)
        if (hasIrBlaster) runCatching { irManager?.transmit(LloydIrEncoder.CARRIER_FREQUENCY_HZ, pattern) }
        tvHexFrame.text = "Action: $action\nProtocol: ${state.codebase} (38 kHz)\nFrame (${bytes.size}B): ${LloydIrEncoder.formatHex(bytes)}\nPulses: ${pattern.size} timings"
        tvIrLedDot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#EF4444")) }
        val ledColor = if (state.power) Color.parseColor("#10B981") else Color.parseColor("#475569")
        tvIrLedDot.postDelayed({
            tvIrLedDot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ledColor) }
        }, 200)
        savePrefs()
        render()
    }

    private fun render() {
        val dark = isDarkMode
        rootContainer.setBackgroundColor(Color.parseColor(if (dark) "#060B14" else "#E2E8F0"))

        homeGridScreen.visibility = if (showingHomeGrid) View.VISIBLE else View.GONE
        remoteScreen.visibility = if (showingHomeGrid) View.GONE else View.VISIBLE

        val topFill1 = if (dark) "#1A253A" else "#FFFFFF"
        val topFill2 = if (dark) "#0F172A" else "#F1F5F9"
        val topStroke = if (dark) "#2B3B58" else "#CBD5E1"
        val topText = if (dark) "#F8FAFC" else "#0F172A"

        // Home Grid styling
        findViewById<TextView>(R.id.tvHomeTitle).setTextColor(Color.parseColor(if (dark) "#F8FAFC" else "#0F172A"))
        findViewById<TextView>(R.id.tvHomeSubtitle).setTextColor(Color.parseColor(if (dark) "#94A3B8" else "#475569"))
        findViewById<TextView>(R.id.tvHomeFooter).setTextColor(Color.parseColor(if (dark) "#94A3B8" else "#475569"))
        findViewById<Button>(R.id.btnHomeTheme).text = if (dark) "☀️" else "🌙"
        styleKey(R.id.btnHomeTheme, topFill1, topFill2, topStroke, topText, 12)
        styleKey(R.id.btnAddAcTop, "#0EA5E9", "#0284C7", "#38BDF8", "#FFFFFF", 14)
        renderHomeGrid(dark)

        // Remote header
        findViewById<Button>(R.id.btnThemeToggle).text = if (dark) "☀️" else "🌙"
        findViewById<Button>(R.id.btnUnitToggle).text = if (unitFahrenheit) "°F" else "°C"
        btnSoundToggle.setImageResource(if (soundEnabled) R.drawable.ic_sound_on else R.drawable.ic_sound_off)
        btnSoundToggle.background = make3DKey(topFill1, topFill2, topStroke, 10)
        btnSoundToggle.setColorFilter(if (soundEnabled) Color.parseColor(if (dark) "#F8FAFC" else "#0F172A") else Color.parseColor("#64748B"))

        tvProfile.text = "${rooms.getOrElse(roomIdx) { "AC" }} • ${state.brandName.split(" ").first()}"
        tvProfile.setTextColor(Color.parseColor(if (dark) "#F8FAFC" else "#0F172A"))
        tvIrStatus.setTextColor(Color.parseColor(if (dark) "#38BDF8" else "#0284C7"))

        findViewById<Button>(R.id.btnSwitchProfile).text = "${state.profile.displayName.split(" ").take(2).joinToString(" ")} ▾"
        findViewById<Button>(R.id.btnCycleCodebase).text = state.codebase

        styleKey(R.id.btnBackToRooms, topFill1, topFill2, "#38BDF8", "#38BDF8", 10)
        styleKey(R.id.btnThemeToggle, topFill1, topFill2, topStroke, topText, 10)
        styleKey(R.id.btnUnitToggle, topFill1, topFill2, topStroke, topText, 10)
        styleKey(R.id.btnRenameRoom, topFill1, topFill2, topStroke, topText, 10)
        styleKey(R.id.btnSwitchProfile, topFill1, topFill2, topStroke, topText, 10)
        styleKey(R.id.btnCycleCodebase, if (dark) "#0C2D48" else "#0284C7", if (dark) "#081C2E" else "#0369A1", "#38BDF8", "#FFFFFF", 10)
        styleKey(R.id.btnAddAcInTab, "#0EA5E9", "#0284C7", "#38BDF8", "#FFFFFF", 8)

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
            cornerRadius = dp(24); setStroke(dp(1).toInt(), Color.parseColor(if (dark) "#24344D" else "#CBD5E1"))
        }
        tvBrandLabel.text = state.brandName.split(" ").first().uppercase(Locale.US)
        tvBrandLabel.setTextColor(Color.parseColor(if (dark) "#94A3B8" else "#475569"))
        findViewById<TextView>(R.id.tvSignatureFooter)?.setTextColor(Color.parseColor(if (dark) "#94A3B8" else "#475569"))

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

        val arcAccent = when {
            !state.power -> Color.parseColor("#64748B")
            state.mode == "HEAT" -> Color.parseColor("#F97316")
            state.eco -> Color.parseColor("#10B981")
            state.turbo -> Color.parseColor("#EF4444")
            else -> Color.parseColor("#38BDF8")
        }
                val lcdStrokeColor = if (state.power) arcAccent else Color.parseColor(if (dark) "#1E293B" else "#94A3B8")
        lcdCard.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (dark) intArrayOf(Color.parseColor("#071324"), Color.parseColor("#030A14"))
            else intArrayOf(Color.parseColor("#E6F2F8"), Color.parseColor("#D4E7F1"))
        ).apply {
            cornerRadius = dp(18)
            setStroke(dp(2).toInt(), lcdStrokeColor)
        }

        thermalArcView.active = state.power
        thermalArcView.tempC = state.tempC
        thermalArcView.accentColor = arcAccent
        thermalArcView.trackColor = Color.parseColor(if (dark) "#1E293B" else "#CBD5E1")
        thermalArcView.invalidate()

        val activeLedColor = if (state.power) Color.parseColor("#10B981") else Color.parseColor("#475569")
        tvIrLedDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL; setColor(activeLedColor)
        }
        tvIrCodeMini.text = state.codebase
        tvLcdPower.text = if (state.power) "● ON" else "○ STANDBY"
        tvLcdPower.setTextColor(if (state.power) Color.parseColor("#10B981") else Color.parseColor("#64748B"))

        val icons = mutableListOf<String>()
        if (state.turbo) icons.add("⚡")
        if (state.eco) icons.add("ECO")
        if (state.sleep) icons.add("🌙")
        if (state.wifiOn) icons.add("WiFi")
        if (state.childLock) icons.add("🔒")
        if (state.displayOn) icons.add("💡")
        tvLcdIcons.text = icons.joinToString(" ")

        tvLcdTemp.text = when {
            state.iceClean -> "CL"
            state.mode == "FAN" -> "FAN"
            state.eco -> "ECO"
            else -> formatTemp(state.tempC)
        }
        tvLcdTemp.setTextColor(if (state.power) arcAccent else Color.parseColor("#64748B"))
        tvLcdModeFan.text = "${state.mode}  •  FAN ${state.fan}"
        tvLcdModeFan.setTextColor(if (state.power) arcAccent else Color.parseColor("#64748B"))
        tvLcdSwing.text = "V:${state.vSwing}  |  H:${state.hSwing}"
        tvLcdClock.text = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())

        val kTop = if (dark) "#1D2A42" else "#FFFFFF"
        val kBot = if (dark) "#121C2E" else "#E2E8F0"
        val kStroke = if (dark) "#2C3E5C" else "#CBD5E1"
        val kText = if (dark) "#F8FAFC" else "#0F172A"

        listOf(R.id.btnQuick18 to 18, R.id.btnQuick22 to 22, R.id.btnQuick24 to 24, R.id.btnQuick26 to 26).forEach { (id, t) ->
            val selected = state.power && state.tempC == t
            styleKey(id, if (selected) "#0284C7" else kTop, if (selected) "#0369A1" else kBot, if (selected) "#38BDF8" else kStroke, if (selected) "#FFFFFF" else kText, 10)
        }

        btnPower.backgroundTintList = null
        if (state.power) {
            btnPower.text = "ON"
            btnPower.background = make3DKey("#22C55E", "#15803D", "#4ADE80", 14, "#44FFFFFF")
        } else {
            btnPower.text = "POWER"
            btnPower.background = make3DKey("#EF4444", "#B91C1C", "#F87171", 14, "#44FFFFFF")
        }

        styleKey(R.id.btnTempUp, kTop, kBot, kStroke, kText, 14)
        styleKey(R.id.btnTempDown, kTop, kBot, kStroke, kText, 14)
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

        renderSavedAcsList(dark)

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

        listOf(R.id.btnOff30m, R.id.btnOff1h, R.id.btnOff2h, R.id.btnOffCancel).forEach { styleKey(it, kTop, kBot, kStroke, kText, 10) }
        listOf(R.id.presetChill, R.id.presetBee24, R.id.presetSleep, R.id.presetDry).forEach { styleKey(it, kTop, kBot, kStroke, kText, 14) }
        styleKey(R.id.btnCurve8h, kTop, kBot, kStroke, "#38BDF8", 10)
        styleKey(R.id.btnCurve4h, kTop, kBot, kStroke, "#34D399", 10)
        styleKey(R.id.btnCurveStop, kTop, kBot, kStroke, "#F87171", 10)

        // Pair & IR: BRAND highlighted in Golden Yellow, ACTIVE MODEL in distinct Teal
        findViewById<Button>(R.id.btnSelectBrand).text = "★ Brand: ${state.brandName} ▾"
        styleKey(R.id.btnSelectBrand, "#FACC15", "#CA8A04", "#FEF08A", "#0F172A", 12)

        if (!isSweeping) {
            findViewById<TextView>(R.id.tvSweepBadge).text = "Active Model: ${LloydIrEncoder.protocolLabel(state.codebase)}"
        }
        findViewById<TextView>(R.id.tvSweepBadge).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(12)
                setColor(Color.parseColor(if (dark) "#0F766E" else "#CCFBF1"))
                setStroke(dp(2).toInt(), Color.parseColor("#2DD4BF"))
            }
            setTextColor(Color.parseColor(if (dark) "#CCFBF1" else "#115E59"))
        }

        styleKey(R.id.btnAutoSweep, if (isSweeping) "#EF4444" else "#7C3AED", if (isSweeping) "#B91C1C" else "#5B21B6", if (isSweeping) "#F87171" else "#A78BFA", "#FFFFFF", 14)
        styleKey(R.id.btnPrevProtocol, kTop, kBot, kStroke, kText, 12)
        styleKey(R.id.btnNextProtocol, kTop, kBot, kStroke, kText, 12)
        styleKey(R.id.btnLockPairedCode, "#16A34A", "#15803D", "#4ADE80", "#FFFFFF", 14)

        findViewById<TextView>(R.id.tvPairGuide).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(14)
                setColor(Color.parseColor(if (dark) "#0C2D48" else "#E0F2FE"))
                setStroke(dp(1).toInt(), Color.parseColor("#38BDF8"))
            }
            setTextColor(Color.parseColor(if (dark) "#E0F2FE" else "#0369A1"))
        }
        findViewById<TextView>(R.id.tvIrChecklist).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(14)
                setColor(Color.parseColor(if (dark) "#0F172A" else "#F8FAFC"))
                setStroke(dp(1).toInt(), Color.parseColor(if (dark) "#1E293B" else "#CBD5E1"))
            }
            setTextColor(Color.parseColor(if (dark) "#CBD5E1" else "#334155"))
        }
        tvHexFrame.background = GradientDrawable().apply {
            cornerRadius = dp(14); setColor(Color.parseColor("#020617")); setStroke(dp(1).toInt(), Color.parseColor("#1E293B"))
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
