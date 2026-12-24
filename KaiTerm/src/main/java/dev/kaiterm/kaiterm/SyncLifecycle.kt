package dev.kaiterm.kaiterm

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.kaiterm.kaiterm.settings.SettingsViewModel

@Composable
internal fun SyncLifecycle(settings: SettingsViewModel, lifecycle: Lifecycle, onResume: () -> Unit) {
    val context = LocalContext.current
    val currentOnResume by rememberUpdatedState(onResume)
    LaunchedEffect(settings) {
        settings.startAutoSyncChecks()
    }
    DisposableEffect(settings, lifecycle, context) {
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                currentOnResume()
                settings.checkForRemoteSyncUpdates()
            }
        }
        lifecycle.addObserver(lifecycleObserver)
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                settings.checkForRemoteSyncUpdates()
            }
        }
        connectivityManager.registerDefaultNetworkCallback(networkCallback)
        onDispose {
            lifecycle.removeObserver(lifecycleObserver)
            connectivityManager.unregisterNetworkCallback(networkCallback)
        }
    }
}
