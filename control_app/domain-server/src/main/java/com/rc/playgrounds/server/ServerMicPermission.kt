package com.rc.playgrounds.server

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class ServerMicPermission(
    private val activity: AppCompatActivity,
) {
    private var asked = false
    private val launcher = activity.registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            activity.startForegroundService(Intent(activity, ServerForegroundService::class.java))
        }
    }

    fun onResume() {
        val granted = ContextCompat.checkSelfPermission(
            activity,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted || asked) {
            return
        }
        asked = true
        launcher.launch(Manifest.permission.RECORD_AUDIO)
    }
}
