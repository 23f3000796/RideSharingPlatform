package com.example.ridesharingapp

import android.content.Context
import android.content.SharedPreferences

/** Phone-only choices. Separate from SessionManager so signing out does not clear them. */
object LocalPrefs {
    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences("raahi_local", Context.MODE_PRIVATE)
    }

    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(v) = prefs.edit().putBoolean("onboarded", v).apply()

    var avatar: Int
        get() = prefs.getInt("avatar", 0)
        set(v) = prefs.edit().putInt("avatar", v).apply()

    var driving: Boolean
        get() = prefs.getBoolean("driving", false)
        set(v) = prefs.edit().putBoolean("driving", v).apply()

    fun string(key: String): String? = prefs.getString(key, null)
    fun putString(key: String, value: String?) = prefs.edit().putString(key, value).apply()

    val avatarBig = intArrayOf(R.drawable.avatar_big_1, R.drawable.avatar_big_2, R.drawable.avatar_big_3, R.drawable.avatar_big_4, R.drawable.avatar_big_5, R.drawable.avatar_big_6)
    val avatarThumb = intArrayOf(R.drawable.avatar_thumb_1, R.drawable.avatar_thumb_2, R.drawable.avatar_thumb_3, R.drawable.avatar_thumb_4, R.drawable.avatar_thumb_5, R.drawable.avatar_thumb_6)
    val avatarHide = intArrayOf(R.drawable.avatar_hide_1, R.drawable.avatar_hide_2, R.drawable.avatar_hide_3, R.drawable.avatar_hide_4, R.drawable.avatar_hide_5, R.drawable.avatar_hide_6)
}
