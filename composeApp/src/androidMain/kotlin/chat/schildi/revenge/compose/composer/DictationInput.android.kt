package chat.schildi.revenge.compose.composer

import android.os.Bundle
import android.os.ResultReceiver
import android.provider.Settings
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnectionWrapper
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.*
import chat.schildi.revenge.model.ComposerViewModel
import chat.schildi.revenge.model.conversation.ConversationViewModel
import chat.schildi.revenge.model.conversation.dictationHints
import kotlinx.coroutines.*

private const val ACTION = "ly.anoma.hex.DICTATION_CONTEXT"

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun DictationInput(viewModel: ComposerViewModel, content: @Composable () -> Unit) {
    if (viewModel !is ConversationViewModel) return content()
    val resolver = LocalContext.current.contentResolver
    val interceptor = remember(viewModel, resolver) {
        PlatformTextInputInterceptor { request, next ->
            coroutineScope {
                var generation = 0
                next.startInputMethod(PlatformTextInputMethodRequest { attrs ->
                    val original = request.createInputConnection(attrs)
                    val connection = ++generation
                    if (attrs.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0) original else {
                        attrs.extras = (attrs.extras ?: Bundle()).apply { putBoolean(ACTION, true) }
                        object : InputConnectionWrapper(original, false) {
                            @Suppress("DEPRECATION")
                            override fun performPrivateCommand(action: String?, data: Bundle?): Boolean {
                                if (action != ACTION) return super.performPrivateCommand(action, data)
                                val reply = data?.getParcelable<ResultReceiver>("reply") ?: return false
                                val thread = viewModel.threadId.value
                                launch {
                                    val hints = withContext(Dispatchers.Default) {
                                        val ime = Settings.Secure.getString(resolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                                        if (ime?.substringBefore('/') != "ly.anoma.hex.holiday") null
                                        else runCatching { viewModel.dictationHints() }.getOrNull()
                                    } ?: return@launch
                                    if (generation == connection && viewModel.threadId.value == thread) {
                                        reply.send(1, Bundle().apply {
                                            putStringArrayList("terms", ArrayList(hints.terms))
                                            putStringArrayList("phrases", ArrayList(hints.phrases))
                                        })
                                    }
                                }
                                return true
                            }
                        }
                    }
                })
            }
        }
    }
    InterceptPlatformTextInput(interceptor, content)
}
