package com.folddeck.app.ime

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import com.folddeck.app.model.FoldDeckPreferences
import com.folddeck.app.model.FoldDeckSettings
import com.folddeck.app.model.FoldableKeyboardGeometry
import com.folddeck.app.model.computeFoldableHalfScreenKeyboard
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * System-wide Foldable Android Input Method Service (IME) that turns the bottom 50%
 * of an unfolded screen into a full laptop-style keyboard + cursor trackpad deck,
 * while automatically compacting on the Cover Screen.
 */
class FoldDeckImeService : InputMethodService(), SensorEventListener {
    private lateinit var prefs: FoldDeckPreferences
    private var settings: FoldDeckSettings = FoldDeckSettings()
    private var sensorManager: SensorManager? = null
    private var hingeSensor: Sensor? = null

    @Volatile
    private var lastHingeAngleDeg: Float? = null

    private var rootContainer: LinearLayout? = null
    private var isShifted = false
    private var isCapsLocked = false
    private var isSymbols = false
    private var lastShiftTapMs = 0L
    private var sessionHalfScreenOverride: Boolean? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private var repeatBackspaceRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        prefs = FoldDeckPreferences(this)
        settings = prefs.load()
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        hingeSensor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            sensorManager?.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)
        } else {
            null
        }
    }

    override fun onEvaluateFullscreenMode(): Boolean {
        // Never cover the top half of the screen; keep the active app visible above the fold.
        return false
    }

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#090B10"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        rootContainer = root
        rebuildKeyboardUi()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        settings = prefs.load()
        hingeSensor?.let { sensor ->
            sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        rebuildKeyboardUi()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        stopBackspaceRepeat()
        sensorManager?.unregisterListener(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        rebuildKeyboardUi()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopBackspaceRepeat()
        sensorManager?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && event.sensor.type == Sensor.TYPE_HINGE_ANGLE) {
            val deg = event.values.firstOrNull() ?: return
            val prev = lastHingeAngleDeg
            lastHingeAngleDeg = deg.coerceIn(0f, 180f)
            if (prev == null || abs(deg - prev) >= 18f) {
                mainHandler.post { rebuildKeyboardUi() }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun currentGeometry(): FoldableKeyboardGeometry {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val bounds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wm.maximumWindowMetrics.bounds
        } else {
            val dm = resources.displayMetrics
            android.graphics.Rect(0, 0, dm.widthPixels, dm.heightPixels)
        }
        val density = resources.displayMetrics.density
        val halfEnabled = sessionHalfScreenOverride ?: settings.halfScreenWhenUnfolded
        return computeFoldableHalfScreenKeyboard(
            displayWidthPx = bounds.width(),
            displayHeightPx = bounds.height(),
            density = density,
            hingeAngleDeg = lastHingeAngleDeg,
            halfScreenWhenUnfolded = halfEnabled
        )
    }

    private fun rebuildKeyboardUi() {
        val root = rootContainer ?: return
        val geom = currentGeometry()
        root.removeAllViews()

        val targetHeight = geom.keyboardHeightPx
        root.layoutParams = (root.layoutParams ?: ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            targetHeight
        )).apply {
            width = ViewGroup.LayoutParams.MATCH_PARENT
            height = targetHeight
        }
        root.setPadding(dp(6), dp(6), dp(6), dp(8))

        // Top glowing crease divider bar
        val divider = View(this).apply {
            setBackgroundColor(if (geom.isHalfScreenActive) Color.parseColor("#D6B47B") else Color.parseColor("#283142"))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)).apply {
                bottomMargin = dp(5)
            }
        }
        root.addView(divider)

        // Row 0: Laptop Utility / Function Bar
        root.addView(buildUtilityRow(geom))

        if (geom.isHalfScreenActive) {
            // Dedicated Numbers Row in 50% Half-Screen Laptop Mode
            val numKeys = if (isSymbols) {
                listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")", "_", "+")
            } else {
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "-", "=")
            }
            root.addView(buildKeyRow(numKeys, weight = 0.88f, isAccentRow = false))
        }

        // Alpha / Symbol rows
        val row1 = if (isSymbols) {
            listOf("~", "`", "|", "\\", "{", "}", "[", "]", "<", ">")
        } else {
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
        }
        val row2 = if (isSymbols) {
            listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")")
        } else {
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
        }
        val row3 = if (isSymbols) {
            listOf("-", "_", "=", "+", ";", ":", "'", "\"", "?")
        } else {
            listOf("z", "x", "c", "v", "b", "n", "m")
        }

        root.addView(buildKeyRow(row1, weight = 1.0f))
        root.addView(buildKeyRow(row2, weight = 1.0f, sideInsetDp = if (!isSymbols) 12 else 0))
        root.addView(buildShiftRow(row3, weight = 1.0f))
        root.addView(buildSpaceRow(weight = 1.05f))

        // Lower Laptop Cursor Trackpad Deck (visible in 50% Half-Screen Mode)
        if (geom.isHalfScreenActive && settings.showTrackpadDeck) {
            root.addView(buildTrackpadDeck())
        }

        root.requestLayout()
    }

    private fun buildUtilityRow(geom: FoldableKeyboardGeometry): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                0.76f
            ).apply {
                bottomMargin = dp(4)
            }
        }

        fun addUtil(label: String, weight: Float = 1f, highlight: Boolean = false, onTap: () -> Unit) {
            row.addView(makeKeyView(
                label = label,
                weight = weight,
                bgHex = if (highlight) "#223047" else "#121620",
                strokeHex = if (highlight) "#22E5FF" else "#263042",
                textHex = if (highlight) "#22E5FF" else "#D6B47B",
                textSp = 12f,
                onTap = onTap
            ))
        }

        addUtil("ESC", 0.9f) { sendKeyCode(KeyEvent.KEYCODE_ESCAPE) }
        addUtil("TAB", 0.9f) { sendKeyCode(KeyEvent.KEYCODE_TAB) }
        addUtil("←", 0.85f) { sendKeyCode(KeyEvent.KEYCODE_DPAD_LEFT) }
        addUtil("↓", 0.85f) { sendKeyCode(KeyEvent.KEYCODE_DPAD_DOWN) }
        addUtil("↑", 0.85f) { sendKeyCode(KeyEvent.KEYCODE_DPAD_UP) }
        addUtil("→", 0.85f) { sendKeyCode(KeyEvent.KEYCODE_DPAD_RIGHT) }

        val modeLabel = if (geom.isHalfScreenActive) "50% DECK" else "COMPACT"
        addUtil(modeLabel, 1.5f, highlight = geom.isHalfScreenActive) {
            sessionHalfScreenOverride = !geom.isHalfScreenActive
            rebuildKeyboardUi()
        }
        addUtil("HIDE", 0.95f) { requestHideSelf(0) }
        return row
    }

    private fun buildKeyRow(
        keys: List<String>,
        weight: Float,
        sideInsetDp: Int = 0,
        isAccentRow: Boolean = false
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                weight
            ).apply {
                bottomMargin = dp(4)
                if (sideInsetDp > 0) {
                    leftMargin = dp(sideInsetDp)
                    rightMargin = dp(sideInsetDp)
                }
            }
        }
        val bgHex = if (isAccentRow) "#151A25" else "#171C27"
        for (raw in keys) {
            val out = if (!isSymbols && (isShifted || isCapsLocked)) raw.uppercase() else raw
            row.addView(makeKeyView(label = out, weight = 1f, bgHex = bgHex) {
                currentInputConnection?.commitText(out, 1)
                if (isShifted && !isCapsLocked) {
                    isShifted = false
                    rebuildKeyboardUi()
                }
            })
        }
        return row
    }

    private fun buildShiftRow(keys: List<String>, weight: Float): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                weight
            ).apply {
                bottomMargin = dp(4)
            }
        }

        val shiftLabel = when {
            isCapsLocked -> "CAPS"
            isShifted -> "SHIFT"
            else -> "shift"
        }
        val shiftActive = isShifted || isCapsLocked
        row.addView(makeKeyView(
            label = shiftLabel,
            weight = 1.45f,
            bgHex = if (shiftActive) "#263348" else "#121620",
            strokeHex = if (shiftActive) "#D6B47B" else "#283142",
            textHex = if (shiftActive) "#D6B47B" else "#E2E8F0",
            textSp = 12f
        ) {
            val now = System.currentTimeMillis()
            if (now - lastShiftTapMs < 350L) {
                isCapsLocked = !isCapsLocked
                isShifted = isCapsLocked
            } else {
                if (isCapsLocked) {
                    isCapsLocked = false
                    isShifted = false
                } else {
                    isShifted = !isShifted
                }
            }
            lastShiftTapMs = now
            rebuildKeyboardUi()
        })

        for (raw in keys) {
            val out = if (!isSymbols && (isShifted || isCapsLocked)) raw.uppercase() else raw
            row.addView(makeKeyView(label = out, weight = 1f) {
                currentInputConnection?.commitText(out, 1)
                if (isShifted && !isCapsLocked) {
                    isShifted = false
                    rebuildKeyboardUi()
                }
            })
        }

        // Backspace with hold-to-repeat
        val delKey = makeKeyView(
            label = "⌫",
            weight = 1.45f,
            bgHex = "#1E161B",
            strokeHex = "#442834",
            textHex = "#FCA5A5",
            textSp = 17f,
            onTap = {}
        )
        delKey.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    hapticClick(v)
                    v.alpha = 0.72f
                    deleteOneChar()
                    startBackspaceRepeat()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.alpha = 1f
                    stopBackspaceRepeat()
                    true
                }
                else -> false
            }
        }
        row.addView(delKey)
        return row
    }

    private fun buildSpaceRow(weight: Float): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                weight
            ).apply {
                bottomMargin = dp(5)
            }
        }

        row.addView(makeKeyView(
            label = if (isSymbols) "ABC" else "?123",
            weight = 1.4f,
            bgHex = "#121620",
            textHex = "#D6B47B",
            textSp = 13f
        ) {
            isSymbols = !isSymbols
            rebuildKeyboardUi()
        })
        row.addView(makeKeyView(label = ",", weight = 0.85f) {
            currentInputConnection?.commitText(",", 1)
        })
        row.addView(makeKeyView(
            label = "FOLDDECK SPACE",
            weight = 4.5f,
            bgHex = "#171D29",
            strokeHex = "#344156",
            textHex = "#94A3B8",
            textSp = 11f
        ) {
            currentInputConnection?.commitText(" ", 1)
        })
        row.addView(makeKeyView(label = ".", weight = 0.85f) {
            currentInputConnection?.commitText(".", 1)
        })
        row.addView(makeKeyView(
            label = "ENTER",
            weight = 1.7f,
            bgHex = "#243447",
            strokeHex = "#22E5FF",
            textHex = "#22E5FF",
            textSp = 12f
        ) {
            sendKeyCode(KeyEvent.KEYCODE_ENTER)
        })
        return row
    }

    private fun buildTrackpadDeck(): View {
        val bg = GradientDrawable().apply {
            setColor(Color.parseColor("#0E121B"))
            cornerRadius = dp(12).toFloat()
            setStroke(dp(1), Color.parseColor("#2A3447"))
        }
        val pad = TextView(this).apply {
            text = "SWIPE TRACKPAD TO MOVE CURSOR"
            setTextColor(Color.parseColor("#64748B"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = bg
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1.55f
            ).apply {
                topMargin = dp(2)
                leftMargin = dp(2)
                rightMargin = dp(2)
            }
        }

        val stepPx = dp(20).toFloat()
        var accX = 0f
        var accY = 0f
        var lastX = 0f
        var lastY = 0f

        pad.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastX = event.x
                    lastY = event.y
                    accX = 0f
                    accY = 0f
                    v.alpha = 0.86f
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    accX += event.x - lastX
                    accY += event.y - lastY
                    lastX = event.x
                    lastY = event.y
                    while (accX >= stepPx) {
                        sendKeyCode(KeyEvent.KEYCODE_DPAD_RIGHT)
                        accX -= stepPx
                    }
                    while (accX <= -stepPx) {
                        sendKeyCode(KeyEvent.KEYCODE_DPAD_LEFT)
                        accX += stepPx
                    }
                    while (accY >= stepPx) {
                        sendKeyCode(KeyEvent.KEYCODE_DPAD_DOWN)
                        accY -= stepPx
                    }
                    while (accY <= -stepPx) {
                        sendKeyCode(KeyEvent.KEYCODE_DPAD_UP)
                        accY += stepPx
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.alpha = 1f
                    true
                }
                else -> false
            }
        }
        return pad
    }

    private fun makeKeyView(
        label: String,
        weight: Float,
        bgHex: String = "#171C27",
        strokeHex: String = "#2A3345",
        textHex: String = "#F1F5F9",
        textSp: Float = 16f,
        onTap: () -> Unit
    ): TextView {
        val bg = GradientDrawable().apply {
            setColor(Color.parseColor(bgHex))
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1), Color.parseColor(strokeHex))
        }
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(textHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = bg
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.MATCH_PARENT,
                weight
            ).apply {
                leftMargin = dp(2)
                rightMargin = dp(2)
            }
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.alpha = 0.70f
                        hapticClick(v)
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        v.alpha = 1f
                        onTap()
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        v.alpha = 1f
                        true
                    }
                    else -> false
                }
            }
        }
    }

    private fun deleteOneChar() {
        currentInputConnection?.deleteSurroundingText(1, 0)
    }

    private fun sendKeyCode(code: Int) {
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun startBackspaceRepeat() {
        stopBackspaceRepeat()
        val r = object : Runnable {
            override fun run() {
                deleteOneChar()
                mainHandler.postDelayed(this, 65L)
            }
        }
        repeatBackspaceRunnable = r
        mainHandler.postDelayed(r, 380L)
    }

    private fun stopBackspaceRepeat() {
        repeatBackspaceRunnable?.let { mainHandler.removeCallbacks(it) }
        repeatBackspaceRunnable = null
    }

    private fun hapticClick(view: View) {
        if (settings.hapticFeedback) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).roundToInt()
    }
}
