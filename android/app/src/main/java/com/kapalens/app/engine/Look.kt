package com.kapalens.app.engine

/** Sliders. [signed] ones run -1..1 around zero; the rest run 0..1. */
enum class Adj(val label: String, val signed: Boolean) {
    EXPOSURE("Exposure", true), CONTRAST("Contrast", true), HIGHLIGHTS("Highlights", true),
    SHADOWS("Shadows", true), WARMTH("Warmth", true), TINT("Tint", true), SATURATION("Saturation", true),
    FADE("Fade", false), SHARPNESS("Sharpness", false), GRAIN("Grain", false), VIGNETTE("Vignette", false),
}

data class Adjust(val values: List<Float> = List(Adj.entries.size) { 0f }) {
    operator fun get(a: Adj) = values[a.ordinal]
    fun with(a: Adj, v: Float) = Adjust(values.toMutableList().also { it[a.ordinal] = v })
}

/** Colour families for HSL, by centre hue in degrees. Must stay in rising order from zero. */
enum class Band(val label: String, val hue: Float) {
    RED("Red", 0f), ORANGE("Orange", 30f), YELLOW("Yellow", 58f), GREEN("Green", 115f),
    AQUA("Aqua", 178f), BLUE("Blue", 222f), PURPLE("Purple", 272f), MAGENTA("Magenta", 318f),
}

/** Each -1..1. */
data class Hsl(val hue: Float = 0f, val sat: Float = 0f, val lum: Float = 0f)

data class Pt(val x: Float, val y: Float)
enum class Channel(val label: String) { ALL("RGB"), RED("Red"), GREEN("Green"), BLUE("Blue") }

val STRAIGHT = listOf(Pt(0f, 0f), Pt(1f, 1f))

enum class Effect(val label: String) {
    NONE("None"), GLITCH("Glitch"), SPLIT("RGB shift"), VHS("VHS"), LEAK_WARM("Warm leak"), LEAK_ROSE("Rose leak"),
}

enum class Blend(val label: String) { SCREEN("Screen"), LIGHTEN("Lighten"), MULTIPLY("Multiply"), OVERLAY("Overlay") }

/** Everything that changes pixel colours. Framing and text are kept separately in the document. */
data class Look(
    val filter: PhotoFilter = PhotoFilter.NONE,
    val strength: Float = 1f,
    val adjust: Adjust = Adjust(),
    val hsl: List<Hsl> = List(Band.entries.size) { Hsl() },
    val curves: List<List<Pt>> = List(Channel.entries.size) { STRAIGHT },
    val effect: Effect = Effect.NONE,
    val effectAmount: Float = .6f,
    val blend: Blend = Blend.SCREEN,
    val blendAmount: Float = .6f,
)
