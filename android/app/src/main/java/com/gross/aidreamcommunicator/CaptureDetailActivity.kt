package com.gross.aidreamcommunicator

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

class CaptureDetailActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Minimal detail view until full port lands
        val view = android.widget.TextView(this).apply {
            text = "Capture detail (stub)"
            textSize = 18f
            setPadding(32, 32, 32, 32)
        }
        setContentView(view)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
