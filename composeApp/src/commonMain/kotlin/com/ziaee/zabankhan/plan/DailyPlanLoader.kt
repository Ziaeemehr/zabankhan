package com.ziaee.zabankhan.plan

import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.learning.*
import com.ziaee.zabankhan.watch.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private const val CHOICES = 3

/** Makes today's plan once. A plan that exists keeps its targets; only missing suggestions are looked up again. */
internal suspend fun prepareDailyPlan(container: AppContainer, language: LanguageSpec, level: String, minutes: Int, due: Int, today: LocalDate) {
    val prefs = container.settings.dailyPlan
    val state = prefs.state.first()
    val date = today.toString()
    var picks = state.picks[language.code]?.takeIf { it.date == date && it.level == level }
    if (picks == null) {
        val fresh = PlanPicks(date, level, lessons = openLessons(container, language, level))
        picks = fresh
        prefs.updatePicks(language.code) { fresh }
    } else if (picks.lessons.isEmpty()) {
        // The learner may have downloaded this level since the plan was made.
        val lessons = openLessons(container, language, level)
        if (lessons.isNotEmpty()) {
            val filled = picks.copy(lessons = lessons, lessonIndex = 0)
            picks = filled
            prefs.updatePicks(language.code) { filled }
            state.days[planKey(date, language.code)]?.let { targets ->
                val readingMs = container.database.activity().get(date, language.code)?.readingMs ?: 0
                prefs.setTargets(date, language.code, targets.withLesson(readingMs))
            }
        }
    }
    val channels = levelChannels(container, language, level)
    if (state.days[planKey(date, language.code)] == null) {
        prefs.setTargets(date, language.code, planTargets(minutes, due, picks.lessons.isNotEmpty(), channels.isNotEmpty(), today))
    }
    if (picks.videos.isEmpty() && channels.isNotEmpty()) {
        val videos = levelVideos(container, language, level, channels)
        if (videos.isNotEmpty()) prefs.updatePicks(language.code) { old ->
            (old?.takeIf { it.date == date && it.level == level } ?: picks).copy(videos = videos, videoIndex = 0)
        }
    }
}

private suspend fun openLessons(container: AppContainer, language: LanguageSpec, level: String): List<PlanLesson> = try {
    val bundle = loadDialogueBundle(language.code, level)
    val documents = container.texts.observeAll(language.code).first().associateBy { it.externalKey }
    val best = container.settings.lessonAnswers.best.first()
    // Practice is what the plan asks for, so a fully answered lesson is behind the learner even if its text was not read.
    val open = bundle.orderedLessons(language.code, level).filter { (best[it.id] ?: 0) < it.questions.size.coerceAtLeast(1) }
    val started = open.filter { dialogueReadingPercent(documents[it.externalKey]) in 1..99 }.take(1)
    (started + open).distinctBy { it.id }.take(CHOICES).map { PlanLesson(it.id, it.titleFr) }
} catch (error: CancellationException) { throw error } catch (_: Exception) { emptyList() }

private suspend fun levelChannels(container: AppContainer, language: LanguageSpec, level: String): List<VideoChannel> {
    val personal = container.database.videoChannels().observe(language.code).first()
        .map { VideoChannel(it.channelId, it.title, it.level, category = it.category, personal = true) }
    return mergeVideoChannels(VideoCatalog.channels(language), personal).filter { videoLevelOverlaps(it.level, level) }
}

/** One unwatched video from each of the best channels of this level. */
private suspend fun levelVideos(container: AppContainer, language: LanguageSpec, level: String, channels: List<VideoChannel>): List<PlanVideo> {
    val seen = WatchHistory(container.cache).read(language)
    val seenIds = seen.mapTo(mutableSetOf()) { it.videoId }
    val hour = kotlin.time.Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).hour
    val ranked = (suggestChannels(channels, seen, hour, limit = channels.size) + channels).distinctBy { it.channelId }
    val videos = mutableListOf<PlanVideo>()
    // Two spare channels, so one unreachable channel does not leave the learner without a choice.
    for (channel in ranked.take(CHOICES + 2)) {
        if (videos.size == CHOICES) break
        val found = try { fetchChannelVideos(container.http, channel.channelId) } catch (error: CancellationException) { throw error } catch (_: Exception) { continue }
        found.firstOrNull { it.videoId !in seenIds && videoLevelOverlaps(videoLevel(it.title, channel.level), level) }
            ?.let { videos += PlanVideo(it.videoId, it.title, channel.title) }
    }
    return videos
}
