package com.yuvaranjan.foundherdesk.webview

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.yuvaranjan.foundherdesk.data.AppLanguage
import com.yuvaranjan.foundherdesk.data.AppViewModel
import com.yuvaranjan.foundherdesk.data.PortalOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FoSCoSWebViewController(
    private val context: Context,
    private val viewModel: AppViewModel,
    private val scope: CoroutineScope,
    private val onLaunchFallbackPicker: (ValueCallback<Array<Uri>>) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val gson = Gson()
    private var scheduledAutoRun: Runnable? = null
    private var lastAutoUrl: String = ""
    var webView: WebView? = null
        private set

    private val autofillScript: String by lazy {
        context.assets.open("js/foscos_autofill.js").bufferedReader().use { it.readText() }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun createWebView(): WebView {
        val wv = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            settings.builtInZoomControls = true
            settings.displayZoomControls = false

            addJavascriptInterface(FoundHerBridge(), "FoundHerBridge")

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    return false
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    injectAutofillScript()
                    viewModel.setFoscosStatus("Loaded: ${url?.take(42).orEmpty()}")
                    scheduleAutoPilotRun(url.orEmpty(), delayMs = 1500L)
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    // Angular SPA client-side route transitions trigger doUpdateVisitedHistory
                    val current = url.orEmpty()
                    if (current.isNotBlank() && current != lastAutoUrl) {
                        scheduleAutoPilotRun(current, delayMs = 1600L)
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    val callback = filePathCallback ?: return false
                    val slot = viewModel.uiState.value.activeUploadSlot
                    val preparedUri = viewModel.getUriForUploadSlot(slot)
                    if (preparedUri != null) {
                        viewModel.setActiveUploadSlot(null)
                        callback.onReceiveValue(arrayOf(preparedUri))
                        return true
                    }
                    onLaunchFallbackPicker(callback)
                    return true
                }
            }

            loadUrl("https://foscos.fssai.gov.in")
        }
        webView = wv
        return wv
    }

    private fun scheduleAutoPilotRun(url: String, delayMs: Long) {
        val state = viewModel.uiState.value
        if (!state.autoPilotEnabled || state.checkpoint.active || state.missingField.active) return
        lastAutoUrl = url
        scheduledAutoRun?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            val fresh = viewModel.uiState.value
            if (fresh.autoPilotEnabled && !fresh.checkpoint.active && !fresh.missingField.active) {
                runAutofillPass()
            }
        }
        scheduledAutoRun = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    fun injectAutofillScript() {
        val wv = webView ?: return
        wv.evaluateJavascript(autofillScript, null)
    }

    fun runAutofillPass() {
        val wv = webView ?: return
        viewModel.clearCheckpoint()
        viewModel.setFoscosStatus("Running auto-fill...", running = true)
        val profileJsonQuoted = gson.toJson(viewModel.profileJsonForWeb())
        wv.evaluateJavascript(autofillScript) {
            wv.evaluateJavascript("window.__foundHerRunAutofill($profileJsonQuoted);", null)
        }
    }

    fun fillSingleFieldAndResume(selector: String, value: String, fieldType: String) {
        val wv = webView ?: return
        val selArg = gson.toJson(selector)
        val valArg = gson.toJson(value)
        val typeArg = gson.toJson(fieldType)
        val profileJsonQuoted = gson.toJson(viewModel.profileJsonForWeb())
        wv.evaluateJavascript(autofillScript) {
            wv.evaluateJavascript(
                "window.__foundHerFillSingleField($selArg, $valArg, $typeArg, $profileJsonQuoted);",
                null
            )
        }
    }

    fun reloadHome() {
        lastAutoUrl = ""
        webView?.loadUrl("https://foscos.fssai.gov.in")
    }

    fun destroy() {
        scheduledAutoRun?.let { mainHandler.removeCallbacks(it) }
        scheduledAutoRun = null
        webView?.destroy()
        webView = null
    }

    inner class FoundHerBridge {
        @JavascriptInterface
        fun onStatus(message: String) {
            mainHandler.post {
                viewModel.setFoscosStatus(message, running = false)
            }
        }

        @JavascriptInterface
        fun onCheckpoint(type: String, msgTa: String, msgTanglish: String, msgEn: String) {
            mainHandler.post {
                val localized = when (viewModel.uiState.value.language) {
                    AppLanguage.TAMIL -> msgTa
                    AppLanguage.TANGLISH -> msgTanglish
                    AppLanguage.ENGLISH -> msgEn
                }
                viewModel.triggerCheckpoint(type, localized)
            }
        }

        @JavascriptInterface
        fun onMissingField(selector: String, label: String, fieldType: String, optionsJson: String) {
            mainHandler.post {
                val listType = object : TypeToken<List<PortalOption>>() {}.type
                val opts: List<PortalOption> = runCatching {
                    gson.fromJson<List<PortalOption>>(optionsJson, listType)
                }.getOrDefault(emptyList())
                viewModel.onMissingFieldDetected(selector, label, fieldType, opts)
            }
        }

        @JavascriptInterface
        fun prepareFileSlot(slotName: String) {
            mainHandler.post {
                viewModel.setActiveUploadSlot(slotName)
            }
        }

        @JavascriptInterface
        fun requestDomFallback(pageUrl: String, stage: String, errorMsg: String, elementsJson: String) {
            scope.launch {
                runCatching {
                    viewModel.requestDomFallback(pageUrl, stage, errorMsg, elementsJson)
                }.onSuccess { action ->
                    val jsonArg = gson.toJson(gson.toJson(action))
                    withContext(Dispatchers.Main) {
                        webView?.evaluateJavascript("window.__foundHerExecuteFallbackAction($jsonArg);", null)
                        viewModel.setFoscosStatus(action.reason.ifBlank { "AI checked page" }, running = false)
                    }
                }.onFailure { err ->
                    withContext(Dispatchers.Main) {
                        viewModel.setFoscosStatus("Manual mode: ${err.message}", running = false)
                    }
                }
            }
        }
    }
}
