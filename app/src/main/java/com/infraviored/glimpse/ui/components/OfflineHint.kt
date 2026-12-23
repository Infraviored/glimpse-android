package com.infraviored.glimpse.ui.components

import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.infraviored.glimpse.R
import com.infraviored.glimpse.ui.theme.glimpse

@Composable
private fun rememberOffline(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(ConnectivityManager::class.java) }
    var offline by remember { mutableStateOf(manager.activeNetwork == null) }
    DisposableEffect(manager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                offline = false
            }

            override fun onLost(network: Network) {
                offline = true
            }
        }
        offline = manager.activeNetwork == null
        manager.registerDefaultNetworkCallback(callback)
        onDispose { manager.unregisterNetworkCallback(callback) }
    }
    return offline
}

/** Without a network, what is on screen is what was saved: said once, quietly, above the dock. */
@Composable
fun OfflineHint(notices: Notices, modifier: Modifier = Modifier) {
    // A notice takes the same place
    if (!rememberOffline() || notices.current != null) return
    Text(
        stringResource(R.string.offline_hint),
        style = MaterialTheme.typography.labelLarge,
        color = glimpse.text,
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 150.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(glimpse.raised)
            .border(1.dp, glimpse.line, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}
