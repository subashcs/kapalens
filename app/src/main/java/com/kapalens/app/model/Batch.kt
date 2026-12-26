package com.kapalens.app.model

import com.kapalens.app.engine.Adj
import com.kapalens.app.engine.Band
import com.kapalens.app.engine.Channel
import com.kapalens.app.engine.Look

const val BATCH_LIMIT = 30

data class Batch(val photos: List<EditDoc> = emptyList()) {
    val remaining get() = (BATCH_LIMIT - photos.size).coerceAtLeast(0)

    fun append(more: List<EditDoc>) = copy(photos = photos + more.take(remaining))

    fun replace(next: EditDoc) = copy(photos = photos.map { if (it.photo == next.photo) next else it })

    fun applyLookField(
        selected: Set<String>,
        from: Look,
        field: LookField,
        adjust: Adj? = null,
        band: Band? = null,
        channel: Channel? = null,
    ) = copy(photos = photos.map { if (it.photo in selected) it.withLookField(from, field, adjust, band, channel) else it })

    fun applyColourAndEffect(selected: Set<String>, source: EditDoc) =
        copy(photos = photos.map { if (it.photo in selected) it.withColourAndEffectFrom(source) else it })

    fun applyAdjust(selected: Set<String>, adjust: com.kapalens.app.engine.Adjust) =
        copy(photos = photos.map { if (it.photo in selected) it.copy(look = it.look.copy(adjust = adjust)) else it })
}

enum class LookField { FILTER, STRENGTH, ADJUST, ADJUST_ALL, HSL, CURVE, EFFECT, EFFECT_AMOUNT }

fun EditDoc.withLookField(
    from: Look,
    field: LookField,
    adjust: Adj? = null,
    band: Band? = null,
    channel: Channel? = null,
): EditDoc {
    val next = when (field) {
        LookField.FILTER -> look.copy(filter = from.filter, strength = from.strength)
        LookField.STRENGTH -> look.copy(strength = from.strength)
        LookField.ADJUST -> look.copy(adjust = look.adjust.with(adjust!!, from.adjust[adjust]))
        LookField.ADJUST_ALL -> look.copy(adjust = from.adjust)
        LookField.HSL -> look.copy(hsl = look.hsl.toMutableList().also { it[band!!.ordinal] = from.hsl[band.ordinal] })
        LookField.CURVE -> look.copy(curves = look.curves.toMutableList().also { it[channel!!.ordinal] = from.curves[channel.ordinal] })
        LookField.EFFECT -> look.copy(effect = from.effect)
        LookField.EFFECT_AMOUNT -> look.copy(effectAmount = from.effectAmount)
    }
    return copy(look = next)
}

fun EditDoc.withColourAndEffectFrom(source: EditDoc) = copy(
    look = look.copy(
        filter = source.look.filter,
        strength = source.look.strength,
        adjust = source.look.adjust,
        hsl = source.look.hsl,
        curves = source.look.curves,
        effect = source.look.effect,
        effectAmount = source.look.effectAmount,
    ),
)
