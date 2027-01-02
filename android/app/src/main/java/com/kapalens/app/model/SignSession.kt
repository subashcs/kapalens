package com.kapalens.app.model

const val SIGN_MAX_PAGES = 50
const val SIGN_MAX_PLACEMENTS = 40

data class NormalizedRect(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
) {
    fun clamped(): NormalizedRect {
        val nx = x.coerceIn(0f, 1f)
        val ny = y.coerceIn(0f, 1f)
        val nw = w.coerceIn(0.02f, 1f - nx)
        val nh = h.coerceIn(0.02f, 1f - ny)
        return NormalizedRect(nx, ny, nw, nh)
    }
}

data class SignPlacement(
    val id: String,
    val pageIndex: Int,
    val rect: NormalizedRect,
    val assetPng: ByteArray,
    val printedName: String?,
    val includeDate: Boolean,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SignPlacement) return false
        return id == other.id &&
            pageIndex == other.pageIndex &&
            rect == other.rect &&
            assetPng.contentEquals(other.assetPng) &&
            printedName == other.printedName &&
            includeDate == other.includeDate
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + pageIndex
        result = 31 * result + rect.hashCode()
        result = 31 * result + assetPng.contentHashCode()
        result = 31 * result + (printedName?.hashCode() ?: 0)
        result = 31 * result + includeDate.hashCode()
        return result
    }
}

data class SignSession(
    val pageCount: Int,
    val selectedPage: Int = 0,
    val placements: List<SignPlacement> = emptyList(),
) {
    fun canAddPlacement(): Boolean = placements.size < SIGN_MAX_PLACEMENTS

    fun addPlacement(placement: SignPlacement): SignSession? {
        if (!canAddPlacement()) return null
        if (pageCount <= 0) return null
        if (placement.pageIndex !in 0 until pageCount) return null
        return copy(placements = placements + placement.copy(rect = placement.rect.clamped()))
    }

    fun updatePlacement(placement: SignPlacement): SignSession {
        val idx = placements.indexOfFirst { it.id == placement.id }
        if (idx < 0) return this
        val next = placements.toMutableList()
        next[idx] = placement.copy(rect = placement.rect.clamped())
        return copy(placements = next)
    }

    fun removePlacement(id: String): SignSession =
        copy(placements = placements.filterNot { it.id == id })

    fun withSelectedPage(index: Int): SignSession {
        if (pageCount <= 0) return copy(selectedPage = 0)
        return copy(selectedPage = index.coerceIn(0, pageCount - 1))
    }
}
