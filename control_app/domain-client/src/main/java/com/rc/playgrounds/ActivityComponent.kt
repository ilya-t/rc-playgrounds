package com.rc.playgrounds

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatEditText
import androidx.appcompat.widget.AppCompatTextView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.rc.playgrounds.config.Config
import com.rc.playgrounds.config.view.ConfigView
import com.rc.playgrounds.control.gamepad.GamepadEventEmitter
import com.rc.playgrounds.domain.R
import com.rc.playgrounds.fullscreen.FullscreenView
import com.rc.playgrounds.navigation.NaiveNavigator
import com.rc.playgrounds.presentation.announce.AnnounceView
import com.rc.playgrounds.presentation.lock.LockView
import com.rc.playgrounds.presentation.main.MainView
import com.rc.playgrounds.presentation.overlay.OverlayView
import com.rc.playgrounds.presentation.quickconfig.QuickConfigView
import com.rc.playgrounds.status.view.StatusView
import com.rc.playgrounds.stopwatch.StopwatchView
import com.rc.playgrounds.stream.StreamReceiver
import com.rc.playgrounds.stream.StreamingProcess
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class ActivityComponent(
    private val appComponent: AppComponent,
    private val activity: AppCompatActivity,
    private val streamReceiverFactory: (Config) -> StreamReceiver,
) {
    private val lifecycleScope = activity.lifecycleScope

    init {
        activity.setContentView(R.layout.experiment_activity)
    }
    private val fullscreenView = activity.window.insetsController?.let { insetsController ->
        FullscreenView(
            // TODO: check why only decorView receives insets events
            //  R.id.surface_container will mot notify status bar opening in landscape
//            view = activity.findViewById(R.id.surface_container),
            view = activity.window.decorView,
            insetsController = insetsController,
            scope = lifecycleScope,
            fullscreenStateController = appComponent.fullScreenStateController,
        )
    }
    private val resetButton = activity.findViewById<View>(R.id.reset_button)
    private val saveButton = activity.findViewById<Button>(R.id.save_button)
    private val backButton = activity.findViewById<Button>(R.id.back_button)
    private val okButton = activity.findViewById<Button>(R.id.ok_button)
    private val configInput: AppCompatEditText = activity.findViewById(R.id.config_input)
    private var streamingProcess: StreamingProcess? = null
    private val navigator = NaiveNavigator(activity, appComponent.activeScreenProvider)
    private val mainView = MainView(
        activity = activity,
        mainModel = appComponent.mainModel,
        activeScreenProvider = appComponent.activeScreenProvider,
        scope = lifecycleScope,
    )
    private val configView = ConfigView(
        configInput = configInput,
        okButton = okButton,
        saveButton = saveButton,
        backButton = backButton,
        nextButton = activity.findViewById<Button>(R.id.next_config_button),
        prevButton = activity.findViewById<Button>(R.id.prev_config_button),
        configTitle = activity.findViewById<AppCompatTextView>(R.id.config_name),
        saveErrorView = activity.findViewById<AppCompatTextView>(R.id.save_error),
        scope = activity.lifecycleScope,
        navigator = navigator,
        configModel = appComponent.configModel,
    )
    private val statusView = StatusView(
        textView = activity.findViewById<TextView>(R.id.tv_output),
        text = appComponent.statusModel.text,
        scope = activity.lifecycleScope,
    )
    private val stopwatchView = StopwatchView(
        model = appComponent.stopwatchModel,
        container = activity.findViewById<ViewGroup>(R.id.stopwatch_container),
        stopwatchButton = activity.findViewById<Button>(R.id.stopwatch_button),
        scope = lifecycleScope,
    )
    private val lockView = LockView(
        appComponent.lockModel,
        lifecycleScope,
        appComponent.gamepadEventsByConsumer,
    )

    private val announceView = AnnounceView(
        activity,
        appComponent.announceModel,
        lifecycleScope,
        appComponent.activeScreenProvider,
    )

    private val quickConfigView = QuickConfigView(
        activity,
        appComponent.quickConfigModel,
        lifecycleScope,
        appComponent.gamepadEventsByConsumer,
    )
    private val overlayView = OverlayView(
        appComponent.overlayModel,
        lifecycleScope,
        activity,
    )
    private var gamepadEventEmitter = GamepadEventEmitter(appComponent.gamepadEventStream)

    init {
        appComponent.locationProvider.attach(activity)
        lifecycleScope.launch {
            appComponent.activeConfigProvider
                .configFlow
                .map { it.videoStream?.localCmd(it.env).orEmpty() }
                .distinctUntilChanged()
                .collect {
                    doReset()
                }
        }

        resetButton.setOnClickListener {
            appComponent.mainModel.onScreenClick()
            resetButton.isEnabled = false
            lifecycleScope.launch {
                doReset()
                resetButton.isEnabled = true
            }
        }

        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                appComponent.locationProvider.requestPermission()
            }

            override fun onDestroy(owner: LifecycleOwner) {
                release()
            }
        })
    }

    private suspend fun doReset() {
        release()
        start()
        lifecycleScope.launch {
            // Give a small delay before stream restart on remote
            // so our stream receiver won't miss first frame.
            delay(500L)
            appComponent.streamCmdHash.invalidate()
        }.join()
    }

    private suspend fun start() {
        streamingProcess?.release()
        lifecycleScope.launch {
            val config = appComponent.activeConfigProvider.configFlow.first()
            streamingProcess = StreamingProcess(config, streamReceiverFactory)
            streamingProcess?.start()
            gamepadEventEmitter.restart()
        }.join()
    }

    private fun release() {
        streamingProcess?.release()
        streamingProcess = null
    }

    fun onGenericMotionEvent(event: MotionEvent): Boolean {
        return gamepadEventEmitter.onGenericMotionEvent(event)
    }

    fun onKeyEvent(event: KeyEvent): Boolean {
        return gamepadEventEmitter.onKeyEvent(event)
    }
}
