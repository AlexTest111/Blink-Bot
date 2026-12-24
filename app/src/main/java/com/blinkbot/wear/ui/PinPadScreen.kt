package com.blinkbot.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text

@Composable
fun PinPadScreen(
    accent: Color,
    onSuccess: () -> Unit,
    onCancel: () -> Unit,
    checkPin: (String) -> Boolean,
) {
    var entered by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Parent PIN", color = accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = "•".repeat(entered.length).padEnd(4, '○'),
                color = if (error) Color(0xFFFF7A6E) else Color.White,
                fontSize = 22.sp,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            val keys = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("←", "0", "OK"),
            )
            keys.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 3.dp)) {
                    row.forEach { key ->
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .background(Color(0xFF1A1A1A), CircleShape)
                                .clickable {
                                    when (key) {
                                        "←" -> {
                                            entered = entered.dropLast(1)
                                            error = false
                                        }
                                        "OK" -> {
                                            if (checkPin(entered)) onSuccess() else {
                                                error = true
                                                entered = ""
                                            }
                                        }
                                        else -> if (entered.length < 4) {
                                            entered += key
                                            error = false
                                            if (entered.length == 4) {
                                                if (checkPin(entered)) onSuccess() else {
                                                    error = true
                                                    entered = ""
                                                }
                                            }
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(key, color = Color.White, fontSize = 16.sp)
                        }
                    }
                }
            }
            Text(
                "Cancel",
                color = accent,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .clickable(onClick = onCancel),
            )
        }
    }
}
