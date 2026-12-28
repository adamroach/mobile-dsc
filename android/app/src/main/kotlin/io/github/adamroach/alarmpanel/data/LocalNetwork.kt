package io.github.adamroach.alarmpanel.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import io.github.adamroach.alarmpanel.panel.ServerAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException

/** Android 17's permission to connect to devices on the local network. */
interface LocalNetwork {
    /** Whether [address] can't be reached unless the person allows it. */
    suspend fun isNeededFor(address: ServerAddress): Boolean

    companion object {
        /** Asked for only where Android has it. */
        @SuppressLint("InlinedApi")
        const val PERMISSION = Manifest.permission.ACCESS_LOCAL_NETWORK
    }
}

class AndroidLocalNetwork(private val context: Context) : LocalNetwork {
    private val isAllowed: Boolean
        get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN ||
            context.checkSelfPermission(LocalNetwork.PERMISSION) == PackageManager.PERMISSION_GRANTED

    override suspend fun isNeededFor(address: ServerAddress): Boolean =
        !isAllowed && (address.isLocal || resolvesLocally(address.url.host))

    /** A public name can also lead to a server at home. */
    private suspend fun resolvesLocally(host: String): Boolean = withContext(Dispatchers.IO) {
        try {
            InetAddress.getAllByName(host).any { it.isSiteLocalAddress || it.isLinkLocalAddress || it.isUniqueLocal }
        } catch (_: UnknownHostException) {
            false
        }
    }

    /** fc00::/7, IPv6's private addresses. */
    private val InetAddress.isUniqueLocal: Boolean
        get() = this is Inet6Address && address[0].toInt() and 0xfe == 0xfc
}
