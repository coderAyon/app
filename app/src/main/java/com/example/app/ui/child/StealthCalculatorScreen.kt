package com.example.app.ui.child

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import java.text.DecimalFormat
import kotlin.math.abs

/**
 * Functional calculator decoy shown when stealth disguise mode is enabled.
 * Entering the 4-digit Parent PIN and pressing '=' unlocks ShieldGuard without exposing
 * any parental-control UI or hints on failure. In personal use, holding '=' asks for a fingerprint instead.
 */
@Composable
fun StealthCalculatorScreen(
    onVerifyParentPin: (String) -> Boolean,
    onLongPressEquals: (() -> Unit)? = null,
    onPinBruteForceAttempt: () -> Unit = {}
) {
    // This screen is dark, the rest of the app is light.
    val activity = LocalActivity.current
    val view = LocalView.current
    DisposableEffect(activity) {
        val bars = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            bars?.isAppearanceLightStatusBars = true
            bars?.isAppearanceLightNavigationBars = true
        }
    }
    var display by remember { mutableStateOf("0") }
    var rawPinDigits by remember { mutableStateOf("") }
    var expressionLine by remember { mutableStateOf("") }
    var storedOperand by remember { mutableStateOf<Double?>(null) }
    var pendingOp by remember { mutableStateOf<String?>(null) }
    var resetOnNextDigit by remember { mutableStateOf(false) }
    var failedPinAttempts by remember { mutableStateOf(0) }
    var pinLockedUntilElapsedMs by remember { mutableStateOf(0L) }

    fun formatResult(value: Double): String {
        if (!value.isFinite()) return "Error"
        val roundedLong = value.toLong()
        if (abs(value - roundedLong.toDouble()) < 1e-9 && abs(value) < 1e12) {
            return roundedLong.toString()
        }
        return DecimalFormat("#.########").format(value)
    }

    fun evaluate(left: Double, right: Double, op: String): Double? {
        return when (op) {
            "+" -> left + right
            "−" -> left - right
            "×" -> left * right
            "÷" -> if (right == 0.0) null else left / right
            else -> right
        }
    }

    fun onDigit(digit: String) {
        if (display == "Error" || resetOnNextDigit) {
            display = digit
            rawPinDigits = if (pendingOp == null && storedOperand == null) digit else ""
            resetOnNextDigit = false
            return
        }
        if (pendingOp == null && storedOperand == null && !display.contains('.') && !display.startsWith('-')) {
            rawPinDigits = if (rawPinDigits.length < 12) rawPinDigits + digit else rawPinDigits
        } else {
            rawPinDigits = ""
        }
        if (display == "0") {
            display = digit
        } else if (display.length < 12) {
            display += digit
        }
    }

    fun onDecimal() {
        rawPinDigits = ""
        if (display == "Error" || resetOnNextDigit) {
            display = "0."
            resetOnNextDigit = false
            return
        }
        if (!display.contains('.')) {
            display += "."
        }
    }

    fun onOperator(op: String) {
        rawPinDigits = ""
        val current = display.toDoubleOrNull() ?: return
        val prev = storedOperand
        val prevOp = pendingOp
        if (prev != null && prevOp != null && !resetOnNextDigit) {
            val computed = evaluate(prev, current, prevOp)
            if (computed == null) {
                display = "Error"
                storedOperand = null
                pendingOp = null
                expressionLine = ""
                resetOnNextDigit = true
                return
            }
            storedOperand = computed
            display = formatResult(computed)
        } else {
            storedOperand = current
        }
        pendingOp = op
        expressionLine = "${formatResult(storedOperand ?: current)} $op"
        resetOnNextDigit = true
    }

    fun onEquals() {
        val candidate = rawPinDigits
        rawPinDigits = ""
        if (pendingOp == null &&
            storedOperand == null &&
            candidate.length == 4 &&
            candidate.all { it in '0'..'9' }
        ) {
            val nowElapsed = android.os.SystemClock.elapsedRealtime()
            if (nowElapsed >= pinLockedUntilElapsedMs) {
                if (onVerifyParentPin(candidate)) {
                    failedPinAttempts = 0
                    pinLockedUntilElapsedMs = 0L
                    return
                }
                failedPinAttempts++
                if (failedPinAttempts >= 5) {
                    pinLockedUntilElapsedMs = nowElapsed + 30_000L
                    failedPinAttempts = 0
                    onPinBruteForceAttempt()
                }
            }
            display = "0"
            resetOnNextDigit = true
            return
        }
        val left = storedOperand ?: return
        val op = pendingOp ?: return
        val right = display.toDoubleOrNull() ?: return
        val result = evaluate(left, right, op)
        if (result == null) {
            display = "Error"
        } else {
            expressionLine = "${formatResult(left)} $op ${formatResult(right)} ="
            display = formatResult(result)
        }
        storedOperand = null
        pendingOp = null
        resetOnNextDigit = true
    }

    fun onClearAll() {
        display = "0"
        rawPinDigits = ""
        expressionLine = ""
        storedOperand = null
        pendingOp = null
        resetOnNextDigit = false
    }

    fun onBackspace() {
        if (display == "Error" || resetOnNextDigit) {
            display = "0"
            rawPinDigits = ""
            resetOnNextDigit = false
            return
        }
        if (rawPinDigits.isNotEmpty()) {
            rawPinDigits = rawPinDigits.dropLast(1)
        }
        display = if (display.length <= 1 || (display.length == 2 && display.startsWith("-"))) {
            "0"
        } else {
            display.dropLast(1)
        }
    }

    fun onPercent() {
        rawPinDigits = ""
        val current = display.toDoubleOrNull() ?: return
        display = formatResult(current / 100.0)
        resetOnNextDigit = true
    }

    fun onToggleSign() {
        rawPinDigits = ""
        if (display == "0" || display == "Error") return
        display = if (display.startsWith("-")) display.drop(1) else "-$display"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B1120))
            .safeDrawingPadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxSize()
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.Bottom
        ) {
            Text(
                text = "Calculator",
                style = MaterialTheme.typography.titleMedium,
                color = Color(0xFF94A3B8)
            )

            Spacer(modifier = Modifier.weight(1f, fill = true))

            Text(
                text = expressionLine,
                color = Color(0xFF64748B),
                fontSize = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = display,
                color = Color(0xFFF8FAFC),
                fontSize = if (display.length > 9) 40.sp else 56.sp,
                fontWeight = FontWeight.Light,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
            )

            val rows = listOf(
                listOf("AC", "⌫", "%", "÷"),
                listOf("7", "8", "9", "×"),
                listOf("4", "5", "6", "−"),
                listOf("1", "2", "3", "+"),
                listOf("±", "0", ".", "=")
            )

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                rows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        row.forEach { label ->
                            val bg = when (label) {
                                "=" -> Color(0xFF10B981)
                                "÷", "×", "−", "+" -> Color(0xFF4F46E5)
                                "AC", "⌫", "%" -> Color(0xFF334155)
                                else -> Color(0xFF1E293B)
                            }
                            val fg = when (label) {
                                "AC", "⌫", "%" -> Color(0xFFE2E8F0)
                                else -> Color.White
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1.08f)
                                    .clip(CircleShape)
                                    .background(bg)
                                    .combinedClickable(
                                        onLongClick = onLongPressEquals.takeIf { label == "=" }
                                    ) {
                                        when (label) {
                                            "AC" -> onClearAll()
                                            "⌫" -> onBackspace()
                                            "%" -> onPercent()
                                            "±" -> onToggleSign()
                                            "." -> onDecimal()
                                            "=" -> onEquals()
                                            "÷", "×", "−", "+" -> onOperator(label)
                                            else -> onDigit(label)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = fg,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
