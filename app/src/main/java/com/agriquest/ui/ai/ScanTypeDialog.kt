package com.agriquest.ui.ai

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agriquest.R
import com.agriquest.domain.model.ScanType
import com.agriquest.ui.components.PixelChip
import com.agriquest.ui.components.PixelGreen
import com.agriquest.ui.components.PixelHeading
import com.agriquest.ui.components.PixelPanel
import com.agriquest.ui.components.PixelPaleGreen
import com.agriquest.ui.components.PixelTan
import com.agriquest.ui.sound.GameSound
import com.agriquest.ui.sound.GameSounds
import com.agriquest.ui.theme.AppCardBorder
import com.agriquest.ui.theme.AppTextColor
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Clip art for each scan type, cut from the plant stage art (scripts/make-scan-icons.py). */
private fun ScanType.icon(): Int = when (this) {
    ScanType.TOMATO_LEAF -> R.drawable.scan_tomato_leaf
    ScanType.TOMATO_FRUIT -> R.drawable.scan_tomato_fruit
    ScanType.EGGPLANT_LEAF -> R.drawable.scan_eggplant_leaf
    ScanType.EGGPLANT_FRUIT -> R.drawable.scan_eggplant_fruit
}

/** Splatter colour, taken from the clip art. */
private fun ScanType.splatColor(): Color = when (this) {
    ScanType.TOMATO_FRUIT -> Color(0xFFE0402B)
    ScanType.EGGPLANT_FRUIT -> Color(0xFF5B2A86)
    else -> Color(0xFF5DA83A)
}

/**
 * "What are you scanning?" as a 2x2 grid of pulsing clip art. Tapping a ready category makes it
 * spin and grow, then splatter, and only then [onChoose] runs (which opens the camera or gallery).
 * Categories without a trained AI model are locked ("Coming soon") and shake when tapped.
 */
@Composable
fun ScanTypeDialog(initial: ScanType, onChoose: (ScanType) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf<ScanType?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val spin = remember { Animatable(0f) }
    val grow = remember { Animatable(1f) }
    val splat = remember { Animatable(0f) }

    fun pick(type: ScanType) {
        if (chosen != null) return            // one launch only, even on double taps
        chosen = type
        scope.launch {
            GameSounds.play(GameSound.TAP)
            launch { spin.animateTo(360f, tween(450, easing = FastOutSlowInEasing)) }
            grow.animateTo(1.8f, tween(450, easing = FastOutSlowInEasing))
            GameSounds.play(GameSound.SUCCESS)
            splat.animateTo(1f, tween(350, easing = LinearOutSlowInEasing))
            onChoose(type)
        }
    }

    Dialog(onDismissRequest = { if (chosen == null) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            PixelPanel(Modifier.widthIn(max = 420.dp)) {
                PixelHeading("What are you scanning?")
                Text(message ?: "Tap what's in your photo. Locked ones open when their AI model is trained.",
                    style = MaterialTheme.typography.bodySmall, color = AppTextColor)
                listOf(ScanType.TOMATO_LEAF to ScanType.TOMATO_FRUIT, ScanType.EGGPLANT_LEAF to ScanType.EGGPLANT_FRUIT)
                    .forEach { (left, right) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(left, right).forEach { type ->
                                ScanTile(type, highlighted = type == initial && chosen == null,
                                    faded = chosen != null && chosen != type, hidden = chosen == type,
                                    onTap = { pick(type) },
                                    onLocked = { message = "${type.label} scanning is coming soon: its AI model isn't trained yet." },
                                    modifier = Modifier.weight(1f))
                            }
                        }
                    }
                TextButton(onDismiss, Modifier.align(Alignment.End), enabled = chosen == null) { Text("Cancel") }
            }
            chosen?.let { type -> SplatOverlay(type, spin.value, grow.value, splat.value) }
        }
    }
}

@Composable
private fun ScanTile(type: ScanType, highlighted: Boolean, faded: Boolean, hidden: Boolean,
                     onTap: () -> Unit, onLocked: () -> Unit, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val shake = remember { Animatable(0f) }
    val pulse by rememberInfiniteTransition(label = "pulse_${type.key}").animateFloat(
        0.92f, 1.08f, infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val alpha by animateFloatAsState(if (faded) 0.25f else 1f, tween(250), label = "fade")
    val ready = type.modelReady
    Surface(
        modifier = modifier
            .offset { IntOffset(shake.value.roundToInt(), 0) }
            .graphicsLayer { this.alpha = alpha }
            .semantics { contentDescription = type.label + if (ready) "" else ", coming soon" }
            .clickable(role = Role.Button) {
                if (ready) onTap() else {
                    onLocked()
                    scope.launch {
                        shake.animateTo(0f, keyframes {
                            durationMillis = 360
                            (-14f) at 60; 14f at 120; (-10f) at 180; 10f at 240; (-4f) at 300
                        })
                    }
                }
            },
        shape = RoundedCornerShape(6.dp),
        color = if (highlighted && ready) PixelPaleGreen else PixelTan,
        border = BorderStroke(if (highlighted && ready) 2.dp else 1.dp, if (highlighted && ready) PixelGreen else AppCardBorder)
    ) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                if (!hidden) Image(
                    bitmap = ImageBitmap.imageResource(type.icon()), contentDescription = null,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.fillMaxSize(0.82f).graphicsLayer {
                        val s = if (ready) pulse else 1f
                        scaleX = s; scaleY = s
                        if (!ready) this.alpha = 0.4f
                    })
                if (!ready) Icon(Icons.Rounded.Lock, null, Modifier.align(Alignment.TopEnd).size(20.dp),
                    tint = AppTextColor.copy(alpha = 0.7f))
            }
            Text(type.label, style = MaterialTheme.typography.labelLarge, color = AppTextColor, textAlign = TextAlign.Center)
            if (!ready) PixelChip("Coming soon", color = Color(0xFFEDE7D4))
        }
    }
}

/** The chosen clip art spinning and growing in the middle, then bursting into pixel droplets. */
@Composable
private fun SplatOverlay(type: ScanType, rotation: Float, scale: Float, splat: Float) {
    val color = type.splatColor()
    Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            if (splat <= 0f) return@Canvas
            val center = Offset(size.width / 2, size.height / 2)
            val maxRadius = size.minDimension * 0.48f
            for (i in 0 until 16) {
                val angle = i * (Math.PI * 2 / 16) + (i % 3) * 0.17
                val reach = maxRadius * (0.6f + 0.4f * ((i * 7) % 5) / 4f) * splat
                val dot = 14f * (1f - splat * 0.6f) * if (i % 2 == 0) 1f else 0.7f
                val p = center + Offset((cos(angle) * reach).toFloat(), (sin(angle) * reach).toFloat())
                // Square "pixel" droplets with a darker corner, like the art's shading.
                drawRect(color.copy(alpha = 1f - splat), topLeft = p - Offset(dot / 2, dot / 2), size = Size(dot, dot))
                drawRect(Color.Black.copy(alpha = 0.25f * (1f - splat)), topLeft = p + Offset(dot / 6, dot / 6),
                    size = Size(dot / 3, dot / 3))
            }
            // The splat itself: a blob that flattens out.
            drawCircle(color.copy(alpha = (1f - splat) * 0.85f), radius = 40f + 50f * splat, center = center)
        }
        Image(
            bitmap = ImageBitmap.imageResource(type.icon()), contentDescription = null, filterQuality = FilterQuality.None,
            modifier = Modifier.size(110.dp).graphicsLayer {
                rotationZ = rotation
                val pop = if (splat > 0f) 1f + 0.4f * splat else 1f
                scaleX = scale * pop; scaleY = scale * pop
                alpha = 1f - splat
            })
    }
}
