package com.pocketcat

import android.content.Context

/** Saved settings: cat size and fur colour. */
object Prefs {
    private const val FILE = "pocket_cat"
    private const val KEY_SIZE = "size"
    private const val KEY_COLOR = "color"

    const val MIN_SIZE = 0.6f
    const val MAX_SIZE = 1.6f

    private fun sp(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun size(ctx: Context): Float = sp(ctx).getFloat(KEY_SIZE, 1f).coerceIn(MIN_SIZE, MAX_SIZE)

    fun setSize(ctx: Context, value: Float) {
        sp(ctx).edit().putFloat(KEY_SIZE, value).apply()
    }

    fun color(ctx: Context): Int = sp(ctx).getInt(KEY_COLOR, 0).coerceIn(0, CatPalette.ALL.size - 1)

    fun setColor(ctx: Context, value: Int) {
        sp(ctx).edit().putInt(KEY_COLOR, value).apply()
    }
}
