package com.jeiel85.dungsil.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import com.jeiel85.dungsil.core.Book

/** The screens as pictures, for looking at them without a device: `android preview render` draws each of these. */
@Composable
private fun Screen(book: String, ahead: Int = 0, listed: Boolean = false) {
    val sound = remember { object : Sounds { override fun flame(on: Boolean) {}; override fun star(run: Int) {}; override fun bump() {}; override fun landed() {} } }
    MaterialTheme(darkColorScheme(primary = CREAM, onPrimary = Color(0xFF1B2A4E), surface = Color(0xFF16213F), onSurface = CREAM)) {
        Sky(remember { Book(book) }, sound, true, false, {}, {}, ahead, listed)
    }
}

@Preview(name = "ready", widthDp = 360, heightDp = 760) @Composable private fun Ready() = Screen("")
@Preview(name = "flying", widthDp = 360, heightDp = 760) @Composable private fun Flying() = Screen("1;2;18", ahead = 1500)
@Preview(name = "night3", widthDp = 360, heightDp = 760) @Composable private fun Night3() = Screen("1;3;18.20", ahead = 900)
@Preview(name = "dawn", widthDp = 360, heightDp = 760) @Composable private fun Dawn() = Screen("1;4;18.20.22", ahead = 1300)
@Preview(name = "done", widthDp = 360, heightDp = 760) @Composable private fun Done() = Screen("1;1;18", ahead = 99999)
@Preview(name = "nights", widthDp = 360, heightDp = 760) @Composable private fun Listed() = Screen("1;5;18.20.22.30", listed = true)
@Preview(name = "wide", widthDp = 800, heightDp = 380) @Composable private fun Wide() = Screen("1;2;18", ahead = 1500)
@Preview(name = "small", widthDp = 320, heightDp = 480) @Composable private fun Small() = Screen("1;2;18", ahead = 700)
