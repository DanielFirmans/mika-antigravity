package com.wangzan101.mika.localai

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracks real-time internet reachability so Mika can switch cleanly to offline Local AI
 * without burning cloud retries when no network is available.
 */
class NetworkMonitor(context: Context) {
    private val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val _isOnline = MutableStateFlow(computeOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    init {
        val manager = cm
        if (manager != null) {
            runCatching {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                manager.registerNetworkCallback(
                    request,
                    object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) {
                            _isOnline.value = computeOnline()
                        }

                        override fun onLost(network: Network) {
                            _isOnline.value = computeOnline()
                        }

                        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                            _isOnline.value = computeOnline()
                        }
                    },
                )
            }
        }
    }

    private fun computeOnline(): Boolean {
        val manager = cm ?: return true
        return runCatching {
            val net = manager.activeNetwork ?: return false
            val caps = manager.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.getOrDefault(true)
    }
}
