package com.goo.app

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color

object Prefs {
    const val NAME = "goo"

    const val K_RAMP = "ramp_color"
    const val K_EYES = "eyes_color"
    const val K_EYES_STYLE = "eyes_style"
    const val K_BLINK = "blink_rate"
    const val K_SLEEP = "sleep_idle"
    const val K_SQUINT = "squint_drag"
    const val K_FOLLOW = "follows_taps"
    const val K_HAPTICS = "haptics"
    const val K_GRAIN = "grain"
    const val K_STRETCH = "stretch"
    const val K_GIVE = "give"
    const val K_EDGE_MODE = "edge_mode"
    const val K_SIZE = "size_dp"
    const val K_SHOW = "show_on_screen"
    const val K_PAUSE_LOCKED = "pause_when_locked"
    const val K_BLOB_EDGE = "blob_edge"
    const val K_BLOB_POS = "blob_pos"
    const val K_NOTE_X = "note_x"
    const val K_NOTE_Y = "note_y"
    const val K_NOTE_W = "note_w"
    const val K_NOTE_H = "note_h"
    const val K_NOTE_READY = "note_ready"
    const val K_PAGE_COUNT = "page_count"
    const val K_CUR_PAGE = "cur_page"

    const val RAMP_DEFAULT = 0xFF8A6BD8.toInt()
    const val EYES_DEFAULT = 0xFFFFFFFF.toInt()
    const val INK = 0xFF5B4BC4.toInt()

    val RAMP_PRESETS = intArrayOf(0xFF8A6BD8.toInt(), 0xFF5B8DEF.toInt(), 0xFFF06AA8.toInt())
    val EYES_PRESETS = intArrayOf(0xFFFFFFFF.toInt(), 0xFF1D1B26.toInt(), 0xFF8A6BD8.toInt())

    fun sp(ctx: Context): SharedPreferences = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun ramp(p: SharedPreferences) = p.getInt(K_RAMP, RAMP_DEFAULT)
    fun eyes(p: SharedPreferences) = p.getInt(K_EYES, EYES_DEFAULT)
    fun eyeStyle(p: SharedPreferences) = p.getString(K_EYES_STYLE, "round") ?: "round"
    fun blink(p: SharedPreferences) = p.getInt(K_BLINK, 4)
    fun sleep(p: SharedPreferences) = p.getBoolean(K_SLEEP, true)
    fun squint(p: SharedPreferences) = p.getBoolean(K_SQUINT, true)
    fun follow(p: SharedPreferences) = p.getBoolean(K_FOLLOW, true)
    fun haptics(p: SharedPreferences) = p.getBoolean(K_HAPTICS, true)
    fun grain(p: SharedPreferences) = p.getInt(K_GRAIN, 35)
    fun stretch(p: SharedPreferences) = p.getInt(K_STRETCH, 60)
    fun give(p: SharedPreferences) = p.getInt(K_GIVE, 50)
    fun edgeMode(p: SharedPreferences) = p.getString(K_EDGE_MODE, "auto") ?: "auto"
    fun sizeDp(p: SharedPreferences) = p.getInt(K_SIZE, 56)
    fun show(p: SharedPreferences) = p.getBoolean(K_SHOW, false)
    fun pauseLocked(p: SharedPreferences) = p.getBoolean(K_PAUSE_LOCKED, true)
    fun blobEdge(p: SharedPreferences) = p.getString(K_BLOB_EDGE, "right") ?: "right"
    fun blobPos(p: SharedPreferences) = p.getFloat(K_BLOB_POS, 0.5f)
    fun noteReady(p: SharedPreferences) = p.getBoolean(K_NOTE_READY, false)
    fun noteX(p: SharedPreferences) = p.getInt(K_NOTE_X, -1)
    fun noteY(p: SharedPreferences) = p.getInt(K_NOTE_Y, -1)
    fun noteW(p: SharedPreferences) = p.getInt(K_NOTE_W, 0)
    fun noteH(p: SharedPreferences) = p.getInt(K_NOTE_H, 0)
    fun pageCount(p: SharedPreferences) = p.getInt(K_PAGE_COUNT, 1).coerceIn(1, 20)
    fun curPage(p: SharedPreferences) = p.getInt(K_CUR_PAGE, 0).coerceIn(0, pageCount(p) - 1)
    fun pageText(p: SharedPreferences, i: Int) = p.getString("page_$i", "") ?: ""
    fun setPageText(p: SharedPreferences, i: Int, s: String) {
        p.edit().putString("page_$i", s).apply()
    }

    fun lighten(c: Int, f: Float): Int {
        val r = (Color.red(c) + (255 - Color.red(c)) * f).toInt().coerceIn(0, 255)
        val g = (Color.green(c) + (255 - Color.green(c)) * f).toInt().coerceIn(0, 255)
        val b = (Color.blue(c) + (255 - Color.blue(c)) * f).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    fun darken(c: Int, f: Float): Int {
        val r = (Color.red(c) * (1f - f)).toInt().coerceIn(0, 255)
        val g = (Color.green(c) * (1f - f)).toInt().coerceIn(0, 255)
        val b = (Color.blue(c) * (1f - f)).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    fun hex(c: Int): String = String.format("#%06X", 0xFFFFFF and c)
}
