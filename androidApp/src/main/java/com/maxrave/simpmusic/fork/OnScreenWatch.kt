/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.maxrave.domain.data.player.AppOnScreen

/** Tells [AppOnScreen] whether the app is seen, so that no loop is searched for with the screen off. */
internal object OnScreenWatch : Application.ActivityLifecycleCallbacks {
    /** The screens that are seen. Only the main thread counts them. */
    private var started = 0

    /** Before the first screen opens: the player may run without one. */
    fun watch(app: Application) {
        AppOnScreen.set(false)
        app.registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityStarted(activity: Activity) {
        if (++started == 1) AppOnScreen.set(true)
    }

    override fun onActivityStopped(activity: Activity) {
        started = (started - 1).coerceAtLeast(0)
        // A turned phone stops the screen only to start it anew.
        if (started == 0 && !activity.isChangingConfigurations) AppOnScreen.set(false)
    }

    override fun onActivityCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(
        activity: Activity,
        outState: Bundle,
    ) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
