package io.github.tinytom21.jetpad.jetkvm

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import io.github.tinytom21.jetpad.AppLog

/**
 * Writes the phone's own network changes to the debug log (Wi-Fi, mobile data, VPN such as
 * Tailscale), so a dropped link can be matched against what the phone was doing.
 */
class PhoneNetworkLog(context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private var lastSummary: String? = null
    private var lastInterface: String? = null
    private var registered = false

    /** The phone's Wi-Fi signal (dBm) when last seen, or null. */
    @Volatile var signalDbm: Int? = null
        private set

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = AppLog.i(TAG, "Phone network available")
        override fun onLost(network: Network) = AppLog.w(TAG, "Phone network lost")

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            signalDbm = if (Build.VERSION.SDK_INT >= 29) {
                caps.signalStrength.takeIf { it != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED }
            } else null
            val summary = describe(caps)
            if (summary != lastSummary) {
                lastSummary = summary
                AppLog.i(TAG, "Phone network: $summary")
            }
        }

        override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
            val name = lp.interfaceName
            if (name != lastInterface) {
                lastInterface = name
                AppLog.i(TAG, "Phone network interface: $name")
            }
        }
    }

    fun start() {
        if (registered || cm == null) return
        try {
            cm.registerDefaultNetworkCallback(callback)
            registered = true
        } catch (e: Exception) {
            AppLog.w(TAG, "Can't watch the phone's network: ${e.message}")
        }
    }

    fun stop() {
        if (!registered) return
        registered = false
        lastSummary = null
        lastInterface = null
        try {
            cm?.unregisterNetworkCallback(callback)
        } catch (_: Exception) {
        }
    }

    private fun describe(caps: NetworkCapabilities): String {
        val parts = mutableListOf<String>()
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) parts += "VPN"
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) parts += "Wi-Fi"
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) parts += "mobile data"
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) parts += "Ethernet"
        if (parts.isEmpty()) parts += "other"
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) parts += "(no internet check)"
        return parts.joinToString(" + ")
    }

    private companion object {
        const val TAG = "PhoneNet"
    }
}
