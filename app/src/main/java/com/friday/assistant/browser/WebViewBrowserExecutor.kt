package com.friday.assistant.browser

import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * WebView-backed implementation of [BrowserActionExecutor].
 * All WebView access is confined to the main dispatcher.
 * Lazy-creates the WebView on first use.
 *
 * Note: The WebView is used detached without window attachment for agent actions
 * and extraction. Page timers, animations, and some lifecycle events may be
 * throttled or behave differently compared to an attached WebView.
 */
class WebViewBrowserExecutor(private val context: Context) : BrowserActionExecutor {

    private val appContext = context.applicationContext
    private var webView: WebView? = null
    private var closed = false
    private var pendingLoad: CompletableDeferred<Boolean>? = null
    private var pendingLoadError: String? = null

    /**
     * Creates and configures the WebView on the main thread.
     * Hardened settings: JS enabled; DOM storage, file access, content access,
     * file-URL cross-origin, universal file access all disabled; mixed content never;
     * cache mode LOAD_NO_CACHE to prevent HTTP cache poisoning across executor runs.
     * After setup, clears disk+memory cache so a fresh executor never inherits a prior
     * run's cached responses (per-run isolation).
     */
    @Suppress("UNUSED_PARAMETER")
    private fun createWebView(): WebView {
        val wv = WebView(appContext).apply {
            val settings: WebSettings = this.settings
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.allowFileAccessFromFileURLs = false
            settings.allowUniversalAccessFromFileURLs = false
            settings.mixedContentMode = 2 // WebSettings.MIXED_CONTENT_NEVER_MODE (API 26+)
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
        }

        // Per-run cache isolation: clear any cached responses from previous runs.
        // clearCache(true) clears both disk and memory cache.
        wv.clearCache(true)

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                // Block https -> http downgrade: if current page is https and requested URL is http, reject.
                val currentUrl = view.url
                if (currentUrl != null && currentUrl.lowercase().startsWith("https://") &&
                    url.lowercase().startsWith("http://") && !url.lowercase().startsWith("https://")) {
                    recordLoadFailure("Blocked https to http downgrade")
                    completePendingLoad(false)
                    return true
                }
                return if (BrowserUrlGuard.isHttpUrl(url)) {
                    false
                } else {
                    true
                }
            }

            override fun onReceivedSslError(view: WebView, handler: android.webkit.SslErrorHandler, error: android.net.http.SslError) {
                handler.cancel()
                recordLoadFailure("SSL error: ${error.primaryError}")
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: android.webkit.WebResourceError
            ) {
                if (request.isForMainFrame) {
                    recordLoadFailure("Load error: ${error.description}")
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                completePendingLoad(true)
            }
        }

        return wv
    }

    private fun ensureWebView(): WebView {
        if (closed) throw IllegalStateException("Executor closed")
        return webView ?: createWebView().also { webView = it }
    }

    private fun recordLoadFailure(message: String) {
        pendingLoadError = message
    }

    private fun completePendingLoad(success: Boolean) {
        pendingLoad?.complete(success)
        pendingLoad = null
        pendingLoadError = null
    }

    /**
     * Registers a new pending load deferred before triggering navigation.
     * Returns the deferred to await. Must be called BEFORE loadUrl/goBack/submit-triggering JS.
     */
    private fun beginPendingLoad(): CompletableDeferred<Boolean> {
        val d = CompletableDeferred<Boolean>()
        pendingLoadError = null
        pendingLoad = d
        return d
    }

    /**
     * Awaits the given pending load deferred with timeout, then clears it if still ours.
     * Returns true on success, false on timeout or recorded error.
     * Keeps error-read semantics: caller checks pendingLoadError captured before clear.
     */
    private suspend fun awaitPendingLoad(deferred: CompletableDeferred<Boolean>, timeoutMs: Long): Boolean = withContext(Dispatchers.Main) {
        try {
            val result = withTimeoutOrNull(timeoutMs) { deferred.await() }
            if (result == null) {
                return@withContext false
            }
            if (pendingLoadError != null) {
                return@withContext false
            }
            result
        } finally {
            if (pendingLoad === deferred) {
                pendingLoad = null
                pendingLoadError = null
            }
        }
    }

    /**
     * Evaluates JavaScript on the current page and returns the result as a string.
     * Uses evaluateJavascript with a CompletableDeferred bridge.
     * Returns null on timeout or if the WebView is not available.
     *
     * Note: A timeout may leave the evaluateJavascript callback to complete an
     * orphaned CompletableDeferred later. complete() is idempotent so this is
     * safe (no crash), and the deferred becomes eligible for GC after the callback.
     */
    private suspend fun evaluate(js: String, timeoutMs: Long = 10_000): String? = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext null
        val deferred = CompletableDeferred<String?>()
        wv.evaluateJavascript(js) { result ->
            deferred.complete(result)
        }
        withTimeoutOrNull(timeoutMs) { deferred.await() }
    }

    override suspend fun execute(action: BrowserAction): BrowserActionResult {
        if (closed) {
            return BrowserActionResult(false, "Executor closed")
        }
        return try {
            when (action) {
                is BrowserAction.Navigate -> executeNavigate(action)
                is BrowserAction.ClickText -> executeClickText(action)
                is BrowserAction.TypeInto -> executeTypeInto(action)
                is BrowserAction.ScrollDown -> executeScrollDown(action)
                is BrowserAction.ScrollUp -> executeScrollUp(action)
                is BrowserAction.Wait -> executeWait(action)
                is BrowserAction.ExtractText -> executeExtractText(action)
                is BrowserAction.GoBack -> executeGoBack(action)
                is BrowserAction.AskUser -> BrowserActionResult(true, action.message)
                is BrowserAction.Done -> BrowserActionResult(true, action.message)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BrowserActionResult(false, "Browser error: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private suspend fun executeNavigate(action: BrowserAction.Navigate): BrowserActionResult {
        if (!BrowserUrlGuard.isHttpUrl(action.url)) {
            return BrowserActionResult(false, "Only http/https URLs are allowed")
        }
        return withContext(Dispatchers.Main) {
            val wv = ensureWebView()
            val deferred = beginPendingLoad()
            wv.loadUrl(action.url)
            val ok = awaitPendingLoad(deferred, 30_000)
            if (ok) {
                // A "successful" load can still land on a WebView error page (e.g. DNS
                // failure). Treat the error page as a failed navigation.
                val currentUrl = wv.url
                if (BrowserUrlGuard.isErrorPageUrl(currentUrl)) {
                    BrowserActionResult(false, "Page failed to load (error page: $currentUrl)")
                } else {
                    BrowserActionResult(true, "Loaded ${action.url}")
                }
            } else {
                val msg = pendingLoadError ?: "Page failed to load within 30s"
                BrowserActionResult(false, msg)
            }
        }
    }

    private suspend fun executeClickText(action: BrowserAction.ClickText): BrowserActionResult {
        val js = """
            (function() {
                var elements = document.querySelectorAll('a,button,[role="button"],input[type=submit],input[type=button]');
                var targetText = ${BrowserJs.quote(action.text)};
                var targetLower = targetText.toLowerCase();
                // Pass 1: exact match (case-insensitive)
                for (var i = 0; i < elements.length; i++) {
                    var el = elements[i];
                    var txt = (el.innerText || el.textContent || el.value || '').trim();
                    if (txt.toLowerCase() === targetLower) {
                        // B3: refuse javascript: href before clicking
                        var href = (el.getAttribute('href') || '').trim().toLowerCase();
                        if (href.startsWith('javascript:')) return "refused:javascript url";
                        el.scrollIntoView({block: "center"});
                        el.click();
                        return "clicked:" + txt;
                    }
                }
                // Pass 2: contains match (case-insensitive)
                for (var i = 0; i < elements.length; i++) {
                    var el = elements[i];
                    var txt = (el.innerText || el.textContent || el.value || '').trim();
                    if (txt.toLowerCase().includes(targetLower)) {
                        // B3: refuse javascript: href before clicking
                        var href = (el.getAttribute('href') || '').trim().toLowerCase();
                        if (href.startsWith('javascript:')) return "refused:javascript url";
                        el.scrollIntoView({block: "center"});
                        el.click();
                        return "clicked:" + txt;
                    }
                }
                return "not-found:" + targetText;
            })()
        """.trimIndent()

        val result = evaluate(js) ?: return BrowserActionResult(false, "JS evaluation failed")
        // B3: map refused prefix to failure result (mirrors TypeInto refused handling)
        if (result.startsWith("refused:")) {
            return BrowserActionResult(false, result)
        }
        val success = result.startsWith("clicked:")
        return BrowserActionResult(success, result)
    }

    private suspend fun executeTypeInto(action: BrowserAction.TypeInto): BrowserActionResult {
        val js = """
            (function() {
                var hint = ${BrowserJs.quote(action.targetHint)};
                var hintLower = hint.toLowerCase();
                var text = ${BrowserJs.quote(action.text)};
                var submit = ${action.submit};
                var candidates = document.querySelectorAll('input:not([type=hidden]):not([type=file]),textarea');
                var best = null;
                var bestScore = -1;
                var sawSensitive = false;

                function isSensitive(el) {
                    var type = (el.type || '').toLowerCase();
                    if (type === 'password') return true;
                    var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                    if (ac.startsWith('cc-')) return true;
                    var nm = (el.name || '').toLowerCase();
                    var id = (el.id || '').toLowerCase();
                    var ph = (el.placeholder || '').toLowerCase();
                    if (nm.includes('password') || nm.includes('otp') || nm.includes('cvv') || nm.includes('card') ||
                        id.includes('password') || id.includes('otp') || id.includes('cvv') || id.includes('card') ||
                        ph.includes('password') || ph.includes('otp') || ph.includes('cvv') || ph.includes('card')) {
                        return true;
                    }
                    return false;
                }

                function score(el) {
                    var s = 0;
                    var ph = (el.placeholder || '').toLowerCase();
                    var al = (el.getAttribute('aria-label') || '').toLowerCase();
                    var nm = (el.name || '').toLowerCase();
                    var id = (el.id || '').toLowerCase();
                    var labels = '';
                    if (el.id) {
                        var lbls = document.querySelectorAll('label[for=' + el.id + ']');
                        for (var j = 0; j < lbls.length; j++) {
                            labels += (lbls[j].innerText || lbls[j].textContent || '').toLowerCase() + ' ';
                        }
                    }
                    var all = ph + ' ' + al + ' ' + nm + ' ' + id + ' ' + labels;
                    if (all === hintLower) return 100;
                    if (all.includes(hintLower)) return 50;
                    return -1;
                }

                for (var i = 0; i < candidates.length; i++) {
                    var el = candidates[i];
                    if (isSensitive(el)) {
                        sawSensitive = true;
                        continue;
                    }
                    var sc = score(el);
                    if (sc > bestScore) {
                        bestScore = sc;
                        best = el;
                    }
                }

                if (!best) return sawSensitive ? ("refused:sensitive field matching " + hint) : ("not-found:" + hint);

                // Set value via native setter for React compat
                var nativeSetter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')?.set
                    || Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value')?.set;
                if (nativeSetter) {
                    nativeSetter.call(best, text);
                } else {
                    best.value = text;
                }
                // Dispatch input and change events
                best.dispatchEvent(new Event('input', {bubbles: true}));
                best.dispatchEvent(new Event('change', {bubbles: true}));

                if (submit) {
                    var form = best.form;
                    if (form) {
                        // B3: refuse javascript: form action before submitting
                        var fa = (form.getAttribute('action') || '').trim().toLowerCase();
                        if (fa.startsWith('javascript:')) return "refused:javascript form action";
                        var submitEl = form.querySelector('input[type=submit],button[type=submit]');
                        if (submitEl) {
                            // Also check submitter's formaction
                            var sfa = (submitEl.getAttribute('formaction') || '').trim().toLowerCase();
                            if (sfa.startsWith('javascript:')) return "refused:javascript form action";
                            form.requestSubmit(submitEl);
                        } else {
                            // Fallback: Enter keydown
                            var e = new KeyboardEvent('keydown', {key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true});
                            best.dispatchEvent(e);
                        }
                    } else {
                        var e = new KeyboardEvent('keydown', {key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true});
                        best.dispatchEvent(e);
                    }
                }
                return "typed:" + hint;
            })()
        """.trimIndent()

        // Register pending load BEFORE evaluate when submit is requested, so navigation
        // triggered by evaluate() cannot finish before registration (race fix).
        val deferred = if (action.submit) beginPendingLoad() else null
        try {
            val result = evaluate(js) ?: return BrowserActionResult(false, "JS evaluation failed")

            if (result.startsWith("refused:")) {
                return BrowserActionResult(false, result)
            }

            val success = result.startsWith("typed:")
            var finalResult = result

            // If submit was requested, await the already-registered pending load (non-fatal).
            // deferred is non-null here only when action.submit was true.
            if (success && deferred != null) {
                withContext(Dispatchers.Main) {
                    awaitPendingLoad(deferred, 10_000) // ignore result, non-fatal
                }
            }

            return BrowserActionResult(success, finalResult)
        } finally {
            // Clear pendingLoad if it's still ours (covers cancellation/exception/refused/not-found paths).
            // awaitPendingLoad clears in its own finally; this is a no-op in that case.
            if (deferred != null && pendingLoad === deferred) {
                pendingLoad = null
                pendingLoadError = null
            }
        }
    }

    private suspend fun executeScrollDown(action: BrowserAction.ScrollDown): BrowserActionResult {
        val js = "window.scrollBy(0, Math.round(window.innerHeight * 0.8)); 'Scrolled'"
        val result = evaluate(js)
        return BrowserActionResult(result != null, result ?: "JS evaluation failed")
    }

    private suspend fun executeScrollUp(action: BrowserAction.ScrollUp): BrowserActionResult {
        val js = "window.scrollBy(0, -Math.round(window.innerHeight * 0.8)); 'Scrolled'"
        val result = evaluate(js)
        return BrowserActionResult(result != null, result ?: "JS evaluation failed")
    }

    private suspend fun executeWait(action: BrowserAction.Wait): BrowserActionResult {
        kotlinx.coroutines.delay(action.ms)
        return BrowserActionResult(true, "Waited ${action.ms}ms")
    }

    private suspend fun executeExtractText(action: BrowserAction.ExtractText): BrowserActionResult {
        val js = summaryJs()
        val result = evaluate(js, 15_000) ?: return BrowserActionResult(false, "JS evaluation failed")
        return try {
            val json = JSONObject(result)
            if (json.has("error")) {
                BrowserActionResult(false, "Extract failed: ${json.getString("error")}")
            } else {
                val parsedUrl = json.optString("url")
                if (BrowserUrlGuard.isErrorPageUrl(parsedUrl)) {
                    BrowserActionResult(false, "Page failed to load (error page)")
                } else {
                    val text = json.getString("text")
                    BrowserActionResult(true, "Extracted page text", text)
                }
            }
        } catch (e: Exception) {
            BrowserActionResult(false, "Parse failed: ${e.message}")
        }
    }

    private suspend fun executeGoBack(action: BrowserAction.GoBack): BrowserActionResult {
        return withContext(Dispatchers.Main) {
            val wv = webView ?: return@withContext BrowserActionResult(false, "No back history")
            if (!wv.canGoBack()) {
                BrowserActionResult(false, "No back history")
            } else {
                val deferred = beginPendingLoad()
                wv.goBack()
                awaitPendingLoad(deferred, 10_000) // non-fatal
                BrowserActionResult(true, "Went back")
            }
        }
    }

    override suspend fun captureSummary(): BrowserPageSummary? {
        return if (closed || webView == null) {
            null
        } else {
            try {
                val js = summaryJs()
                val result = evaluate(js, 10_000) ?: throw IllegalStateException("JS evaluation returned null")
                val json = parseSummaryResult(result)
                if (json.has("error")) {
                    throw IllegalStateException("Summary JS error: ${json.getString("error")}")
                }
                val parsedUrl = json.getString("url")
                if (BrowserUrlGuard.isErrorPageUrl(parsedUrl)) {
                    throw IllegalStateException("Page failed to load (error page)")
                }
                BrowserPageSummary(
                    url = parsedUrl,
                    title = json.getString("title"),
                    text = json.getString("text"),
                    links = json.getJSONArray("links").toStringList().take(30),
                    inputs = json.getJSONArray("inputs").toStringList().take(30)
                )
            } catch (e: Exception) {
                throw IllegalStateException("Capture summary failed: ${e.message ?: e.javaClass.simpleName}", e)
            }
        }
    }

    /**
     * Destroys the WebView on the main thread. Idempotent.
     * After close, execute() returns failure and captureSummary() returns null.
     */
    override suspend fun close() = withContext(Dispatchers.Main) {
        webView?.apply {
            destroy()
        }
        webView = null
        closed = true
        pendingLoad?.complete(false)
        pendingLoad = null
    }

    private fun summaryJs(): String {
        return """
            (function() {
                try {
                    var links = [];
                    var anchors = document.querySelectorAll('a[href]');
                    for (var i = 0; i < anchors.length && links.length < 30; i++) {
                        var a = anchors[i];
                        var href = a.href;
                        if (href && (href.startsWith('http://') || href.startsWith('https://'))) {
                            var txt = (a.innerText || a.textContent || '').trim();
                            links.push(txt + ' -> ' + href);
                        }
                    }

                    var inputs = [];
                    var fields = document.querySelectorAll('input,textarea,select');
                    for (var i = 0; i < fields.length && inputs.length < 30; i++) {
                        var el = fields[i];
                        var desc = el.placeholder || el.getAttribute('aria-label') || el.name || el.type || '';
                        inputs.push(desc);
                    }

                    return JSON.stringify({
                        url: location.href,
                        title: document.title || '',
                        text: (document.body?.innerText || '').slice(0, 6000),
                        links: links,
                        inputs: inputs
                    });
                } catch (e) {
                    return JSON.stringify({error: e.message});
                }
            })()
        """.trimIndent()
    }

    private fun parseSummaryResult(result: String): JSONObject {
        // evaluateJavascript returns a JSON-encoded string; decode it first
        val tokener = JSONTokener(result)
        val first = tokener.nextValue()
        val jsonString = first as? String ?: throw IllegalStateException("Expected JSON string from evaluateJavascript")
        return JSONObject(jsonString)
    }

    private fun JSONArray.toStringList(): List<String> {
        val list = mutableListOf<String>()
        for (i in 0 until length()) {
            val v = optString(i)
            if (v.isNotEmpty()) list.add(v)
        }
        return list
    }

    companion object {
        /**
         * Contract for captureSummary():
         * - Returns a [BrowserPageSummary] on success.
         * - Returns null if the browser is closed or no WebView was created.
         * - Throws [IllegalStateException] if the JS evaluation fails, returns an error
         *   object, or the result cannot be parsed. The runner's 3-strike capture
         *   handling relies on this exception to trigger retries; do NOT swallow here.
         */
    }
}