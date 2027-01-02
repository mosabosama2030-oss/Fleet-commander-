package com.mosaabai.fleetcommander

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import com.mosaabai.fleetcommander.ui.FleetCommanderApp
import com.mosaabai.fleetcommander.ui.ScreenFailureFrame

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val failureFrame = ScreenFailureFrame(this)
        failureFrame.setContentFactory {
            ComposeView(this).apply {
                setContent { FleetCommanderApp() }
            }
        }
        setContentView(failureFrame)
    }
}
