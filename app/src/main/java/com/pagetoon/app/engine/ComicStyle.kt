package com.pagetoon.app.engine

/** User-adjustable strengths, each 0..1. */
data class Adjust(val ink: Float, val detail: Float, val dots: Float, val color: Float)

enum class Tone { COLOR, MANGA, NOIR, SKETCH, NEWSPRINT, DUOTONE }

/**
 * @param line ink line width and [cell] dot spacing, in pixels for a photo whose short side is 1080.
 */
enum class ComicStyle(
    val label: String,
    val tone: Tone,
    val line: Float,
    val cell: Float,
    val saturation: Float,
    val defaults: Adjust,
) {
    CLASSIC("Classic", Tone.COLOR, 1.7f, 11f, 1.35f, Adjust(.55f, .5f, .4f, .5f)),
    POP("Pop", Tone.COLOR, 2.4f, 18f, 1.9f, Adjust(.6f, .2f, .75f, .6f)),
    TOON("Toon", Tone.COLOR, 2.0f, 11f, 1.25f, Adjust(.45f, .35f, 0f, .5f)),
    MANGA("Manga", Tone.MANGA, 1.6f, 9f, 0f, Adjust(.6f, .6f, .6f, .5f)),
    NOIR("Noir", Tone.NOIR, 2.0f, 9f, 0f, Adjust(.5f, .5f, .15f, .5f)),
    SKETCH("Sketch", Tone.SKETCH, 1.3f, 9f, 0f, Adjust(.75f, .8f, .5f, .5f)),
    NEWSPRINT("Newsprint", Tone.NEWSPRINT, 1.7f, 12f, .85f, Adjust(.5f, .45f, .7f, .5f)),
    MIDNIGHT("Midnight", Tone.DUOTONE, 1.9f, 12f, 0f, Adjust(.5f, .45f, .35f, .5f));

    val usesColor get() = saturation > 0f
}
