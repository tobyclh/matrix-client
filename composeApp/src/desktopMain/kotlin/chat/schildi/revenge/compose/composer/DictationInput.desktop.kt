package chat.schildi.revenge.compose.composer

import androidx.compose.runtime.Composable
import chat.schildi.revenge.model.ComposerViewModel

@Composable
internal actual fun DictationInput(viewModel: ComposerViewModel, content: @Composable () -> Unit) = content()
