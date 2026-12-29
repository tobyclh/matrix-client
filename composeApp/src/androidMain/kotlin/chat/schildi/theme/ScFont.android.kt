package chat.schildi.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily

// Let Android resolve emoji without loading a second color font on first reaction layout.
@Composable
actual fun rememberEmojiFontFamily(): FontFamily = FontFamily.Default
