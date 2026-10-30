package com.patreek.drivedash.core.prefs

enum class HomeStyle(val storageKey: String) {
    CARPLAY("carplay"),
    ANDROID_AUTO("android_auto");

    companion object {
        fun fromStorageKey(key: String?): HomeStyle =
            entries.firstOrNull { it.storageKey == key } ?: CARPLAY
    }
}
