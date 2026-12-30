package com.ziaee.zabankhan.learning

import kotlinx.serialization.Serializable
import kotlin.random.Random

/** A writing question the learner added. [folder] is the name of its folder, or empty. */
@Serializable
internal data class WritingTopic(val id: String, val title: String, val question: String, val folder: String = "") {
    /** The first line of the question stands in for a missing title. */
    val label: String get() = title.ifBlank { question.lineSequence().first { it.isNotBlank() }.trim() }
}

/** The learner's own writing questions in one language. */
@Serializable
internal data class CustomWriting(val folders: List<String> = emptyList(), val topics: List<WritingTopic> = emptyList()) {
    fun withFolder(name: String): CustomWriting = name.trim().let { if (it.isEmpty() || it in folders) this else copy(folders = folders + it) }

    /** Renaming to the name of another folder joins the two. */
    fun renameFolder(old: String, new: String): CustomWriting {
        val name = new.trim()
        if (name.isEmpty() || old !in folders) return this
        return CustomWriting(folders.map { if (it == old) name else it }.distinct(), topics.map { if (it.folder == old) it.copy(folder = name) else it })
    }

    /** The questions of a deleted folder stay, outside any folder. */
    fun withoutFolder(name: String) = CustomWriting(folders - name, topics.map { if (it.folder == name) it.copy(folder = "") else it })

    fun withTopic(topic: WritingTopic): CustomWriting {
        val clean = topic.copy(title = topic.title.trim(), question = topic.question.trim(), folder = topic.folder.trim())
        if (clean.question.isEmpty()) return this
        val known = topics.any { it.id == clean.id }
        return withFolder(clean.folder).copy(topics = if (known) topics.map { if (it.id == clean.id) clean else it } else listOf(clean) + topics)
    }

    fun withoutTopic(id: String) = copy(topics = topics.filterNot { it.id == id })
}

internal fun newWritingTopicId(): String = Random.nextLong().toULong().toString(16)

internal const val CUSTOM_WRITING_PREFIX = "custom-writing:"
internal fun customWritingPracticeId(language: String, topicId: String) = "$CUSTOM_WRITING_PREFIX$language:$topicId"
