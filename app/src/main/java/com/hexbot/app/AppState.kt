package com.hexbot.app

/** Tiny shared flag: is the HexBot screen currently visible? (Android allows launching other apps only then, or with overlay permission.) */
object AppState {
    @Volatile var visible = false
}
