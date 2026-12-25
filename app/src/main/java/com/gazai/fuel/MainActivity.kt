package com.gazai.fuel

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.gazai.fuel.ui.App

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Android 15 forces edge-to-edge for targetSdk 35; this also makes the status bar icons match the theme.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent) else vm.onRestored()
        setContent {
            val green = Color(0xFF0B6E4F)
            MaterialTheme(
                colorScheme = if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xFF6FD3A8))
                else lightColorScheme(primary = green),
            ) { App(vm) }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.reloadSettings()
        vm.refreshFormDate()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND) return
        // EXTRA_TEXT is a CharSequence: apps that share styled text send a Spanned, which getStringExtra drops.
        val text = i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        @Suppress("DEPRECATION")
        val uri = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.takeIf { isSafeSharedUri(it) }
        vm.handleShared(text, uri)
    }

    /**
     * This activity is exported (launcher + share target), so any app can send it a URI.
     * Only take content:// URIs from other apps' providers: a file:// URI or one pointing at
     * our own FileProvider could trick GazAI into reading its private files and sending them to the AI.
     * Android accepts a user id in front of the authority ("0@com.gazai.fuel.fileprovider") and still
     * resolves it to the same provider, so compare what comes after the last '@'.
     */
    private fun isSafeSharedUri(uri: Uri): Boolean =
        uri.scheme == "content" && uri.authority?.substringAfterLast('@') != "$packageName.fileprovider"
}
