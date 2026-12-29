package chat.schildi.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import org.jetbrains.compose.resources.Font
import shire.res.generated.resources.Inter_VariableFont
import shire.res.generated.resources.NotoColorEmoji_Regular
import shire.res.generated.resources.Res

@Composable
actual fun rememberEmojiFontFamily(): FontFamily {
    // Prioritize emoji font over inter
    val interFont = Font(Res.font.Inter_VariableFont)
    val emojiFont = Font(Res.font.NotoColorEmoji_Regular)
    return remember(interFont, emojiFont) { FontFamily(emojiFont, interFont) }
}
