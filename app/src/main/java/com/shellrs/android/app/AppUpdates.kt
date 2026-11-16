package com.shellrs.android.app

import android.app.Application
import androidx.compose.runtime.Composable

/**
 * What a distribution adds beyond the app itself: the copy from shellrs.com updates itself from
 * dl.shellrs.com, Google Play's updates through the store and has none of this (see
 * [Distribution] in each flavor's sources).
 */
interface AppUpdates {
    /** Whether a newer version waits for the user: a dot on the settings, as sync's attention. */
    val attention: Boolean

    /** The app came to the foreground: time to look again, at most every few hours. */
    fun cameForward()

    /** The row under 关于 in the settings: checking, and what it found. */
    @Composable
    fun SettingsItem()

    /** What a newer version found says, once, over whatever shows. */
    @Composable
    fun Notice()

    companion object {
        /** This distribution's, for the app's model; none from Google Play. */
        fun of(app: Application, model: AppModel): AppUpdates? = Distribution.updates(app, model)
    }
}
