package app.secondbrain.capture

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.secondbrain.MainActivity
import app.secondbrain.data.Accent
import app.secondbrain.data.ItemRepository
import app.secondbrain.data.SettingsRepository
import app.secondbrain.data.ThemeMode
import app.secondbrain.ingest.ThoughtSplitter
import app.secondbrain.ui.theme.SecondBrainTheme
import app.secondbrain.ui.theme.Spacing
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * A small sheet over whatever you were doing: type, save, gone. Opened by the home screen widget,
 * the quick settings tile and the app shortcut. Unsent words are kept for next time.
 */
@AndroidEntryPoint
class QuickCaptureActivity : ComponentActivity() {

    @Inject lateinit var items: ItemRepository
    @Inject lateinit var settings: SettingsRepository

    private var text by mutableStateOf("")
    private val store by lazy { getSharedPreferences("quick_capture", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        text = store.getString(UNSENT, null).orEmpty()
        setContent {
            val theme by settings.themeMode.collectAsStateWithLifecycle(ThemeMode.SYSTEM)
            val accent by settings.accent.collectAsStateWithLifecycle(Accent.Default)
            val split by settings.splitThoughts.collectAsStateWithLifecycle(false)
            val scope = rememberCoroutineScope()
            val focus = remember { FocusRequester() }
            var saving by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { focus.requestFocus() }

            fun save() {
                saving = true
                scope.launch {
                    val words = text
                    // Finishes even if the sheet is dismissed meanwhile.
                    val count = withContext(NonCancellable) {
                        runCatching { items.capture(words, split).size }.getOrNull()
                            ?.also { text = ""; keep("") }
                    }
                    if (count == null) {
                        saving = false
                        toast("Couldn't save that. Try again.")
                    } else {
                        toast(if (count == 1) "Saved to your brain" else "Saved $count items to your brain")
                        finish()
                    }
                }
            }

            SecondBrainTheme(theme, accent) {
                Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.4f))
                            .semantics { contentDescription = "Close" }
                            .clickable(remember { MutableInteractionSource() }, indication = null) { finish() },
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        modifier = Modifier.widthIn(max = Spacing.contentMaxWidth).fillMaxWidth(),
                    ) {
                        Column(Modifier.navigationBarsPadding().padding(Spacing.m), verticalArrangement = spacedBy(Spacing.s)) {
                            TextField(
                                value = text,
                                onValueChange = { text = it },
                                placeholder = { Text("What's on your mind?") },
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 220.dp).focusRequester(focus),
                            )
                            val thoughts = if (split) ThoughtSplitter.split(text).size else 1
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacedBy(Spacing.s)) {
                                FilterChip(
                                    selected = split,
                                    onClick = { scope.launch { settings.setSplitThoughts(!split) } },
                                    label = { Text("Split") },
                                    leadingIcon = if (split) {
                                        { Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }
                                    } else null,
                                )
                                Box(Modifier.weight(1f))
                                TextButton(onClick = ::openApp) { Text("Open app") }
                                Button(onClick = ::save, enabled = text.isNotBlank() && !saving) {
                                    Text(if (thoughts > 1) "Save $thoughts" else "Save")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        keep(text)
    }

    private fun keep(words: String) = store.edit().putString(UNSENT, words).apply()

    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    private fun toast(message: String) = Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()

    private companion object {
        const val UNSENT = "unsent"
    }
}
