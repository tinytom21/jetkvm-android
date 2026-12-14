package io.github.tinytom21.jetpad

import android.app.Application
import org.webrtc.PeerConnectionFactory

class JetpadApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReports.install(this)
        // Load WebRTC's native library before anything (video views included) touches it.
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(this).createInitializationOptions()
        )
    }
}
