package com.shellrs.android.app

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.shellrs.android.R
import java.util.UUID
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The app as it starts on the device, with its own data: the host made here is deleted again,
 * so the hosts already there stay as they were.
 */
@RunWith(AndroidJUnit4::class)
class LaunchTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val name = "Smoke " + UUID.randomUUID().toString().take(8)

    @After
    fun tearDown() = compose.runOnUiThread {
        val model = (app().launch as? Launch.Ready)?.model ?: return@runOnUiThread
        model.hosts.hosts.filter { it.name == name }.forEach(model.hosts::delete)
    }

    @Test
    fun aNewHostShowsInTheList() {
        compose.waitUntil(LAUNCH_MILLIS) { app().launch is Launch.Ready }
        compose.onNodeWithContentDescription(string(R.string.hosts_new)).performClick()
        compose.onNodeWithText(string(R.string.hosts_new_host_menu)).performClick()
        compose.onNode(hasSetTextAction() and hasContentDescription(string(R.string.field_name))).performTextInput(name)
        compose.onNode(hasSetTextAction() and hasContentDescription(string(R.string.host_address))).performTextInput("192.0.2.1")
        compose.onNodeWithText(string(R.string.save)).performClick()
        compose.waitUntil(LAUNCH_MILLIS) { compose.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun app() = compose.activity.application as ShellRSApplication

    private fun string(id: Int) = compose.activity.getString(id)

    private companion object {
        const val LAUNCH_MILLIS = 10_000L
    }
}
