package com.kapalens.app.engine

/**
 * Original colour recipes.
 *
 * @param low output of black and [high] output of white, per channel (r, g, b)
 * @param mid midtone lift per channel; positive is brighter
 * @param shade colour added to shadows, and [light] to highlights
 */
enum class PhotoFilter(
    val label: String,
    val sat: Float = 1f,
    val contrast: Float = 1f,
    val low: Rgb = Rgb(0f, 0f, 0f),
    val high: Rgb = Rgb(1f, 1f, 1f),
    val mid: Rgb = Rgb(0f, 0f, 0f),
    val shade: Rgb = Rgb(0f, 0f, 0f),
    val light: Rgb = Rgb(0f, 0f, 0f),
) {
    NONE("Original"),

    // Everyday
    DAYLIGHT("Daylight", 1.08f, 1.05f, mid = Rgb(.05f, .045f, .04f)),
    CRISP("Crisp", 1.15f, 1.18f, mid = Rgb(-.01f, .01f, .03f)),
    HONEY("Honey", 1.1f, 1.05f, mid = Rgb(.06f, .025f, -.05f), light = Rgb(.04f, .02f, -.05f)),
    PEACH("Peach", .95f, .96f, Rgb(.05f, .03f, .03f), mid = Rgb(.07f, .02f, .01f), light = Rgb(.03f, 0f, -.02f)),
    PETAL("Petal", .92f, .95f, Rgb(.06f, .03f, .06f), mid = Rgb(.06f, 0f, .05f), light = Rgb(.02f, -.02f, .02f)),
    VIVID("Vivid", 1.28f, 1.22f, mid = Rgb(-.01f, 0f, .01f)),
    AIRY("Airy", .88f, .9f, Rgb(.04f, .05f, .06f), mid = Rgb(.08f, .08f, .09f), light = Rgb(-.02f, 0f, .03f)),
    GOLDEN("Golden", 1.12f, 1.08f, mid = Rgb(.08f, .04f, -.07f), shade = Rgb(.03f, .01f, -.02f), light = Rgb(.06f, .03f, -.06f)),

    // Film
    REEL_100("Reel 100", 1.05f, 1.1f, Rgb(.03f, .035f, .045f), Rgb(1f, .985f, .95f), shade = Rgb(-.01f, .01f, .03f)),
    REEL_400("Reel 400", .9f, 1.12f, Rgb(.05f, .06f, .05f), Rgb(.98f, .97f, .9f), Rgb(.02f, .03f, -.02f)),
    MATINEE("Matinee", 1f, 1.12f, shade = Rgb(-.05f, .015f, .06f), light = Rgb(.07f, .02f, -.06f)),
    FADED("Faded", .72f, .85f, Rgb(.12f, .12f, .13f), Rgb(.95f, .94f, .91f)),
    DUSK("Dusk", .9f, 1.02f, Rgb(.06f, .04f, .1f), mid = Rgb(.03f, -.02f, .04f), light = Rgb(.06f, .01f, -.04f)),
    SLIDE("Slide", 1.22f, 1.16f, Rgb(.02f, .025f, .03f), Rgb(.98f, 1f, 1.02f), shade = Rgb(-.02f, 0f, .02f), light = Rgb(.02f, .01f, -.01f)),
    PORTRAIT("Portrait", .98f, .94f, Rgb(.04f, .03f, .03f), mid = Rgb(.05f, .03f, .01f), light = Rgb(.03f, .015f, -.01f)),
    INSTANT("Instant", .95f, .92f, Rgb(.1f, .09f, .08f), Rgb(1f, .98f, .92f), Rgb(.04f, .02f, -.02f), shade = Rgb(.02f, .03f, .04f), light = Rgb(.03f, .01f, -.03f)),

    // Moody
    HARBOR("Harbor", .78f, 1.12f, mid = Rgb(-.06f, -.01f, .04f), shade = Rgb(-.03f, .01f, .05f)),
    FOREST("Forest", .75f, 1.08f, Rgb(.02f, .04f, .03f), mid = Rgb(-.04f, .01f, -.03f), shade = Rgb(-.02f, .03f, .01f)),
    EMBER("Ember", 1.05f, 1.2f, mid = Rgb(.03f, -.04f, -.09f), shade = Rgb(.04f, 0f, -.01f), light = Rgb(.05f, .02f, -.05f)),
    MIDNIGHT("Midnight", .55f, 1.2f, Rgb(.01f, .02f, .06f), mid = Rgb(-.12f, -.08f, -.01f), shade = Rgb(-.01f, 0f, .06f)),
    FOG("Fog", .7f, .88f, Rgb(.08f, .09f, .1f), Rgb(.94f, .95f, .96f), mid = Rgb(.02f, .02f, .03f), shade = Rgb(-.01f, 0f, .03f)),
    STORM("Storm", .82f, 1.18f, mid = Rgb(-.05f, -.03f, .02f), shade = Rgb(-.02f, 0f, .04f)),

    // Retro
    ATTIC("Attic", .7f, .92f, Rgb(.1f, .07f, .05f), Rgb(1f, .95f, .82f), Rgb(.05f, .02f, -.03f)),
    CASSETTE("Cassette", 1.2f, .98f, Rgb(.1f, .03f, .12f), Rgb(1f, .96f, .92f), Rgb(.03f, -.02f, .04f), light = Rgb(.04f, 0f, -.03f)),
    SEPIA("Sepia", 0f, 1f, Rgb(.09f, .06f, .03f), Rgb(1f, .94f, .8f), Rgb(.09f, .01f, -.09f)),
    BOOTH("Booth", 1.15f, 1.05f, Rgb(.08f, .04f, .02f), Rgb(1f, .97f, .88f), shade = Rgb(.04f, -.01f, -.03f), light = Rgb(.05f, .02f, -.04f)),

    // Black and white
    MONO("Mono", 0f, 1.05f),
    COAL("Coal", 0f, 1.5f, mid = Rgb(-.05f, -.05f, -.05f)),
    SILVER("Silver", 0f, .88f, Rgb(.09f, .095f, .105f), Rgb(.96f, .965f, .97f), Rgb(.04f, .04f, .045f)),
    NEWS("News", 0f, 1.28f, mid = Rgb(-.02f, -.02f, -.02f)),
    PAPER("Paper", 0f, .95f, Rgb(.06f, .055f, .045f), Rgb(.98f, .96f, .92f), Rgb(.03f, .02f, 0f)),
}

data class Rgb(val r: Float, val g: Float, val b: Float)
