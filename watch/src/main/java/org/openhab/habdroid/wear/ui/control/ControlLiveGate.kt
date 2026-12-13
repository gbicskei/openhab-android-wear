package org.openhab.habdroid.wear.ui.control

import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.wear.ambient.AmbientLifecycleObserver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** True when a control screen should keep live (SSE) updates running. */
internal fun shouldRunLiveUpdates(started: Boolean, ambient: Boolean): Boolean = started && !ambient

/**
 * Tells a control screen whether its item SSE connection should be open.
 *
 * Active only while the activity is STARTED and the watch is not in ambient mode.
 * Stopping the activity (side button, app switch) closes the connection immediately,
 * and on Wear OS 6 the activity stays resumed in ambient mode, so ambient is tracked
 * separately via [AmbientLifecycleObserver].
 */
class ControlLiveGate(activity: ComponentActivity) {
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    private var started = false
    private var ambient = false

    init {
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                started = true
                publish()
            }

            override fun onStop(owner: LifecycleOwner) {
                started = false
                publish()
            }
        })
        val observer = AmbientLifecycleObserver(
            activity,
            { it.run() },
            object : AmbientLifecycleObserver.AmbientLifecycleCallback {
                override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
                    ambient = true
                    publish()
                }

                override fun onExitAmbient() {
                    ambient = false
                    publish()
                }
            }
        )
        activity.lifecycle.addObserver(observer)
    }

    private fun publish() {
        _active.value = shouldRunLiveUpdates(started, ambient)
    }
}
