package com.blinkbot.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import com.blinkbot.wear.settings.WatchStatus

private val Pill = RoundedCornerShape(percent = 50)

@Composable
fun ParentStatusScreen(
    status: WatchStatus,
    accent: Color,
    onExitKiosk: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 22.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Blink Bot", color = accent, fontSize = 20.sp)
        Text(
            "Battery ${status.batteryPercent}%",
            color = Color.White,
            fontSize = 15.sp,
            modifier = Modifier.padding(top = 3.dp),
        )
        Text(
            status.settingsUrl,
            color = Color.White,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            status.bluetoothSpeaker,
            color = Color.White,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 1.dp),
        )
        Text(
            "${status.faceState} · ${status.wakeEngine}",
            color = Color.White,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 1.dp),
        )
        Text(
            "Exit kiosk",
            color = Color.Black,
            fontSize = 14.sp,
            modifier = Modifier
                .padding(top = 8.dp)
                .clip(Pill)
                .background(accent)
                .clickable(onClick = onExitKiosk)
                .padding(horizontal = 14.dp, vertical = 6.dp),
        )
        Text(
            "Back to eyes",
            color = accent,
            fontSize = 14.sp,
            modifier = Modifier
                .padding(top = 5.dp)
                .clip(Pill)
                .border(1.dp, accent, Pill)
                .clickable(onClick = onClose)
                .padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}
