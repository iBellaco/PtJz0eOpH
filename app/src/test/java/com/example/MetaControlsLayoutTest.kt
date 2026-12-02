package com.example

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.RateChangeBadge
import com.example.ui.components.SparklineTrendGraph
import com.example.ui.theme.MyApplicationTheme
import com.example.util.LocalLanguage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MetaControlsLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun graphShowsThreeRealValuesAndIdentifiesDailyReferences() {
        compose.setContent { MyApplicationTheme { CompositionLocalProvider(LocalLanguage provides "es") {
            SparklineTrendGraph(53.0, 1.0, observed24h = 52.0, observed12h = 52.5, dailyReferences = true)
        } } }
        listOf("hace 24h", "hace 12h", "actual", "52.00%", "52.50%", "53.00%")
            .forEach { compose.onNodeWithText(it).assertExists() }
    }

    @Test fun unchangedRateIsNeutralRatherThanFalsePositiveZero() {
        compose.setContent { MyApplicationTheme { CompositionLocalProvider(LocalLanguage provides "es") { RateChangeBadge(0.0) } } }
        compose.onNodeWithText("=").assertExists()
        compose.onNodeWithText("+0.00%", substring = true).assertDoesNotExist()
    }
}
