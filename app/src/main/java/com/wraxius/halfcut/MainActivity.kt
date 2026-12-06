package com.wraxius.halfcut

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC   // volume keys control the game's sound
        Sfx.init(this)
        setContentView(GameView(this))
        // trace the irregular outlines in the background so the Hard tab opens without a pause
        Thread {
            ITEMS.forEach { it.rings }
            // and draw the thumbnails, so scrolling through the tabs doesn't hitch
            ITEMS.forEach { Art.warm(it.place()) }
        }.start()
    }

    override fun onDestroy() {
        Sfx.release()
        super.onDestroy()
    }
}
