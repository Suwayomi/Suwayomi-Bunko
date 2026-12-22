/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.server

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.diamondedge.logging.logging
import dev.bunko.domain.server.ServerReachability

private val log = logging("DeviceNetwork")

fun ServerReachability.followDeviceNetwork(context: Context) {
    val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
    runCatching {
        connectivity.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    reportReachable()
                }

                override fun onLost(network: Network) {
                    if (connectivity.activeNetwork == null) reportUnreachable()
                }
            },
        )
    }.onFailure { log.warn(it) { "Network callback not registered, relying on request results" } }
}
