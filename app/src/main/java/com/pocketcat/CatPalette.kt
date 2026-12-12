package com.pocketcat

/** Fur colours. Index order must match the radio buttons in activity_main.xml. */
data class CatPalette(
    val fur: Int,
    val stripe: Int,
    val light: Int,    // belly, muzzle
    val outline: Int,
    val eye: Int,
    val feature: Int,  // closed eyes and mouth (must show on the fur)
    val whisker: Int,
) {
    companion object {
        val GINGER = CatPalette(
            fur = 0xFFF4A259.toInt(), stripe = 0xFFD9792B.toInt(), light = 0xFFFFE6C4.toInt(),
            outline = 0xFF5A3A22.toInt(), eye = 0xFF4E9A3E.toInt(), feature = 0xFF5A3A22.toInt(),
            whisker = 0x995A3A22.toInt(),
        )
        val GREY = CatPalette(
            fur = 0xFF9AA3AD.toInt(), stripe = 0xFF6E7781.toInt(), light = 0xFFE9EDF1.toInt(),
            outline = 0xFF2F3740.toInt(), eye = 0xFFE0A526.toInt(), feature = 0xFF2F3740.toInt(),
            whisker = 0x992F3740.toInt(),
        )
        val BLACK = CatPalette(
            fur = 0xFF34302F.toInt(), stripe = 0xFF23201F.toInt(), light = 0xFF55504E.toInt(),
            outline = 0xFF0E0D0D.toInt(), eye = 0xFFE8D23A.toInt(), feature = 0xFFCFC6C2.toInt(),
            whisker = 0xCCCFC6C2.toInt(),
        )
        val CREAM = CatPalette(
            fur = 0xFFF7EBDD.toInt(), stripe = 0xFFE2C9AC.toInt(), light = 0xFFFFFFFF.toInt(),
            outline = 0xFF6B5444.toInt(), eye = 0xFF4A7FC1.toInt(), feature = 0xFF6B5444.toInt(),
            whisker = 0x996B5444.toInt(),
        )
        val ALL = listOf(GINGER, GREY, BLACK, CREAM)
    }
}
