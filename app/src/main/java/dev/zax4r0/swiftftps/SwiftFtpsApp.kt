package dev.zax4r0.swiftftps

import android.app.Application
import dev.zax4r0.swiftftps.data.AppRepository

class SwiftFtpsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Initialize repository & server TLS certificate early
        AppRepository.get(this)
    }
}
