package com.hypereffects.app.island

enum class CutStyle { PILL, NOTCH, HOLE }
enum class Finish(val id: String, val label: String) { BLACK("black", "Black"), GLASS("glass", "Glass"), RIM("rim", "Rim"), GLOW("glow", "Glow") }

/** Sizes in dp of the resting island. They are drawn to look like each phone, not measured from it. */
class Shape(val id: String, val name: String, val style: CutStyle, val width: Float, val height: Float, val top: Float)

class IslandStyle(val shape: Shape, val finish: Finish) {
    val id = "${shape.id}:${finish.id}"
    val name = "${shape.name}, ${finish.label}"
}

object IslandStyles {
    val shapes = listOf(
        Shape("ip18pro", "iPhone 18 Pro", CutStyle.PILL, 82f, 34f, 11f),
        Shape("ip18promax", "iPhone 18 Pro Max", CutStyle.PILL, 86f, 35f, 12f),
        Shape("ip17", "iPhone 17", CutStyle.PILL, 120f, 35f, 11f),
        Shape("ip17air", "iPhone Air", CutStyle.PILL, 118f, 35f, 16f),
        Shape("ip17pro", "iPhone 17 Pro", CutStyle.PILL, 122f, 36f, 13f),
        Shape("ip17promax", "iPhone 17 Pro Max", CutStyle.PILL, 126f, 36f, 13f),
        Shape("ip16", "iPhone 16", CutStyle.PILL, 124f, 36f, 11f),
        Shape("ip16pro", "iPhone 16 Pro", CutStyle.PILL, 124f, 36f, 12f),
        Shape("ip15", "iPhone 15", CutStyle.PILL, 125f, 37f, 11f),
        Shape("ip14pro", "iPhone 14 Pro", CutStyle.PILL, 126f, 37f, 11f),
        Shape("ip16e", "iPhone 16e notch", CutStyle.NOTCH, 162f, 33f, 0f),
        Shape("ip14", "iPhone 14 notch", CutStyle.NOTCH, 162f, 33f, 0f),
        Shape("ip13", "iPhone 13 notch", CutStyle.NOTCH, 162f, 34f, 0f),
        Shape("ip13mini", "iPhone 13 mini notch", CutStyle.NOTCH, 156f, 34f, 0f),
        Shape("ip12", "iPhone 12 notch", CutStyle.NOTCH, 209f, 32f, 0f),
        Shape("ip12mini", "iPhone 12 mini notch", CutStyle.NOTCH, 196f, 34f, 0f),
        Shape("ip11", "iPhone 11 notch", CutStyle.NOTCH, 209f, 32f, 0f),
        Shape("ip11pro", "iPhone 11 Pro notch", CutStyle.NOTCH, 209f, 30f, 0f),
        Shape("ipxr", "iPhone XR notch", CutStyle.NOTCH, 230f, 33f, 0f),
        Shape("ipxsmax", "iPhone XS Max notch", CutStyle.NOTCH, 209f, 30f, 0f),
        Shape("ipx", "iPhone X notch", CutStyle.NOTCH, 209f, 30f, 0f),
        Shape("drop", "Water drop notch", CutStyle.NOTCH, 76f, 30f, 0f),
        Shape("hole", "Punch hole", CutStyle.HOLE, 30f, 30f, 8f),
        Shape("holewide", "Twin camera pill", CutStyle.HOLE, 58f, 30f, 8f),
        Shape("mini", "Tiny pill", CutStyle.PILL, 64f, 24f, 8f),
        Shape("bar", "Wide bar", CutStyle.PILL, 180f, 34f, 8f),
    )

    val all: List<IslandStyle> = shapes.flatMap { s -> Finish.entries.map { IslandStyle(s, it) } }

    fun find(id: String): IslandStyle = all.firstOrNull { it.id == id } ?: all.first { it.id == "ip17pro:black" }
}
