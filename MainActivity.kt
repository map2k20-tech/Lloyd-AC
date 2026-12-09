package com.lloyd.universalremote

import android.content.Context
import android.hardware.ConsumerIrManager
import android.os.Bundle
import android.widget.Button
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

    private lateinit var tvIrStatus: TextView
    private lateinit var tvProfile: TextView
    private lateinit var tvLcdPower: TextView
    private lateinit var tvLcdTemp: TextView
    private lateinit var tvLcdMode: TextView
    private lateinit var tvLcdDetails: TextView
    private lateinit var tvHexFrame: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        irManager = getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
        hasIrBlaster = irManager?.hasIrEmitter() == true

        tvIrStatus = findViewById(R.id.tvIrStatus)
        tvProfile = findViewById(R.id.tvProfile)
        tvLcdPower = findViewById(R.id.tvLcdPower)
        tvLcdTemp = findViewById(R.id.tvLcdTemp)
        tvLcdMode = findViewById(R.id.tvLcdMode)
        tvLcdDetails = findViewById(R.id.tvLcdDetails)
        tvHexFrame = findViewById(R.id.tvHexFrame)

        tvIrStatus.text = if (hasIrBlaster) {
            "IR Blaster Ready (38 kHz)"
        } else {
            "No Built-in IR Blaster Detected (Preview Mode)"
        }

        bindButtons()
        render()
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
        val bytes = LloydIrEncoder.buildBytes(state)
        val pattern = LloydIrEncoder.toPulsePattern(bytes)
        if (hasIrBlaster) {
            try {
                irManager?.transmit(LloydIrEncoder.CARRIER_FREQUENCY_HZ, pattern)
            } catch (e: Exception) {
                toast("IR transmit error: ${e.message}")
            }
        }
        tvHexFrame.text = "$action → ${LloydIrEncoder.formatHex(bytes)}"
        render()
    }

    private fun render() {
        tvProfile.text = "${state.profile.displayName} • IR: ${state.codebase}"
        tvLcdPower.text = if (state.power) "ON" else "STANDBY"
        tvLcdTemp.text = if (state.mode == "FAN") "--" else "${state.tempC}°C"
        tvLcdMode.text = "MODE: ${state.mode}  |  FAN: ${state.fan}"
        val extras = listOfNotNull(
            if (state.sixInOneIdx > 0) sixInOneLabels[state.sixInOneIdx] else null,
            if (state.turbo) "TURBO" else null,
            if (state.eco) "ECO" else null,
            if (state.sleep) "SLEEP" else null,
            if (state.dg) "DG" else null,
            if (state.iceClean) "ICE-CLEAN" else null,
            if (state.puroAir) "PURO" else null,
            if (state.childLock) "LOCKED" else null,
            if (state.timerOnHours > 0) "TMR-ON:${state.timerOnHours}h" else null,
            if (state.timerOffHours > 0) "TMR-OFF:${state.timerOffHours}h" else null
        ).joinToString(" • ")
        tvLcdDetails.text = "V:${state.vSwing} H:${state.hSwing}" + if (extras.isNotEmpty()) " | $extras" else ""
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
