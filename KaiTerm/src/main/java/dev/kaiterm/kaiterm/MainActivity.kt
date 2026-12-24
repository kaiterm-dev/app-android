package dev.kaiterm.kaiterm

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import dev.kaiterm.kaiterm.ui.BootloaderBlockedScreen
import dev.kaiterm.kaiterm.ui.theme.KaiTermTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (!BuildConfig.SCREENSHOT_BUILD) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (isBootloaderUnlocked()) {
            setContent { KaiTermTheme { BootloaderBlockedScreen() } }
            return
        }
        // Ask before the first terminal starts the foreground service so its notification is visible, and
        // before the first connection, since Android 17 blocks LAN hosts without the local network permission.
        val missingPermissions = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) add(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missingPermissions.isNotEmpty()) {
            registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
                .launch(missingPermissions.toTypedArray())
        }
        setContent { KaiTermContent(this) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // The activity is no longer recreated when the system switches between light and dark, so the system bars are restyled here.
        enableEdgeToEdge()
    }
}
