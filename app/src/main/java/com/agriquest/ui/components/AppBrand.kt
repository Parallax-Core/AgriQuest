package com.agriquest.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.agriquest.ui.theme.SilkscreenFontFamily

/**
 * The app's display name. The internal app ID stays com.agriquest so installed phones keep
 * updating and keep their data.
 */
const val APP_NAME = "CUAIst"

/**
 * Text logo in the game's pixel font, used until the team supplies a CUAIst logo image
 * (then replace this with an Image of it).
 */
@Composable
fun CuaistLogo(modifier: Modifier = Modifier, size: TextUnit = 56.sp, tagline: Boolean = true) {
    Column(modifier.semantics { contentDescription = "$APP_NAME logo" }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(APP_NAME, style = TextStyle(fontFamily = SilkscreenFontFamily, fontSize = size, color = Color(0xFFFFDF6D),
            shadow = Shadow(Color(0xFF32651D), offset = Offset(6f, 6f), blurRadius = 0f)))
        if (tagline) Text("Grow it. Sense it. Care for it.", style = TextStyle(fontFamily = SilkscreenFontFamily,
            fontSize = size * 0.22f, color = Color(0xFFFFF5D9),
            shadow = Shadow(Color(0xFF1E3A12), offset = Offset(3f, 3f), blurRadius = 0f)))
    }
}
