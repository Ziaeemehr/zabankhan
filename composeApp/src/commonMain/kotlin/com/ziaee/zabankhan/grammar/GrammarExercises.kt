package com.ziaee.zabankhan.grammar

import kotlinx.serialization.json.*

data class GrammarExercise(
    val id: String,
    val prompt: String,
    val options: List<String>,
    val answer: Int,
    val explanationFa: String,
)

fun parseGrammarExercises(json: String?): Map<String, List<GrammarExercise>> {
    if (json == null) return emptyMap()
    return try {
        val root = Json.parseToJsonElement(json).jsonObject
        if (root["version"]?.jsonPrimitive?.int != 1) return emptyMap()
        root["exercises"]?.jsonObject.orEmpty().mapNotNull { (noteId, value) ->
            val items = value.jsonArray.mapNotNull { item ->
                try {
                    val obj = item.jsonObject
                    val id = obj.getValue("id").jsonPrimitive.content
                    if (obj["type"]?.jsonPrimitive?.content != "choice") return@mapNotNull null
                    val prompt = obj.getValue("prompt").jsonPrimitive.content
                    val options = obj.getValue("options").jsonArray.map { it.jsonPrimitive.content }
                    val answer = obj.getValue("answer").jsonPrimitive.int
                    val explanation = obj.getValue("explanationFa").jsonPrimitive.content
                    if (id.isBlank() || prompt.isBlank() || options.size < 2 || options.any { it.isBlank() } || answer !in options.indices || explanation.isBlank()) null
                    else GrammarExercise(id, prompt, options, answer, explanation)
                } catch (_: Exception) { null }
            }
            if (items.isEmpty()) null else noteId to items
        }.toMap()
    } catch (_: Exception) { emptyMap() }
}

fun isCorrectGrammarAnswer(exercise: GrammarExercise, selected: Int): Boolean = selected == exercise.answer
