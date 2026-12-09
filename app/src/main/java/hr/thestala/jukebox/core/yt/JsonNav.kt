package hr.thestala.jukebox.core.yt

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Sitni pomoćnici za kretanje kroz InnerTube JSON bez stotina null-provjera.

internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
internal operator fun JsonElement?.get(index: Int): JsonElement? = (this as? JsonArray)?.getOrNull(index)

internal fun JsonElement?.str(): String? =
    (this as? JsonPrimitive)?.let { if (it.isString) it.content else it.content.takeIf { c -> c != "null" } }

internal fun JsonElement?.list(): List<JsonElement> = (this as? JsonArray) ?: emptyList()

internal fun JsonElement?.isObj(): Boolean = this is JsonObject

/** Tekst iz {runs:[{text}]} ili {simpleText}. */
internal fun JsonElement?.text(): String {
    val runs = this["runs"]
    if (runs is JsonArray) return runs.joinToString("") { it["text"].str() ?: "" }
    return this["simpleText"].str() ?: ""
}

internal fun JsonElement?.runs(): List<JsonElement> = this["runs"].list()

/** Prvi objekt (DFS, poštuje redoslijed) koji ima zadani ključ; vraća vrijednost tog ključa. */
internal fun JsonElement?.findFirst(key: String): JsonElement? {
    when (this) {
        is JsonObject -> {
            this[key]?.let { return it }
            for (v in values) v.findFirst(key)?.let { return it }
        }
        is JsonArray -> for (v in this) v.findFirst(key)?.let { return it }
        else -> {}
    }
    return null
}

/** Sve vrijednosti zadanog ključa (DFS). Ne ulazi dublje u pronađene vrijednosti. */
internal fun JsonElement?.findAll(key: String, out: MutableList<JsonElement> = mutableListOf()): List<JsonElement> {
    when (this) {
        is JsonObject -> for ((k, v) in this) {
            if (k == key) out.add(v) else v.findAll(key, out)
        }
        is JsonArray -> for (v in this) v.findAll(key, out)
        else -> {}
    }
    return out
}
