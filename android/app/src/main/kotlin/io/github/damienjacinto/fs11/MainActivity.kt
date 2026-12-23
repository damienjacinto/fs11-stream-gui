package io.github.damienjacinto.fs11

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Fs11Theme {
                BrowseScreen(onOpen = ::open)
            }
        }
    }

    private fun open(title: Title) {
        startActivity(if (title.isSeries) SeriesActivity.intent(this, title) else PlayerActivity.intent(this, title.id))
    }
}
