package com.sonora.music.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.sonora.music.data.YouTubeAccount
import com.sonora.music.ui.theme.SonoraTheme

/**
 * Google's own sign-in page in a WebView. You type your password into Google, not into Sonora.
 * Once Google redirects back to youtube.com, the session cookies are read, encrypted
 * (see YouTubeAccount) and cleared from the WebView.
 */
class LoginActivity : ComponentActivity() {
    private var webView: WebView? = null

    @OptIn(ExperimentalMaterial3Api::class)
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val cookieManager = CookieManager.getInstance()
        cookieManager.removeAllCookies(null) // start from a clean session
        cookieManager.setAcceptCookie(true)

        setContent {
            SonoraTheme {
                var progress by remember { mutableStateOf(0) }
                var host by remember { mutableStateOf("accounts.google.com") }
                BackHandler { if (webView?.canGoBack() == true) webView?.goBack() else finish() }
                Scaffold(
                    topBar = {
                        TopAppBar(
                            navigationIcon = { IconButton(onClick = ::finish) { Icon(Icons.Default.Close, "Cancel") } },
                            title = {
                                Column {
                                    Text("Sign in to YouTube", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "🔒 $host",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                            actions = { Icon(Icons.Default.Lock, null, Modifier.padding(end = 16.dp)) },
                        )
                    },
                ) { padding ->
                    Column(Modifier.padding(padding).fillMaxSize()) {
                        if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { context ->
                                WebView(context).apply {
                                    webView = this
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    cookieManager.setAcceptThirdPartyCookies(this, true)
                                    webChromeClient = object : android.webkit.WebChromeClient() {
                                        override fun onProgressChanged(view: WebView, newProgress: Int) { progress = newProgress }
                                    }
                                    webViewClient = object : WebViewClient() {
                                        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                            host = Uri.parse(url).host.orEmpty()
                                        }
                                        override fun onPageFinished(view: WebView, url: String) = checkSignedIn(url)
                                    }
                                    loadUrl(SIGN_IN_URL)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    private fun checkSignedIn(url: String) {
        val host = Uri.parse(url).host.orEmpty()
        if (!host.endsWith("youtube.com")) return
        val cookieManager = CookieManager.getInstance()
        val cookies = cookieManager.getCookie("https://www.youtube.com") ?: return
        if (!YouTubeAccount.hasSessionCookie(cookies)) return
        YouTubeAccount.saveSession(cookies)
        // The encrypted copy is now the only one.
        cookieManager.removeAllCookies(null)
        cookieManager.flush()
        setResult(RESULT_OK)
        finish()
    }

    override fun onDestroy() {
        webView?.destroy()
        webView = null
        super.onDestroy()
    }

    private companion object {
        const val SIGN_IN_URL =
            "https://accounts.google.com/ServiceLogin?service=youtube&passive=true&continue=https%3A%2F%2Fwww.youtube.com%2F"
    }
}
