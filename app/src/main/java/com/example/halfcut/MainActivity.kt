package com.example.halfcut

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(GameView(this))
        // trace the irregular outlines in the background so the Hard tab opens without a pause
        Thread { ITEMS.forEach { it.rings } }.start()
    }
}
