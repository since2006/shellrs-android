package com.shellrs.android.app

import android.app.Application

/** Google Play's copy: the store updates it, and allows no other way. */
internal object Distribution {
    fun updates(app: Application, model: AppModel): AppUpdates? = null
}
