package com.yeobaek

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.os.Looper
import com.yeobaek.core.network.AndroidNetworkMonitor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.LooperMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowConnectivityManager
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
class AndroidNetworkMonitorTest {
    @Test
    @Config(sdk = [24, 25])
    fun legacyConnectionIsValidatedAfterOnAvailableWithoutAnotherCallback() {
        withMonitor { monitor, callback ->
            val manager = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
            val network = activeNetwork(ConnectivityManager.TYPE_WIFI)
            shadowOf(manager).setNetworkCapabilities(network, validatedInternet())

            callback.onAvailable(network)

            assertFalse(monitor.isConnected.value)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(monitor.isConnected.value)
        }
    }

    @Test
    @Config(sdk = [24, 25])
    fun legacyConnectionStillRequiresBothInternetAndValidation() {
        withMonitor { monitor, callback ->
            val manager = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
            val network = activeNetwork(ConnectivityManager.TYPE_WIFI)
            for (capabilities in listOf(
                null,
                capabilities(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                capabilities(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            )) {
                shadowOf(manager).setNetworkCapabilities(network, capabilities)
                callback.onAvailable(network)
                shadowOf(Looper.getMainLooper()).idle()
                assertFalse(monitor.isConnected.value)
            }

            callback.onCapabilitiesChanged(network, validatedInternet())
            assertTrue(monitor.isConnected.value)
        }
    }

    @Test
    @Config(sdk = [24, 25])
    fun legacyLookupCannotRestoreALostConnection() {
        withMonitor { monitor, callback ->
            val manager = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
            val network = activeNetwork(ConnectivityManager.TYPE_WIFI)
            shadowOf(manager).setNetworkCapabilities(network, validatedInternet())
            callback.onAvailable(network)
            callback.onLost(network)

            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(monitor.isConnected.value)
        }
    }

    @Test
    @Config(sdk = [24, 25])
    fun legacyLookupDoesNotPublishCapabilitiesForADifferentDefaultNetwork() {
        withMonitor { monitor, callback ->
            val manager = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
            val oldNetwork = activeNetwork(ConnectivityManager.TYPE_WIFI)
            callback.onAvailable(oldNetwork)
            val newNetwork = activeNetwork(ConnectivityManager.TYPE_MOBILE)
            shadowOf(manager).setNetworkCapabilities(newNetwork, validatedInternet())

            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(monitor.isConnected.value)
        }
    }

    @Test
    @Config(sdk = [24, 25])
    fun queuedLegacyLookupCannotClearANewerDefaultConnection() {
        withMonitor { monitor, callback ->
            val manager = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
            val oldNetwork = activeNetwork(ConnectivityManager.TYPE_WIFI)
            callback.onAvailable(oldNetwork)
            val newNetwork = activeNetwork(ConnectivityManager.TYPE_MOBILE)
            callback.onAvailable(newNetwork)
            callback.onCapabilitiesChanged(newNetwork, validatedInternet())
            shadowOf(manager).setNetworkCapabilities(newNetwork, capabilities())

            shadowOf(Looper.getMainLooper()).runOneTask()

            assertTrue(monitor.isConnected.value)
        }
    }

    @Test
    @Config(sdk = [24, 25], shadows = [NetworkSwitchDuringLookup::class])
    fun legacyLookupDiscardsItsResultIfTheNetworkChangesDuringTheRead() {
        withMonitor { monitor, callback ->
            val manager = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
            val connectivity = Shadow.extract<NetworkSwitchDuringLookup>(manager)
            val oldNetwork = activeNetwork(ConnectivityManager.TYPE_WIFI)
            connectivity.setNetworkCapabilities(oldNetwork, capabilities())
            callback.onAvailable(oldNetwork)
            connectivity.onCapabilitiesRead = {
                val newNetwork = activeNetwork(ConnectivityManager.TYPE_MOBILE)
                callback.onAvailable(newNetwork)
                callback.onCapabilitiesChanged(newNetwork, validatedInternet())
            }

            shadowOf(Looper.getMainLooper()).runOneTask()

            assertTrue(monitor.isConnected.value)
        }
    }

    @Test
    @Config(sdk = [24, 25])
    fun closingMonitorDiscardsQueuedLegacyLookup() {
        withMonitor { monitor, callback ->
            val manager = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
            val network = activeNetwork(ConnectivityManager.TYPE_WIFI)
            shadowOf(manager).setNetworkCapabilities(network, validatedInternet())
            callback.onAvailable(network)
            monitor.close()

            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(monitor.isConnected.value)
            assertTrue(shadowOf(manager).networkCallbacks.isEmpty())
        }
    }

    @Test
    @Config(sdk = [26, 35])
    fun modernConnectionStillWaitsForTheCapabilityCallback() {
        withMonitor { monitor, callback ->
            val manager = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
            val network = activeNetwork(ConnectivityManager.TYPE_WIFI)
            shadowOf(manager).setNetworkCapabilities(network, validatedInternet())
            callback.onAvailable(network)
            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(monitor.isConnected.value)
            callback.onCapabilitiesChanged(network, validatedInternet())
            assertTrue(monitor.isConnected.value)
        }
    }

    @Test
    fun waitsForValidatedInternetAndClearsStateWhenDefaultNetworkIsLost() {
        withMonitor { monitor, callback ->
            val network = ShadowNetwork.newInstance(1)
            callback.onAvailable(network)
            assertFalse(monitor.isConnected.value)
            callback.onCapabilitiesChanged(
                network,
                capabilities(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            )
            assertFalse(monitor.isConnected.value)
            callback.onCapabilitiesChanged(network, validatedInternet())
            assertTrue(monitor.isConnected.value)
            callback.onLost(network)
            assertFalse(monitor.isConnected.value)
        }
    }

    @Test
    fun oldNetworkCallbacksCannotClearTheNewDefaultConnection() {
        withMonitor { monitor, callback ->
            val oldNetwork = ShadowNetwork.newInstance(1)
            val newNetwork = ShadowNetwork.newInstance(2)
            callback.onAvailable(oldNetwork)
            callback.onCapabilitiesChanged(oldNetwork, validatedInternet())
            callback.onAvailable(newNetwork)
            callback.onCapabilitiesChanged(newNetwork, validatedInternet())

            callback.onLost(oldNetwork)
            callback.onCapabilitiesChanged(oldNetwork, NetworkCapabilities())

            assertTrue(monitor.isConnected.value)
        }
    }

    @Test
    fun closeUnregistersCallbackOnceAndIgnoresLateConnectionEvents() {
        withMonitor { monitor, callback ->
            val manager = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
            monitor.close()
            monitor.close()
            val network = ShadowNetwork.newInstance(1)
            callback.onAvailable(network)
            callback.onCapabilitiesChanged(network, validatedInternet())

            assertFalse(monitor.isConnected.value)
            assertTrue(shadowOf(manager).networkCallbacks.isEmpty())
        }
    }

    private fun validatedInternet(): NetworkCapabilities = capabilities(
        NetworkCapabilities.NET_CAPABILITY_INTERNET,
        NetworkCapabilities.NET_CAPABILITY_VALIDATED,
    )

    private fun capabilities(vararg capabilities: Int): NetworkCapabilities =
        ShadowNetworkCapabilities.newInstance().also { networkCapabilities ->
            capabilities.forEach { shadowOf(networkCapabilities).addCapability(it) }
        }

    private fun activeNetwork(type: Int) =
        RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java).let { manager ->
            shadowOf(manager).setActiveNetworkInfo(
                ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED, type, 0, true, true),
            )
            requireNotNull(manager.activeNetwork)
        }

    private fun withMonitor(block: (AndroidNetworkMonitor, ConnectivityManager.NetworkCallback) -> Unit) {
        val context = RuntimeEnvironment.getApplication()
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val monitor = AndroidNetworkMonitor(context)
        try {
            assertEquals(1, shadowOf(manager).networkCallbacks.size)
            block(monitor, shadowOf(manager).networkCallbacks.single())
        } finally {
            monitor.close()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}

@Implements(ConnectivityManager::class)
class NetworkSwitchDuringLookup : ShadowConnectivityManager() {
    var onCapabilitiesRead: (() -> Unit)? = null

    @Implementation
    override fun getNetworkCapabilities(network: Network): NetworkCapabilities? {
        val capabilities = super.getNetworkCapabilities(network)
        val action = onCapabilitiesRead
        onCapabilitiesRead = null
        action?.invoke()
        return capabilities
    }
}
