package com.ziaee.zabankhan.learning

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.ziaee.zabankhan.pdf.AppFiles
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.createAudioPlayer
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialIconButton
import com.ziaee.zabankhan.ui.contentStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal data class LessonFeedbackOptions(val motion: Boolean = true, val sound: Boolean = false)

internal class LessonFeedbackPrefs(private val store: DataStore<Preferences>) {
    private val motion = booleanPreferencesKey("learning_feedback_motion")
    private val sound = booleanPreferencesKey("learning_feedback_sound")
    val options = store.data.map { preferences ->
        LessonFeedbackOptions(motion = preferences[motion] ?: true, sound = preferences[sound] ?: false)
    }.distinctUntilChanged()

    suspend fun setMotion(enabled: Boolean) { store.edit { it[motion] = enabled } }
    suspend fun setSound(enabled: Boolean) { store.edit { it[sound] = enabled } }
}

@Composable
internal fun LessonFeedbackMenu(
    prefs: LessonFeedbackPrefs,
    options: LessonFeedbackOptions,
    onMotionDisabled: () -> Unit = {},
    onSoundDisabled: () -> Unit = {},
) {
    var open by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Box {
        EditorialIconButton({ open = true }, Icons.Default.MoreVert, stringResource(Res.string.learn_feedback_settings))
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.learn_feedback_motion)) },
                modifier = Modifier.semantics { toggleableState = ToggleableState(options.motion) },
                trailingIcon = { Switch(options.motion, onCheckedChange = null) },
                onClick = {
                    if (options.motion) onMotionDisabled()
                    scope.launch { prefs.setMotion(!options.motion) }
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.learn_feedback_sound)) },
                modifier = Modifier.semantics { toggleableState = ToggleableState(options.sound) },
                trailingIcon = { Switch(options.sound, onCheckedChange = null) },
                onClick = {
                    if (options.sound) onSoundDisabled()
                    scope.launch { prefs.setSound(!options.sound) }
                },
            )
        }
    }
}

private val soundFileLock = Mutex()

internal suspend fun playLessonSuccessSound() {
    try {
        val path = withContext(Dispatchers.IO) {
            soundFileLock.withLock {
                val files = FileSystem.SYSTEM
                val directory = AppFiles.cacheDir.toPath()
                val target = directory / "lesson-success-v1.wav"
                if (!files.exists(target)) {
                    val bytes = Res.readBytes("files/learning/lesson-success.wav")
                    val temporary = directory / "lesson-success-v1.tmp"
                    files.createDirectories(directory)
                    files.write(temporary) { write(bytes) }
                    files.atomicMove(temporary, target)
                }
                target.toString()
            }
        }
        createAudioPlayer().play(path)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // The text and checkmark still convey the result if audio is unavailable.
    }
}

internal fun feedbackLift(progress: Float): Float = sin(PI * progress.toDouble()).toFloat().coerceAtLeast(0f)

@Composable
internal fun LessonAnswerFeedback(
    correct: Boolean,
    explanation: String,
    motion: Animatable<Float, AnimationVector1D>,
) {
    val colors = MaterialTheme.colorScheme
    val accent = if (correct) colors.primary else colors.error
    val headline = stringResource(if (correct) Res.string.learn_answer_correct else Res.string.learn_answer_incorrect)
    EditorialCard(
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        containerColor = if (correct) colors.primaryContainer else colors.errorContainer,
    ) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                if (correct) {
                    val tones = listOf(colors.primary, colors.tertiary, colors.secondary, colors.inversePrimary)
                    Canvas(Modifier.matchParentSize()) {
                        val progress = motion.value
                        val opacity = feedbackLift(progress)
                        repeat(8) { index ->
                            val angle = index * PI / 4
                            val radius = size.minDimension * (.25f + progress * .23f)
                            drawCircle(
                                color = tones[index % tones.size],
                                radius = 2.dp.toPx(),
                                center = center + Offset((cos(angle) * radius).toFloat(), (sin(angle) * radius).toFloat()),
                                alpha = opacity,
                            )
                        }
                    }
                }
                Icon(
                    if (correct) Icons.Default.CheckCircle else Icons.Default.Close,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp).graphicsLayer {
                        val lift = if (correct) feedbackLift(motion.value) else 0f
                        scaleX = 1f + .37f * lift
                        scaleY = scaleX
                        rotationZ = -13f * lift
                    },
                    tint = accent,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(headline, style = MaterialTheme.typography.titleSmall.merge(contentStyle(headline)))
                if (explanation.isNotBlank()) {
                    val text = isolateLtrRuns(explanation)
                    Text(text, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(text)))
                }
            }
        }
    }
}
