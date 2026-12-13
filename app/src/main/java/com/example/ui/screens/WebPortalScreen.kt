package com.example.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.AppPreferences
import com.example.data.BlobDownloadBridge
import com.example.data.PendingFolderSave
import com.example.ui.viewmodel.MainViewModel

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebPortalScreen(
    isOnline: Boolean,
    onOpenOfflineArcade: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val appPreferences = remember(context) { AppPreferences(context) }
    val surfaceArgb = MaterialTheme.colorScheme.background.toArgb()

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf(MainViewModel.MAIN_WEBSITE_URL) }
    var hasMainFrameError by remember { mutableStateOf(false) }
    var lastBackPressMs by remember { mutableLongStateOf(0L) }

    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        pendingFileCallback?.onReceiveValue(uris.toTypedArray())
        pendingFileCallback = null
    }

    val pendingFolderQueue = remember { ArrayDeque<PendingFolderSave>() }
    var activeFolderPrompt by remember { mutableStateOf<PendingFolderSave?>(null) }
    var blobBridgeRef by remember { mutableStateOf<BlobDownloadBridge?>(null) }
    var launchNextFolderPromptRef by remember { mutableStateOf<(() -> Unit)?>(null) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        val current = activeFolderPrompt
        activeFolderPrompt = null
        val bridge = blobBridgeRef

        if (current != null && bridge != null) {
            if (treeUri != null) {
                bridge.savePendingToChosenFolder(treeUri, current) {
                    while (pendingFolderQueue.isNotEmpty()) {
                        val next = pendingFolderQueue.removeFirst()
                        bridge.savePendingToChosenFolder(treeUri, next) {}
                    }
                }
            } else {
                bridge.handleFolderPickerCancelled(current) {
                    launchNextFolderPromptRef?.invoke()
                }
            }
        }
    }

    launchNextFolderPromptRef = remember(folderPickerLauncher, blobBridgeRef) {
        {
            if (activeFolderPrompt == null && pendingFolderQueue.isNotEmpty()) {
                val next = pendingFolderQueue.removeFirst()
                activeFolderPrompt = next
                try {
                    Toast.makeText(
                        context,
                        "Select or create a folder to save ${next.fileName}",
                        Toast.LENGTH_LONG
                    ).show()
                    folderPickerLauncher.launch(null)
                } catch (_: Exception) {
                    activeFolderPrompt = null
                    blobBridgeRef?.handleFolderPickerCancelled(next) {
                        launchNextFolderPromptRef?.invoke()
                    }
                }
            }
        }
    }

    val blobBridge = remember(context, coroutineScope, appPreferences) {
        BlobDownloadBridge(
            context = context,
            scope = coroutineScope,
            preferences = appPreferences,
            onFolderSelectionNeeded = { pending ->
                pendingFolderQueue.addLast(pending)
                launchNextFolderPromptRef?.invoke()
            }
        ).also { blobBridgeRef = it }
    }

    var customVideoView by remember { mutableStateOf<View?>(null) }
    var customViewCallback by remember {
        mutableStateOf<WebChromeClient.CustomViewCallback?>(null)
    }

    BackHandler {
        val videoCallback = customViewCallback
        if (customVideoView != null && videoCallback != null) {
            videoCallback.onCustomViewHidden()
            customVideoView = null
            customViewCallback = null
            return@BackHandler
        }

        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
            return@BackHandler
        }

        val now = System.currentTimeMillis()
        if (now - lastBackPressMs < 2000L) {
            (context as? Activity)?.finish()
        } else {
            lastBackPressMs = now
            Toast.makeText(
                context,
                context.getString(R.string.exit_prompt),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> webViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> {
                    webViewRef?.onPause()
                    CookieManager.getInstance().flush()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            activeFolderPrompt?.tempFile?.delete()
            activeFolderPrompt = null
            while (pendingFolderQueue.isNotEmpty()) {
                pendingFolderQueue.removeFirst().tempFile.delete()
            }
            blobBridge.releaseAll()
            webViewRef?.removeJavascriptInterface(BlobDownloadBridge.BRIDGE_NAME)
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    // 100% pure full-bleed WebView: zero top bars, zero progress lines, zero recomposition flicker
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )

                    setBackgroundColor(surfaceArgb)
                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    isVerticalScrollBarEnabled = true
                    isHorizontalScrollBarEnabled = false
                    overScrollMode = View.OVER_SCROLL_NEVER

                    val currentWebView = this
                    CookieManager.getInstance().apply {
                        setAcceptCookie(true)
                        setAcceptThirdPartyCookies(currentWebView, true)
                    }

                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        databaseEnabled = true
                        loadWithOverviewMode = true
                        useWideViewPort = true
                        setSupportZoom(true)
                        builtInZoomControls = true
                        displayZoomControls = false
                        allowFileAccess = false
                        allowContentAccess = true
                        javaScriptCanOpenWindowsAutomatically = true
                        setSupportMultipleWindows(true)
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        cacheMode = WebSettings.LOAD_DEFAULT
                        mediaPlaybackRequiresUserGesture = false
                    }

                    addJavascriptInterface(blobBridge, BlobDownloadBridge.BRIDGE_NAME)

                    setDownloadListener(
                        DownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                            when {
                                url.startsWith("blob:", ignoreCase = true) -> {
                                    val fallbackName = URLUtil.guessFileName(
                                        url,
                                        contentDisposition,
                                        mimetype
                                    )
                                    val js = BlobDownloadBridge.buildBlobFetchJs(
                                        blobUrl = url,
                                        fallbackName = fallbackName,
                                        mimeType = mimetype
                                    )
                                    currentWebView.evaluateJavascript(js, null)
                                }
                                url.startsWith("data:", ignoreCase = true) -> {
                                    blobBridge.handleDataUriDownload(
                                        dataUrl = url,
                                        contentDisposition = contentDisposition,
                                        mimeType = mimetype
                                    )
                                }
                                else -> {
                                    blobBridge.downloadHttpFile(
                                        url = url,
                                        userAgent = userAgent,
                                        contentDisposition = contentDisposition,
                                        mimeType = mimetype
                                    )
                                }
                            }
                        }
                    )

                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val uri = request?.url ?: return false
                            return routeUriOrDownload(
                                context = ctx,
                                uri = uri,
                                webView = view ?: currentWebView,
                                blobBridge = blobBridge
                            )
                        }

                        override fun doUpdateVisitedHistory(
                            view: WebView?,
                            url: String?,
                            isReload: Boolean
                        ) {
                            if (!url.isNullOrBlank()) {
                                currentUrl = url
                            }
                            if (hasMainFrameError) {
                                hasMainFrameError = false
                            }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (!url.isNullOrBlank()) {
                                currentUrl = url
                            }
                            view?.evaluateJavascript(BlobDownloadBridge.ANCHOR_HOOK_JS, null)
                            CookieManager.getInstance().flush()
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame != true) return
                            val code = error?.errorCode ?: return
                            val isRealConnectionError = code == ERROR_HOST_LOOKUP ||
                                code == ERROR_CONNECT ||
                                code == ERROR_TIMEOUT ||
                                code == ERROR_IO ||
                                code == ERROR_PROXY_AUTHENTICATION
                            if (isRealConnectionError) {
                                hasMainFrameError = true
                            }
                        }
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onShowFileChooser(
                            webView: WebView?,
                            filePathCallback: ValueCallback<Array<Uri>>?,
                            fileChooserParams: FileChooserParams?
                        ): Boolean {
                            pendingFileCallback?.onReceiveValue(null)
                            pendingFileCallback = filePathCallback
                            val mimeTypes = fileChooserParams?.acceptTypes
                                ?.filter { it.isNotBlank() }
                                ?.toTypedArray()
                                ?.takeIf { it.isNotEmpty() }
                                ?: arrayOf("*/*")
                            return try {
                                fileChooserLauncher.launch(mimeTypes)
                                true
                            } catch (_: ActivityNotFoundException) {
                                pendingFileCallback?.onReceiveValue(null)
                                pendingFileCallback = null
                                false
                            }
                        }

                        override fun onCreateWindow(
                            view: WebView?,
                            isDialog: Boolean,
                            isUserGesture: Boolean,
                            resultMsg: Message?
                        ): Boolean {
                            val hitExtra = view?.hitTestResult?.extra
                            if (!hitExtra.isNullOrBlank()) {
                                val targetUri = Uri.parse(hitExtra)
                                val handled = routeUriOrDownload(
                                    context = ctx,
                                    uri = targetUri,
                                    webView = view,
                                    blobBridge = blobBridge
                                )
                                if (!handled) {
                                    view.loadUrl(hitExtra)
                                }
                                return false
                            }

                            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                            val tempWebView = WebView(ctx).apply {
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        v: WebView?,
                                        req: WebResourceRequest?
                                    ): Boolean {
                                        val targetUri = req?.url ?: return true
                                        val handled = routeUriOrDownload(
                                            context = ctx,
                                            uri = targetUri,
                                            webView = currentWebView,
                                            blobBridge = blobBridge
                                        )
                                        if (!handled) {
                                            webViewRef?.loadUrl(targetUri.toString())
                                        }
                                        destroy()
                                        return true
                                    }
                                }
                            }
                            transport.webView = tempWebView
                            resultMsg.sendToTarget()
                            return true
                        }

                        override fun onShowCustomView(
                            view: View?,
                            callback: CustomViewCallback?
                        ) {
                            customViewCallback?.onCustomViewHidden()
                            customVideoView = view
                            customViewCallback = callback
                        }

                        override fun onHideCustomView() {
                            customVideoView = null
                            customViewCallback?.onCustomViewHidden()
                            customViewCallback = null
                        }
                    }

                    loadUrl(MainViewModel.MAIN_WEBSITE_URL)
                    webViewRef = this
                }
            }
        )

        // Crisp Play Store Black & White Fallback Overlay ONLY on real network error
        AnimatedVisibility(
            visible = hasMainFrameError,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.widthIn(max = 400.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.WifiOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                        Text(
                            text = if (isOnline) "Connection Interrupted" else "You Are Offline",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (isOnline) {
                                "Unable to load GHbuilder right now. Please try again."
                            } else {
                                "No internet connection detected. Play four built-in games while waiting."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(22.dp))
                        if (!isOnline) {
                            Button(
                                onClick = onOpenOfflineArcade,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("error_open_arcade_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.onSurface,
                                    contentColor = MaterialTheme.colorScheme.surface
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SportsEsports,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Play Offline Games")
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                        OutlinedButton(
                            onClick = {
                                hasMainFrameError = false
                                webViewRef?.loadUrl(currentUrl)
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("error_retry_button")
                        ) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                }
            }
        }

        // Fullscreen Video Container
        customVideoView?.let { videoView ->
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        (videoView.parent as? ViewGroup)?.removeView(videoView)
                        addView(
                            videoView,
                            FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT
                            )
                        )
                    }
                }
            )
        }
    }
}

private fun isAllowedDomain(uri: Uri): Boolean {
    val scheme = uri.scheme?.lowercase() ?: return false
    val host = uri.host?.lowercase() ?: return false
    return (scheme == "https" || scheme == "http") && host == MainViewModel.ALLOWED_HOST
}

private fun isDirectDownloadUrl(uri: Uri): Boolean {
    val scheme = uri.scheme?.lowercase() ?: return false
    if (scheme != "https" && scheme != "http") return false
    val host = uri.host?.lowercase().orEmpty()
    val path = uri.path?.lowercase().orEmpty()
    val query = uri.query?.lowercase().orEmpty()

    if (host == "objects.githubusercontent.com" ||
        host == "release-assets.githubusercontent.com" ||
        host == "codeload.github.com" ||
        host == "uploads.github.com"
    ) {
        return true
    }

    if (host == "github.com" && (path.contains("/releases/download/") || path.contains("/actions/artifacts/"))) {
        return true
    }

    if (query.contains("response-content-disposition=attachment")) {
        return true
    }

    val downloadExtensions = listOf(".apk", ".aab", ".apks", ".xapk", ".zip", ".tar.gz", ".bin")
    return downloadExtensions.any { path.endsWith(it) }
}

private fun routeUriOrDownload(
    context: Context,
    uri: Uri,
    webView: WebView?,
    blobBridge: BlobDownloadBridge
): Boolean {
    val scheme = uri.scheme?.lowercase() ?: return false
    val urlStr = uri.toString()

    if (scheme == "blob") {
        val js = BlobDownloadBridge.buildBlobFetchJs(
            blobUrl = urlStr,
            fallbackName = "download",
            mimeType = "application/octet-stream"
        )
        webView?.evaluateJavascript(js, null)
        return true
    }

    if (scheme == "data") {
        blobBridge.handleDataUriDownload(
            dataUrl = urlStr,
            contentDisposition = "",
            mimeType = ""
        )
        return true
    }

    if (scheme == "about") {
        return false
    }

    if (isDirectDownloadUrl(uri)) {
        blobBridge.downloadHttpFile(
            url = urlStr,
            userAgent = webView?.settings?.userAgentString.orEmpty(),
            contentDisposition = "",
            mimeType = ""
        )
        return true
    }

    if (isAllowedDomain(uri)) {
        return false
    }

    openExternalBrowser(context, uri)
    return true
}

private fun openExternalBrowser(context: Context, uri: Uri) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        Toast.makeText(
            context,
            context.getString(R.string.external_link_notice),
            Toast.LENGTH_SHORT
        ).show()
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(
            context,
            "No app available to open this link",
            Toast.LENGTH_SHORT
        ).show()
    }
}
