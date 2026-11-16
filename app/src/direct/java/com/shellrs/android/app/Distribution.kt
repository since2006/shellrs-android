package com.shellrs.android.app

import android.app.Application
import com.shellrs.android.update.DirectUpdates

/** The copy from shellrs.com or GitHub: it updates itself from dl.shellrs.com. */
internal object Distribution {
    fun updates(app: Application, model: AppModel): AppUpdates? = DirectUpdates(app, model)
}
