package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.contentStyle
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.painterResource


@Composable
internal fun DialoguePreviewScreen(language: String, back: () -> Unit, openLesson: (DialoguePreviewLesson) -> Unit) {
    val result by produceState<Result<DialoguePreviewBundle>?>(null) {
        value = try { Result.success(DialoguePreviewBundle.fromJson(Res.readBytes("files/learning/previews/dialogues.json").decodeToString())) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { Result.failure(error) }
    }
    val lessons = result?.getOrNull()?.forLanguage(language).orEmpty()
    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(stringResource(Res.string.learn_dialogue_preview), back)
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                EditorialCard {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                            androidx.compose.material3.Icon(Icons.Default.AutoStories, null, tint = MaterialTheme.colorScheme.primary)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("FRANÇAIS  ·  A1", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(stringResource(Res.string.learn_dialogue_preview), style = MaterialTheme.typography.titleLarge)
                            Text("۳ گفت‌وگوی کوتاه برای موقعیت‌های روزمره", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            when {
                result == null -> item { CircularProgressIndicator() }
                result?.isFailure == true -> item { Text(stringResource(Res.string.learn_dialogue_error)) }
                lessons.isEmpty() -> item { Text(stringResource(Res.string.learn_dialogue_empty)) }
                else -> items(lessons, key = { it.id }) { lesson ->
                    EditorialCard(onClick = { openLesson(lesson) }) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Box(Modifier.width(88.dp).height(116.dp).clip(RoundedCornerShape(12.dp))) {
                                val cover = when (lesson.id) {
                                    "fr.a1.meeting" -> Res.drawable.lesson_meeting
                                    "fr.a1.cafe" -> Res.drawable.lesson_cafe
                                    else -> Res.drawable.lesson_directions
                                }
                                Image(painterResource(cover), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                
                            }
                            Column(Modifier.weight(1f).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("A1 · "+lesson.turns.size+" répliques", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    androidx.compose.material3.Icon(lessonIcon(lesson.id), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                                    Spacer(Modifier.size(8.dp))
                                    Text(lesson.titleFr, style = MaterialTheme.typography.titleMedium.merge(contentStyle(lesson.titleFr)))
                                }
                                Text(lesson.objectiveFr, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(lesson.objectiveFr)), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("گفت‌وگو · واژگان", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("خواندن  →", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun lessonIcon(id: String) = when (id) {
    "fr.a1.cafe" -> Icons.Default.Coffee
    "fr.a1.directions" -> Icons.Default.Explore
    else -> Icons.Default.ChatBubbleOutline
}
