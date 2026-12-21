package com.ubodigat.ticketsystem.core.network

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/** Eine gemeinsame JSON-Konfiguration fuer die ganze App (Plan v2: nur kotlinx.serialization, kein Moshi). */
val AppJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    isLenient = true
}

/**
 * MariaDB liefert BOOLEAN-Spalten je nach Abfrage als true/false oder als 0/1. Der Server normalisiert das nicht
 * ueberall, deshalb akzeptiert die App beides.
 */
object FlexBoolean : KSerializer<Boolean> {
    override val descriptor = PrimitiveSerialDescriptor("FlexBoolean", PrimitiveKind.BOOLEAN)

    override fun deserialize(decoder: Decoder): Boolean {
        val json = decoder as? JsonDecoder ?: return decoder.decodeBoolean()
        val element = json.decodeJsonElement()
        if (element !is JsonPrimitive) return false
        return element.booleanOrNull ?: element.intOrNull?.let { it != 0 } ?: (element.content == "true")
    }

    override fun serialize(encoder: Encoder, value: Boolean) = encoder.encodeBoolean(value)
}
