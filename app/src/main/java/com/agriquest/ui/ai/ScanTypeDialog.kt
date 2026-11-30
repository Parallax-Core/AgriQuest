package com.agriquest.ui.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.agriquest.domain.model.ScanType
import com.agriquest.ui.components.PixelChip
import com.agriquest.ui.components.PixelGreen
import com.agriquest.ui.components.PixelPaleGreen
import com.agriquest.ui.components.PixelTan
import com.agriquest.ui.theme.AppCardBorder
import com.agriquest.ui.theme.AppTextColor

/**
 * "What are you scanning?" shown before the camera or gallery opens. Types without a trained model
 * are shown as "Coming soon" and can't be chosen.
 */
@Composable
fun ScanTypeDialog(initial: ScanType, onChoose: (ScanType) -> Unit, onDismiss: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf(if (initial.modelReady) initial.key else ScanType.TOMATO_LEAF.key) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("What are you scanning?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ScanType.entries.forEach { type ->
                    val chosen = type.key == selected
                    Surface(
                        onClick = { if (type.modelReady) selected = type.key },
                        enabled = type.modelReady,
                        shape = RoundedCornerShape(4.dp),
                        color = if (chosen) PixelPaleGreen else PixelTan,
                        border = BorderStroke(if (chosen) 2.dp else 1.dp, if (chosen) PixelGreen else AppCardBorder)
                    ) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(type.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                                color = if (type.modelReady) AppTextColor else AppTextColor.copy(alpha = 0.5f))
                            if (!type.modelReady) PixelChip("Coming soon", color = Color(0xFFEDE7D4))
                            else if (chosen) PixelChip("Selected")
                        }
                    }
                }
                Text("Only the tomato leaf AI is trained so far. The others will open when their models are ready.",
                    style = MaterialTheme.typography.labelSmall, color = AppTextColor)
            }
        },
        confirmButton = { TextButton({ onChoose(ScanType.fromKey(selected)) }) { Text("Continue") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } }
    )
}
