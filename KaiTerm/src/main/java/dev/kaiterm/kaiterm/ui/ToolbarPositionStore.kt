package dev.kaiterm.kaiterm.ui

import android.content.Context

class ToolbarPositionStore(context: Context) {
    private val preferences = context.getSharedPreferences("kaiterm_toolbar_position", Context.MODE_PRIVATE)

    fun position(): Pair<Float, Float>? {
        if (!preferences.contains(KEY_X) || !preferences.contains(KEY_Y)) return null
        return preferences.getFloat(KEY_X, DEFAULT_X) to preferences.getFloat(KEY_Y, DEFAULT_Y)
    }

    fun savePosition(fractionX: Float, fractionY: Float) {
        preferences.edit()
            .putFloat(KEY_X, fractionX.coerceIn(0f, 1f))
            .putFloat(KEY_Y, fractionY.coerceIn(0f, 1f))
            .apply()
    }

    private companion object {
        const val KEY_X = "x"
        const val KEY_Y = "y"
        const val DEFAULT_X = 1f
        const val DEFAULT_Y = 0f
    }
}
