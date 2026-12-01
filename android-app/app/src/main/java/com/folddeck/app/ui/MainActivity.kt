package com.folddeck.app.ui

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folddeck.app.model.FoldDeckPreferences
import com.folddeck.app.model.FoldDeckSettings
import com.folddeck.app.model.computeFoldableHalfScreenKeyboard
import kotlin.math.roundToInt

private val BgObsidian = Color(0xFF090B10)
private val BgPanel = Color(0xFF121620)
private val BorderHairline = Color(0xFF283142)
private val AccentGold = Color(0xFFD6B47B)
private val AccentCyan = Color(0xFF22E5FF)
private val InkPrimary = Color(0xFFF3F6FA)
private val InkMuted = Color(0xFF9AA5B8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = FoldDeckPreferences(this)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = BgObsidian,
                    surface = BgPanel,
                    primary = AccentGold
                )
            ) {
                FoldDeckSetupScreen(prefs = prefs)
            }
        }
    }
}

@Composable
private fun FoldDeckSetupScreen(prefs: FoldDeckPreferences) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val density = LocalDensity.current

    var settings by remember { mutableStateOf(prefs.load()) }
    var hingeDeg by remember { mutableStateOf<Float?>(null) }
    var sandboxText by remember { mutableStateOf("") }

    DisposableEffect(context) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val hingeSensor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            sm?.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)
        } else {
            null
        }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                hingeDeg = event.values.firstOrNull()?.coerceIn(0f, 180f)
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        hingeSensor?.let { sm?.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        onDispose { sm?.unregisterListener(listener) }
    }

    val widthPx = with(density) { config.screenWidthDp.dp.roundToPx() }
    val heightPx = with(density) { config.screenHeightDp.dp.roundToPx() }
    val geom = computeFoldableHalfScreenKeyboard(
        displayWidthPx = widthPx,
        displayHeightPx = heightPx,
        density = density.density,
        hingeAngleDeg = hingeDeg,
        halfScreenWhenUnfolded = settings.halfScreenWhenUnfolded
    )

    fun updateSettings(next: FoldDeckSettings) {
        settings = next
        prefs.save(next)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "FoldDeck",
            color = InkPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "Turns the bottom 50% of your unfolded foldable display into a full laptop-style keyboard + cursor trackpad across every app.",
            color = InkMuted,
            fontSize = 13.sp
        )

        // Live Fold Posture Diagnostic Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(BgPanel, RoundedCornerShape(14.dp))
                .border(1.dp, BorderHairline, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val modeTitle = when {
                geom.isFlexLaptopMode && geom.isHalfScreenActive -> "FLEX LAPTOP MODE · 50% KEYBOARD ACTIVE"
                geom.isHalfScreenActive -> "UNFOLDED INNER DISPLAY · 50% KEYBOARD ACTIVE"
                else -> "COVER / COMPACT MODE · 34% KEYBOARD"
            }
            Text(modeTitle, color = if (geom.isHalfScreenActive) AccentCyan else AccentGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(
                text = "Hinge: ${geom.hingeAngleDeg.roundToInt()}° · Screen: ${widthPx}×${heightPx}px · Keyboard Deck: ${geom.keyboardHeightPx}px",
                color = InkMuted,
                fontSize = 12.sp
            )
        }

        // 2-Step Activation Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentGold, contentColor = Color.Black),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("1. Enable FoldDeck", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }

            OutlinedButton(
                onClick = {
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.showInputMethodPicker()
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("2. Select Keyboard", color = InkPrimary, fontSize = 13.sp)
            }
        }

        // Settings Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(BgPanel, RoundedCornerShape(14.dp))
                .border(1.dp, BorderHairline, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SettingSwitchRow(
                title = "Auto Half-Screen (50%) When Unfolded",
                checked = settings.halfScreenWhenUnfolded,
                onCheckedChange = { updateSettings(settings.copy(halfScreenWhenUnfolded = it)) }
            )
            SettingSwitchRow(
                title = "Lower Cursor Trackpad Deck",
                checked = settings.showTrackpadDeck,
                onCheckedChange = { updateSettings(settings.copy(showTrackpadDeck = it)) }
            )
            SettingSwitchRow(
                title = "Tactile Haptic Key Clicks",
                checked = settings.hapticFeedback,
                onCheckedChange = { updateSettings(settings.copy(hapticFeedback = it)) }
            )
        }

        // Live Typing Test Sandbox
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(BgPanel, RoundedCornerShape(14.dp))
                .border(1.dp, BorderHairline, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Live Half-Screen Typing Sandbox", color = AccentGold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                value = sandboxText,
                onValueChange = { sandboxText = it },
                placeholder = { Text("Tap here while unfolded to test FoldDeck...", color = InkMuted) },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccentCyan,
                    unfocusedBorderColor = BorderHairline,
                    focusedTextColor = InkPrimary,
                    unfocusedTextColor = InkPrimary
                )
            )
        }

        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = InkPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = AccentGold)
        )
    }
}
