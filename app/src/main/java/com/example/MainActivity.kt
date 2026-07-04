package com.example

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import android.webkit.HttpAuthHandler
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) { innerPadding ->
                    SocialShortcutsScreen(
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }
}

data class ShortcutItem(
    val id: String,
    val title: String,
    val category: String,
    val url: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val isFacebook: Boolean,
    val colors: List<Color>
)

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocialShortcutsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    
    // Default base URL
    val homeUrl = "https://limited.facebook.com"
    
    // State management
    var webView: WebView? by remember { mutableStateOf(null) }
    var currentUrl by remember { mutableStateOf(homeUrl) }
    var isLoading by remember { mutableStateOf(true) }
    var loadingProgress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }

    // SharedPreferences for persistent Proxy configuration
    val sharedPrefs = remember { context.getSharedPreferences("ProxySettings", android.content.Context.MODE_PRIVATE) }
    
    var proxyEnabled by remember { mutableStateOf(sharedPrefs.getBoolean("proxy_enabled", false)) }
    var proxyType by remember { mutableStateOf(sharedPrefs.getString("proxy_type", "HTTP") ?: "HTTP") }
    var proxyServer by remember { mutableStateOf(sharedPrefs.getString("proxy_server", "change5.owlproxy.com") ?: "change5.owlproxy.com") }
    var proxyPort by remember { mutableStateOf(sharedPrefs.getString("proxy_port", "7777") ?: "7777") }
    var proxyUsername by remember { mutableStateOf(sharedPrefs.getString("proxy_username", "dZc6X71Yd220_custom_zone_BD") ?: "dZc6X71Yd220_custom_zone_BD") }
    var proxyPassword by remember { mutableStateOf(sharedPrefs.getString("proxy_password", "4807768") ?: "4807768") }

    var showProxyDialog by remember { mutableStateOf(false) }

    // Manual URL Search and Editing States
    var isEditingUrl by remember { mutableStateOf(false) }
    var editUrlText by remember { mutableStateOf("") }

    // Apply Proxy to WebView
    fun applyProxy(enabled: Boolean, type: String, server: String, port: String) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            android.widget.Toast.makeText(context, "Proxy not supported on this device version", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        if (enabled && server.trim().isNotEmpty() && port.trim().isNotEmpty()) {
            val s = server.trim()
            val p = port.trim()
            val scheme = if (type.uppercase() == "SOCKS5") "socks5://" else "http://"
            val proxyUrl = if (s.startsWith("socks5://") || s.startsWith("socks://") || s.startsWith("http://") || s.startsWith("https://")) {
                "$s:$p"
            } else {
                "$scheme$s:$p"
            }
            
            val proxyConfig = ProxyConfig.Builder()
                .addProxyRule(proxyUrl)
                .build()
            
            try {
                ProxyController.getInstance().setProxyOverride(proxyConfig, { executor ->
                    executor.run()
                }, {
                    android.util.Log.d("ProxySettings", "Proxy successfully applied: $proxyUrl")
                })
            } catch (e: Exception) {
                e.printStackTrace()
            }
        } else {
            try {
                ProxyController.getInstance().clearProxyOverride({ executor ->
                    executor.run()
                }, {
                    android.util.Log.d("ProxySettings", "Proxy successfully cleared")
                })
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // Auto-apply proxy configuration on initial compose launch or dynamic enable toggle
    LaunchedEffect(proxyEnabled, proxyType) {
        applyProxy(proxyEnabled, proxyType, proxyServer, proxyPort)
    }

    // Helper to sanitize search term or manually typed URLs
    fun cleanAndLoadUrl(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return "https://limited.facebook.com"
        
        // Check if it's a valid URL
        val isUrl = trimmed.startsWith("http://") || 
                    trimmed.startsWith("https://") || 
                    (trimmed.contains(".") && !trimmed.contains(" ") && trimmed.length > 3)
        
        return if (isUrl) {
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "https://$trimmed"
            }
        } else {
            // Search query on Google
            try {
                val encodedQuery = java.net.URLEncoder.encode(trimmed, "UTF-8")
                "https://www.google.com/search?q=$encodedQuery"
            } catch (e: Exception) {
                "https://www.google.com/search?q=$trimmed"
            }
        }
    }

    // Shortcuts defined by the user (only Facebook) with distinct beautiful colors
    val shortcuts = remember {
        listOf(
            ShortcutItem(
                id = "fb_2fa",
                title = "Two-Factor Auth",
                category = "Facebook",
                url = "https://accountscenter.facebook.com/password_and_security/two_factor",
                icon = Icons.Default.Security,
                isFacebook = true,
                colors = listOf(Color(0xFF11998E), Color(0xFF38EF7D)) // Emerald/Teal Green
            ),
            ShortcutItem(
                id = "fb_contact",
                title = "Contact Info",
                category = "Facebook",
                url = "https://accountscenter.facebook.com/youraccount/contact_points/",
                icon = Icons.Default.Contacts,
                isFacebook = true,
                colors = listOf(Color(0xFFFF512F), Color(0xFFDD2476)) // Orange/Red/Pink Sunset
            ),
            ShortcutItem(
                id = "fb_pwd",
                title = "Password Change",
                category = "Facebook",
                url = "https://accountscenter.facebook.com/password_and_security/password_change",
                icon = Icons.Default.VpnKey,
                isFacebook = true,
                colors = listOf(Color(0xFF8A2387), Color(0xFFE94057)) // Purple/Rose
            ),
            ShortcutItem(
                id = "fb_login",
                title = "Login Activity",
                category = "Facebook",
                url = "https://accountscenter.facebook.com/password_and_security/login_activity",
                icon = Icons.Default.Devices,
                isFacebook = true,
                colors = listOf(Color(0xFF00C6FF), Color(0xFF0072FF)) // Ocean Blue
            ),
            ShortcutItem(
                id = "fb_personal",
                title = "Personal Details",
                category = "Facebook",
                url = "https://accountscenter.facebook.com/personal_details",
                icon = Icons.Default.Person,
                isFacebook = true,
                colors = listOf(Color(0xFFF214D1), Color(0xFF7F00FF)) // Purple/Neon Pink
            )
        )
    }

    // Handle back button press inside the app to navigate backward in webview history
    BackHandler(enabled = canGoBack) {
        webView?.goBack()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // App Header & Branding Block
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f),
                            Color.Transparent
                        )
                    )
                )
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "ARAFAT",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    ),
                    color = MaterialTheme.colorScheme.primary
                )

                // 4 Logo-only Buttons with distinct vibrant colors & subtle bounce click animation (no performance heavy glow)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Button 1: Copy Full Cookies (Vibrant Green)
                    AnimatedIconButton(
                        onClick = {
                            val cookieManager = android.webkit.CookieManager.getInstance()
                            val fullCookie = cookieManager.getCookie(currentUrl) ?: ""
                            if (fullCookie.isNotEmpty()) {
                                copyToClipboard(context, fullCookie, "Full Cookies")
                            } else {
                                android.widget.Toast.makeText(context, "No cookies found. Please login first!", android.widget.Toast.LENGTH_LONG).show()
                            }
                        },
                        backgroundColor = Color(0xFF2E7D32),
                        modifier = Modifier.size(36.dp),
                        testTag = "btn_copy_cookies"
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy Full Cookies",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    // Button 2: Copy c_user ID (Vibrant Blue)
                    AnimatedIconButton(
                        onClick = {
                            val cookieManager = android.webkit.CookieManager.getInstance()
                            val fullCookie = cookieManager.getCookie(currentUrl) ?: ""
                            val cUser = getCUserFromCookie(fullCookie)
                            if (cUser != null) {
                                copyToClipboard(context, cUser, "c_user ID")
                            } else {
                                android.widget.Toast.makeText(context, "c_user not found. Please log in!", android.widget.Toast.LENGTH_LONG).show()
                            }
                        },
                        backgroundColor = Color(0xFF1565C0),
                        modifier = Modifier.size(36.dp),
                        testTag = "btn_copy_uid"
                    ) {
                        Icon(
                            imageVector = Icons.Default.Fingerprint,
                            contentDescription = "Copy c_user ID",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    // Button 3: Clear all cookies and site data & Reload (Vibrant Red)
                    AnimatedIconButton(
                        onClick = {
                            val cookieManager = android.webkit.CookieManager.getInstance()
                            cookieManager.removeAllCookies {
                                webView?.clearCache(true)
                                webView?.clearHistory()
                                webView?.clearFormData()
                                webView?.loadUrl(homeUrl)
                                android.widget.Toast.makeText(context, "Cookies & Data cleared!", android.widget.Toast.LENGTH_SHORT).show()
                            }
                            cookieManager.flush()
                        },
                        backgroundColor = Color(0xFFD32F2F),
                        modifier = Modifier.size(36.dp),
                        testTag = "btn_clear_data"
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteForever,
                            contentDescription = "Clear Cookies and Site Data",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    // Button 4: Home / Reset to limited.facebook.com (Vibrant Orchid Purple)
                    AnimatedIconButton(
                        onClick = {
                            webView?.loadUrl(homeUrl)
                        },
                        backgroundColor = Color(0xFF6A1B9A),
                        modifier = Modifier.size(36.dp),
                        testTag = "home_button"
                    ) {
                        Icon(
                            imageVector = Icons.Default.Home,
                            contentDescription = "Load Limited Facebook",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    // Button 5: SOCKS5 Proxy Configuration & Status (Vibrant Orange / Success Green)
                    AnimatedIconButton(
                        onClick = {
                            showProxyDialog = true
                        },
                        backgroundColor = if (proxyEnabled) Color(0xFF43A047) else Color(0xFFE65100),
                        modifier = Modifier.size(36.dp),
                        testTag = "proxy_button"
                    ) {
                        Icon(
                            imageVector = Icons.Default.VpnLock,
                            contentDescription = "Configure Proxy",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Horizontal Shortcuts Row (No scrolling, fits on one screen, logo only)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
        ) {
            Text(
                text = "FACEBOOK SHORTCUTS:",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp
                ),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                shortcuts.forEach { shortcut ->
                    val bgGradient = Brush.linearGradient(
                        colors = shortcut.colors
                    )

                    AnimatedGradientShortcutButton(
                        onClick = {
                            webView?.loadUrl(shortcut.url)
                        },
                        bgGradient = bgGradient,
                        modifier = Modifier.size(52.dp),
                        testTag = "shortcut_${shortcut.id}"
                    ) {
                        Icon(
                            imageVector = shortcut.icon,
                            contentDescription = shortcut.title,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }

        // Navigation Controllers & Status Bar
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Back Button (Compact 30.dp)
                IconButton(
                    onClick = { webView?.goBack() },
                    enabled = canGoBack,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (canGoBack) Color(0xFF0288D1) else Color.LightGray.copy(alpha = 0.4f))
                        .testTag("webview_back")
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Forward Button (Compact 30.dp)
                IconButton(
                    onClick = { webView?.goForward() },
                    enabled = canGoForward,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (canGoForward) Color(0xFF43A047) else Color.LightGray.copy(alpha = 0.4f))
                        .testTag("webview_forward")
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowForward,
                        contentDescription = "Forward",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Reload Button (Compact 30.dp)
                IconButton(
                    onClick = { webView?.reload() },
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF5E35B1))
                        .testTag("webview_reload")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reload",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Current Domain Indicator / Interactive Search Address Bar
                if (!isEditingUrl) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f))
                            .clickable {
                                editUrlText = currentUrl
                                isEditingUrl = true
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        val displayUrl = currentUrl
                        .replace("https://", "")
                        .replace("http://", "")
                        .replace("www.", "")
                        .split("/").firstOrNull() ?: "Loading..."

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (currentUrl.startsWith("https")) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = "Connection Status",
                                    tint = if (currentUrl.startsWith("https")) Color(0xFF4CAF50) else Color(0xFFF44336),
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = displayUrl,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Manual Search",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                } else {
                    // Manual search / URL input address bar
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        androidx.compose.foundation.text.BasicTextField(
                            value = editUrlText,
                            onValueChange = { editUrlText = it },
                            textStyle = MaterialTheme.typography.labelSmall.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Normal
                            ),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (editUrlText.trim().isNotEmpty()) {
                                        val targetUrl = cleanAndLoadUrl(editUrlText)
                                        webView?.loadUrl(targetUrl)
                                    }
                                    isEditingUrl = false
                                }
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { innerTextField ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        if (editUrlText.isEmpty()) {
                                            Text(
                                                text = "Search or enter URL...",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.Gray
                                            )
                                        }
                                        innerTextField()
                                    }
                                    IconButton(
                                        onClick = {
                                            if (editUrlText.trim().isNotEmpty()) {
                                                val targetUrl = cleanAndLoadUrl(editUrlText)
                                                webView?.loadUrl(targetUrl)
                                            }
                                            isEditingUrl = false
                                        },
                                        modifier = Modifier.size(18.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ArrowForward,
                                            contentDescription = "Go",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { isEditingUrl = false },
                                        modifier = Modifier.size(18.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Cancel",
                                            tint = Color.Gray,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        // Loading Linear Progress Bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(MaterialTheme.colorScheme.surface)
        ) {
            if (isLoading) {
                LinearProgressIndicator(
                    progress = { loadingProgress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.Transparent
                )
            }
        }

        // WebView Holder
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 0.dp, bottomEnd = 0.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { context ->
                        WebView(context).apply {
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    super.onPageStarted(view, url, favicon)
                                    isLoading = true
                                    url?.let { currentUrl = it }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    isLoading = false
                                    url?.let { currentUrl = it }
                                    canGoBack = view?.canGoBack() ?: false
                                    canGoForward = view?.canGoForward() ?: false
                                }

                                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                                    return false // Let the WebView load the URL itself
                                }

                                override fun onReceivedHttpAuthRequest(
                                    view: WebView?,
                                    handler: HttpAuthHandler?,
                                    host: String?,
                                    realm: String?
                                ) {
                                    if (proxyEnabled && proxyUsername.trim().isNotEmpty() && proxyPassword.trim().isNotEmpty()) {
                                        handler?.proceed(proxyUsername.trim(), proxyPassword.trim())
                                    } else {
                                        super.onReceivedHttpAuthRequest(view, handler, host, realm)
                                    }
                                }
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    super.onProgressChanged(view, newProgress)
                                    loadingProgress = newProgress
                                    if (newProgress >= 100) {
                                        isLoading = false
                                    }
                                }
                            }

                            // Web settings optimization for modern social sites
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                cacheMode = WebSettings.LOAD_DEFAULT
                                userAgentString = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/114.0.0.0 Mobile Safari/537.36"
                            }

                            // Load initial default page
                            loadUrl(homeUrl)
                            webView = this
                        }
                    },
                    update = { view ->
                        webView = view
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("webview_content")
                )

                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    text = "Loading $loadingProgress%",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showProxyDialog) {
        var tempServer by remember { mutableStateOf(proxyServer) }
        var tempPort by remember { mutableStateOf(proxyPort) }
        var tempUsername by remember { mutableStateOf(proxyUsername) }
        var tempPassword by remember { mutableStateOf(proxyPassword) }
        var tempEnabled by remember { mutableStateOf(proxyEnabled) }
        var tempType by remember { mutableStateOf(proxyType) }

        AlertDialog(
            onDismissRequest = { showProxyDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.VpnLock,
                        contentDescription = "Proxy",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text("Proxy Configuration", style = MaterialTheme.typography.titleMedium)
                }
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Enable Proxy", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = tempEnabled,
                            onCheckedChange = { tempEnabled = it }
                        )
                    }

                    // Protocol Selection Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Protocol:", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        
                        Row {
                            Button(
                                onClick = { 
                                    tempType = "HTTP"
                                    if (tempPort == "7778") tempPort = "7777"
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (tempType == "HTTP") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (tempType == "HTTP") MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 0.dp, bottomEnd = 0.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Text("HTTP", style = MaterialTheme.typography.labelMedium)
                            }
                            Button(
                                onClick = { 
                                    tempType = "SOCKS5"
                                    if (tempPort == "7777") tempPort = "7778"
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (tempType == "SOCKS5") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (tempType == "SOCKS5") MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(topStart = 0.dp, bottomStart = 0.dp, topEnd = 8.dp, bottomEnd = 8.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Text("SOCKS5", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    if (tempType == "SOCKS5") {
                        Text(
                            text = "⚠️ SOCKS5 username/password auth is NOT supported by Android WebView's underlying Chromium engine. Please use HTTP protocol for authenticated proxies.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    } else {
                        Text(
                            text = "ℹ️ Authenticated HTTP/HTTPS proxy is fully supported. Use HTTP port 7777 for OwlProxy defaults.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }

                    OutlinedTextField(
                        value = tempServer,
                        onValueChange = { tempServer = it },
                        label = { Text("Proxy Server") },
                        placeholder = { Text("change5.owlproxy.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = tempPort,
                        onValueChange = { tempPort = it },
                        label = { Text("Port") },
                        placeholder = { Text(if (tempType == "SOCKS5") "7778" else "7777") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = tempUsername,
                        onValueChange = { tempUsername = it },
                        label = { Text("Username") },
                        placeholder = { Text("dZc6X71Yd220_custom_zone_BD") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = tempPassword,
                        onValueChange = { tempPassword = it },
                        label = { Text("Password") },
                        placeholder = { Text("4807768") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    TextButton(
                        onClick = {
                            tempServer = "change5.owlproxy.com"
                            tempPort = if (tempType == "SOCKS5") "7778" else "7777"
                            tempUsername = "dZc6X71Yd220_custom_zone_BD"
                            tempPassword = "4807768"
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Reset to OwlProxy Defaults", style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        proxyServer = tempServer
                        proxyPort = tempPort
                        proxyUsername = tempUsername
                        proxyPassword = tempPassword
                        proxyEnabled = tempEnabled
                        proxyType = tempType

                        sharedPrefs.edit()
                            .putBoolean("proxy_enabled", tempEnabled)
                            .putString("proxy_type", tempType)
                            .putString("proxy_server", tempServer)
                            .putString("proxy_port", tempPort)
                            .putString("proxy_username", tempUsername)
                            .putString("proxy_password", tempPassword)
                            .apply()

                        applyProxy(tempEnabled, tempType, tempServer, tempPort)
                        webView?.reload()

                        showProxyDialog = false
                        android.widget.Toast.makeText(context, if (tempEnabled) "Proxy Applied & Reloaded!" else "Proxy Disabled!", android.widget.Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Connect & Load")
                }
            },
            dismissButton = {
                TextButton(onClick = { showProxyDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

fun copyToClipboard(context: android.content.Context, text: String, label: String) {
    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    val clip = android.content.ClipData.newPlainText(label, text)
    clipboard.setPrimaryClip(clip)
    android.widget.Toast.makeText(context, "$label Copied!", android.widget.Toast.LENGTH_SHORT).show()
}

fun getCUserFromCookie(cookieString: String?): String? {
    if (cookieString == null) return null
    val cookies = cookieString.split(";")
    for (cookie in cookies) {
        val trimmed = cookie.trim()
        val parts = trimmed.split("=", limit = 2)
        if (parts.size == 2 && parts[0].trim() == "c_user") {
            return parts[1].trim()
        }
    }
    return null
}

@Composable
fun AnimatedIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backgroundColor: Color,
    testTag: String = "",
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1.0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 400f),
        label = "bounce_scale"
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(backgroundColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null, // No default glow or ripple overlays to prevent lags
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
fun AnimatedGradientShortcutButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    bgGradient: Brush,
    testTag: String = "",
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1.0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 400f),
        label = "bounce_scale_gradient"
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(bgGradient)
            .clickable(
                interactionSource = interactionSource,
                indication = null, // No default glow or ripple overlays to prevent lags
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

