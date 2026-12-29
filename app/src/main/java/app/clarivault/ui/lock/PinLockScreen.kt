package app.clarivault.ui.lock

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun PinLockScreen(
    onUnlock: (String) -> Boolean
) {
    val colors = MaterialTheme.colorScheme
    var entry by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(horizontal = 32.dp, vertical = 56.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outline),
                modifier = Modifier.size(54.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, tint = colors.primary)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Clarivault", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(
                text = error ?: "Enter your 4-digit PIN to unlock",
                style = MaterialTheme.typography.bodyMedium,
                color = if (error != null) colors.error else colors.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            PinDots(filledCount = entry.length)
        }

        NumericKeypad(
            onKey = { key ->
                error = null
                if (key == "⌫") {
                    if (entry.isNotEmpty()) entry = entry.dropLast(1)
                } else if (entry.length < 4) {
                    entry += key
                    if (entry.length == 4) {
                        val ok = onUnlock(entry)
                        if (!ok) {
                            error = "Wrong PIN — try again"
                            entry = ""
                        }
                    }
                }
            }
        )
    }
}

@Composable
fun PinSetupDialog(
    onDismiss: () -> Unit,
    onPinConfirmed: (String) -> Unit
) {
    var firstPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var confirming by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val activeValue = if (confirming) confirmPin else firstPin

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text(if (confirming) "Confirm 4-digit PIN" else "Set 4-digit PIN") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = error ?: "Used to unlock Clarivault on launch.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                PinDots(filledCount = activeValue.length)
                Spacer(Modifier.height(18.dp))
                NumericKeypad(
                    onKey = { key ->
                        error = null
                        if (!confirming) {
                            if (key == "⌫") firstPin = firstPin.dropLast(1)
                            else if (firstPin.length < 4) firstPin += key
                            if (firstPin.length == 4) confirming = true
                        } else {
                            if (key == "⌫") confirmPin = confirmPin.dropLast(1)
                            else if (confirmPin.length < 4) confirmPin += key
                            if (confirmPin.length == 4) {
                                if (confirmPin == firstPin) {
                                    onPinConfirmed(firstPin)
                                } else {
                                    error = "PINs didn't match — try again."
                                    firstPin = ""
                                    confirmPin = ""
                                    confirming = false
                                }
                            }
                        }
                    }
                )
            }
        }
    )
}

@Composable
private fun PinDots(filledCount: Int) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(4) { i ->
            val filled = i < filledCount
            Box(
                Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(if (filled) colors.primary else colors.background)
                    .border(1.5.dp, if (filled) colors.primary else colors.onSurfaceVariant, CircleShape)
            )
        }
    }
}

@Composable
private fun NumericKeypad(onKey: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("", "0", "⌫")
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { key ->
                    if (key.isEmpty()) {
                        Spacer(Modifier.size(width = 68.dp, height = 52.dp))
                    } else {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.outline),
                            modifier = Modifier
                                .size(width = 68.dp, height = 52.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onKey(key) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(key, fontSize = 19.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }
}
