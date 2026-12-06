package com.ziaee.zabankhan.grammar

import com.ziaee.zabankhan.lang.LanguageSpec
import kotlinx.serialization.json.*

data class GrammarIndexSection(
    val id: String, val titleLearning: String, val titleFa: String,
    val notes: List<String>, val children: List<GrammarIndexSection>, val aliases: List<String>
) {
    fun noteIds(): List<String> = notes + children.flatMap { it.noteIds() }
}

/** A published index must link every lesson exactly once, with no dangling links. */
fun parseGrammarIndex(json: String, language: LanguageSpec, notes: List<GrammarNote>): List<GrammarIndexSection> = runCatching {
    val root = Json.parseToJsonElement(json).jsonObject
    require(root.getValue("version").jsonPrimitive.int == 1)
    val sectionIds = mutableSetOf<String>()
    fun parse(value: JsonElement): GrammarIndexSection {
        val section = value.jsonObject
        fun text(key: String) = section.getValue(key).jsonPrimitive.content.also { require(it.isNotBlank()) }
        fun strings(key: String) = section[key]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
        val id = text("id")
        require(sectionIds.add(id))
        return GrammarIndexSection(id, text("title${language.grammarFieldSuffix}"), text("titleFa"),
            strings("notes"), section["children"]?.jsonArray?.map(::parse).orEmpty(), strings("aliases"))
            .also { require(it.notes.isNotEmpty() || it.children.isNotEmpty()) }
    }
    val sections = root.getValue("sections").jsonArray.map(::parse)
    val ids = sections.flatMap { it.noteIds() }
    require(ids.size == ids.distinct().size && ids.toSet() == notes.map { it.id }.toSet())
    sections
}.getOrDefault(emptyList())

fun grammarReviewPath(sections: List<GrammarIndexSection>, notes: List<GrammarNote>, query: String, language: LanguageSpec): List<GrammarNote> {
    val folded = foldForGrammarSearch(query, language)
    if (folded.isBlank()) return emptyList()
    fun find(branches: List<GrammarIndexSection>): GrammarIndexSection? {
        for (section in branches) {
            if (section.aliases.any { foldForGrammarSearch(it, language) == folded }) return section
            find(section.children)?.let { return it }
        }
        return null
    }
    val ids = find(sections)?.noteIds() ?: return emptyList()
    val byId = notes.associateBy { it.id }
    return ids.map { byId[it] ?: return emptyList() }
}
