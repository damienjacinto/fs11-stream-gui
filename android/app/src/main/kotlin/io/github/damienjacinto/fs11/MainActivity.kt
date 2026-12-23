package io.github.damienjacinto.fs11

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = COLORS) {
                BrowseScreen(onOpen = ::open)
            }
        }
    }

    private fun open(title: Title) {
        if (title.isSeries) {
            Toast.makeText(this, R.string.series_later, Toast.LENGTH_LONG).show()
        } else {
            startActivity(PlayerActivity.intent(this, title.id))
        }
    }

    private companion object {
        // Same colors as the desktop app
        val COLORS = darkColorScheme(
            primary = Color(0xFFE94560),
            onPrimary = Color.White,
            background = Color(0xFF1A1A2E),
            onBackground = Color(0xFFEEEEEE),
            surface = Color(0xFF16213E),
            onSurface = Color(0xFFEEEEEE),
            surfaceVariant = Color(0xFF0F3460),
            onSurfaceVariant = Color(0xFF99BBBB),
            border = Color.White,
        )
    }
}
