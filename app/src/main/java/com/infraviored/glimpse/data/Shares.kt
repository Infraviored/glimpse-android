package com.infraviored.glimpse.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** Answers of Nextcloud's sharing API (OCS), as far as public links need them. */
object Shares {
    const val PUBLIC_LINK = 3

    private fun data(body: String): JsonElement? =
        ((Json.parseToJsonElement(body) as? JsonObject)?.get("ocs") as? JsonObject)?.get("data")

    private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

    /** The address of a public link the file [fileId] already has, from the list of its shares. */
    fun existingLink(body: String, fileId: Long): String? =
        (data(body) as? JsonArray).orEmpty().filterIsInstance<JsonObject>().firstOrNull {
            (it["share_type"] as? JsonPrimitive)?.intOrNull == PUBLIC_LINK &&
                (it["file_source"] as? JsonPrimitive)?.longOrNull == fileId
        }?.text("url")

    /** The address of the share just created. */
    fun createdLink(body: String): String? = (data(body) as? JsonObject)?.text("url")
}
