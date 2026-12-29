package com.ziaee.zabankhan.learning

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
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

internal data class LessonFeedbackOptions(val motion: Boolean = true, val sound: Boolean = true, val unlockLessons: Boolean = false)

internal class LessonFeedbackPrefs(private val store: DataStore<Preferences>) {
    private val motion = booleanPreferencesKey("learning_feedback_motion")
    private val sound = booleanPreferencesKey("learning_feedback_sound")
    private val unlockLessons = booleanPreferencesKey("learning_unlock_all_lessons")
    val options = store.data.map { preferences ->
        LessonFeedbackOptions(motion = preferences[motion] ?: true, sound = preferences[sound] ?: true, unlockLessons = preferences[unlockLessons] ?: false)
    }.distinctUntilChanged()

    suspend fun setUnlockLessons(enabled: Boolean) { store.edit { it[unlockLessons] = enabled } }
    suspend fun setMotion(enabled: Boolean) { store.edit { it[motion] = enabled } }
    suspend fun setSound(enabled: Boolean) { store.edit { it[sound] = enabled } }
}

@Composable
internal fun LessonFeedbackMenu(
    prefs: LessonFeedbackPrefs,
    options: LessonFeedbackOptions,
    onMotionDisabled: () -> Unit = {},
    onSoundDisabled: () -> Unit = {},
    learningSettings: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Box {
        EditorialIconButton({ open = true }, Icons.Default.MoreVert, stringResource(if (learningSettings) Res.string.learn_settings else Res.string.learn_feedback_settings))
        DropdownMenu(open, { open = false }) {
            if (learningSettings) DropdownMenuItem(
                text = { Text(stringResource(Res.string.learn_unlock_all)) },
                modifier = Modifier.semantics { toggleableState = ToggleableState(options.unlockLessons) },
                trailingIcon = { Switch(options.unlockLessons, onCheckedChange = null) },
                onClick = { scope.launch { prefs.setUnlockLessons(!options.unlockLessons) } },
            )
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

/** Players need a real file, so a bundled sound is copied to the cache once. */
internal suspend fun lessonSoundPath(clip: String): String = withContext(Dispatchers.IO) {
    soundFileLock.withLock {
        val files = FileSystem.SYSTEM
        val directory = AppFiles.cacheDir.toPath()
        val target = directory / "$clip-v1.wav"
        if (!files.exists(target)) {
            val bytes = Res.readBytes("files/learning/$clip.wav")
            val temporary = directory / "$clip-v1.tmp"
            files.createDirectories(directory)
            files.write(temporary) { write(bytes) }
            files.atomicMove(temporary, target)
        }
        target.toString()
    }
}

private suspend fun playLessonResponseSound(correct: Boolean) {
    try {
        createAudioPlayer().play(lessonSoundPath(if (correct) "lesson-success" else "lesson-retry"))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // The text and checkmark still convey the result if audio is unavailable.
    }
}

internal fun feedbackLift(progress: Float): Float = sin(PI * progress.toDouble()).toFloat().coerceAtLeast(0f)

internal class LessonResponseEffects {
    val animation = Animatable(1f)
    var moving by mutableStateOf(false)
        private set
    var tone by mutableStateOf<Boolean?>(null)
        private set
    val progress: Float get() = if (moving) animation.value else 1f
    val active: Boolean get() = moving || tone != null

    fun start(correct: Boolean, options: LessonFeedbackOptions) {
        moving = options.motion
        tone = if (options.sound) correct else null
    }

    fun stopMotion() { moving = false }
    fun stopSound() { tone = null }
    fun stop() {
        stopMotion()
        stopSound()
    }
}

@Composable
internal fun rememberLessonResponseEffects(options: LessonFeedbackOptions, key: String): LessonResponseEffects {
    val effects = remember(key) { LessonResponseEffects() }
    LaunchedEffect(options.motion, effects) { if (!options.motion) effects.stopMotion() }
    LaunchedEffect(options.sound, effects) { if (!options.sound) effects.stopSound() }
    LaunchedEffect(effects.moving, effects) {
        if (effects.moving) {
            effects.animation.snapTo(0f)
            effects.animation.animateTo(1f, tween(1250))
            effects.stopMotion()
        }
    }
    LaunchedEffect(effects.tone, effects) {
        effects.tone?.let {
            playLessonResponseSound(it)
            effects.stopSound()
        }
    }
    return effects
}

private data class LessonAnswerColors(val foreground: Color, val container: Color)

@Composable
private fun lessonAnswerColors(correct: Boolean): LessonAnswerColors {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .35f
    return when {
        correct && dark -> LessonAnswerColors(Color(0xFFA9EBC0), Color(0xFF163928))
        correct -> LessonAnswerColors(Color(0xFF175A39), Color(0xFFE0F4E7))
        dark -> LessonAnswerColors(Color(0xFFFFB8B8), Color(0xFF4F2429))
        else -> LessonAnswerColors(Color(0xFF8F292C), Color(0xFFFFE6E5))
    }
}

@Composable
internal fun LessonChoiceOption(
    label: String,
    selected: Boolean,
    revealResult: Boolean?,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val result = revealResult?.let { lessonAnswerColors(it) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = result?.container ?: if (selected) colors.secondaryContainer else colors.surfaceVariant.copy(alpha = .46f),
        contentColor = result?.foreground ?: if (selected) colors.onSecondaryContainer else colors.onSurface,
    ) {
        Row(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (revealResult != null) {
                Icon(if (revealResult) Icons.Default.CheckCircle else Icons.Default.Close, contentDescription = null)
            } else {
                RadioButton(selected = selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = colors.primary))
            }
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge.merge(contentStyle(label)))
        }
    }
}

@Composable
internal fun LessonAnswerFeedback(
    correct: Boolean,
    effects: LessonResponseEffects,
    modifier: Modifier = Modifier,
) {
    val colors = lessonAnswerColors(correct)
    val headline = stringResource(if (correct) Res.string.learn_answer_correct else Res.string.learn_answer_incorrect)
    Surface(
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        color = colors.container,
        contentColor = colors.foreground,
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.matchParentSize()) {
                    val progress = effects.progress
                    val opacity = feedbackLift(progress)
                    val radius = size.minDimension * (.25f + progress * .23f)
                    if (correct) {
                        repeat(8) { index ->
                            val angle = index * PI / 4
                            val offset = Offset((cos(angle) * radius).toFloat(), (sin(angle) * radius).toFloat())
                            drawCircle(colors.foreground, 2.4.dp.toPx(), center + offset, opacity)
                        }
                    } else {
                        drawCircle(colors.foreground, radius, alpha = opacity * .55f,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                    }
                }
                Icon(
                    if (correct) Icons.Default.CheckCircle else Icons.Default.Close,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp).graphicsLayer {
                        val progress = effects.progress
                        val lift = feedbackLift(progress)
                        if (correct) {
                            scaleX = 1f + .5f * lift
                            scaleY = scaleX
                            rotationZ = -16f * lift
                        } else {
                            translationX = 7.dp.toPx() * lift * sin(6 * PI * progress).toFloat()
                        }
                    },
                )
            }
            Text(headline, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.merge(contentStyle(headline)))
            if (effects.active) {
                EditorialIconButton(effects::stop, Icons.Default.Stop, stringResource(Res.string.learn_stop_feedback))
            }
        }
    }
}
