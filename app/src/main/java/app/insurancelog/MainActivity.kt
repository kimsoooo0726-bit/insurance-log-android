package app.insurancelog

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * 보험 영업일지 (v2.0) — 단일 WebView 앱.
 * - assets/index.html 하나에 모든 UI/로직이 인라인으로 들어 있고 외부 요청이 없다.
 * - v1.3부터는 file:// 대신 앱 안의 가상 주소(https://appassets.androidplatform.net/assets/...)로
 *   asset을 직접 돌려준다(shouldInterceptRequest). 번들 글꼴(woff2)·배경 사진이 같은 출처로
 *   로드돼 file:// CORS 제한에 걸리지 않는다. 실제 네트워크 연결은 일어나지 않는다.
 * - 데이터는 AndroidStore(SharedPreferences "ins_log_store")에 저장한다.
 * - INTERNET 권한이 없어 완전 오프라인으로 동작한다. 위험 권한(전화·문자·저장소)도 0개다.
 *
 * v2.0 추가 (모두 위험 권한 없이 동작):
 *  - 원터치 전화: ACTION_DIAL (tel:) → 다이얼 화면만 열고 바로 걸지 않는다.
 *  - 개별·단체 문자: ACTION_SENDTO (smsto:) + sms_body → 폰의 메시지 앱에서 수현님이 직접 보낸다.
 *  - 증권 첨부: SAF ACTION_OPEN_DOCUMENT + takePersistableUriPermission(읽기) → ACTION_VIEW로 열기.
 *  - 통화요약 자동 가져오기: SAF로 고른 JSON의 persistable URI를 저장해 두고, 앱을 열 때마다
 *    다시 읽어 WebView로 넘긴다(병합은 JS가 id/제목+날짜 기준 중복 제거).
 *  - 공유 대상(ACTION_SEND: text/plain, application/json): Hearlog 요약 글/JSON 파일을
 *    이 앱으로 공유하면 빠른 저장 시트가 열린다.
 */
class MainActivity : Activity() {

    private var webView: WebView? = null
    private var failedToBuild = false
    private var awaitingJsonPick = false

    // v2.0: 웹 페이지 준비 상태 · 자동 동기화 상태 · 공유로 받은 대기 내용
    private var webReady = false
    private var syncInFlight = false
    private var lastSyncStartedAt = 0L
    private var pendingShareText: String? = null
    private var pendingShareName: String? = null
    private var pendingShareMime: String? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { CrashLog.install(this) }
        runCatching { handleShareIntent(intent) }

        val content: View = runCatching { buildRoot() }.getOrElse { e ->
            failedToBuild = true
            runCatching { CrashLog.record(this, e) }
            runCatching { fallbackView(e) }.getOrElse { View(this) }
        }
        runCatching { setContentView(content) }
        if (!failedToBuild) {
            runCatching { applyWindowInsets(content) }
            runCatching { webView?.loadUrl(ASSET_URL) }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun buildRoot(): View {
        val night = isNightMode()
        val bg = if (night) BG_DARK else BG_LIGHT
        val root = FrameLayout(this).apply { setBackgroundColor(bg) }

        val wv = WebView(this)
        webView = wv
        wv.setBackgroundColor(bg)
        wv.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        val s = wv.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        // asset은 가상 https 주소로 직접 돌려주므로 file:// 접근은 모두 끈다.
        s.allowFileAccess = false
        s.allowContentAccess = false
        s.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        s.javaScriptCanOpenWindowsAutomatically = false
        s.mediaPlaybackRequiresUserGesture = true
        s.setSupportZoom(false)
        s.builtInZoomControls = false
        s.displayZoomControls = false
        @Suppress("DEPRECATION")
        s.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        s.allowUniversalAccessFromFileURLs = false

        wv.addJavascriptInterface(AndroidStore(this), "AndroidStore")

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return true
                // 완전 오프라인 앱: 앱 안의 가상 asset 주소만 허용하고 다른 이동은 막는다.
                return !url.startsWith(ASSET_PREFIX)
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val url = request?.url?.toString() ?: return null
                return serveAsset(url)
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                runCatching { showToast("화면을 다시 불러올게요") }
                runCatching { recreate() }
                return true
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                return true
            }
        }

        if (isDebuggable()) {
            runCatching { WebView.setWebContentsDebuggingEnabled(true) }
        }

        root.addView(wv)
        return root
    }

    /**
     * https://appassets.androidplatform.net/assets/<상대경로> 요청을 앱 안의 assets 파일로 돌려준다.
     * (androidx WebViewAssetLoader와 같은 방식 — 의존성 없이 직접 구현)
     * 같은 출처(same-origin)가 되므로 @font-face(woff2)·배경 사진이 그대로 로드된다.
     */
    private fun serveAsset(url: String): WebResourceResponse? {
        return runCatching {
            val uri = Uri.parse(url)
            if (uri.host != ASSET_HOST) return null
            val path = uri.path ?: ""
            if (!path.startsWith(ASSET_PATH_PREFIX)) {
                return WebResourceResponse(
                    "text/plain", "utf-8", 404, "Not Found",
                    emptyMap<String, String>(), ByteArrayInputStream(ByteArray(0))
                )
            }
            var rel = path.substring(ASSET_PATH_PREFIX.length)
            if (rel.isEmpty()) rel = "index.html"
            if (rel.contains("..")) return null
            val mime = when {
                rel.endsWith(".html") -> "text/html"
                rel.endsWith(".jpg") || rel.endsWith(".jpeg") -> "image/jpeg"
                rel.endsWith(".png") -> "image/png"
                rel.endsWith(".woff2") -> "font/woff2"
                rel.endsWith(".woff") -> "font/woff"
                rel.endsWith(".ttf") -> "font/ttf"
                rel.endsWith(".css") -> "text/css"
                rel.endsWith(".svg") -> "image/svg+xml"
                rel.endsWith(".json") -> "application/json"
                rel.endsWith(".txt") -> "text/plain"
                else -> "application/octet-stream"
            }
            val encoding = when {
                rel.endsWith(".html") || rel.endsWith(".css") || rel.endsWith(".svg") || rel.endsWith(".json") -> "utf-8"
                else -> null
            }
            val headers = HashMap<String, String>()
            headers["Cache-Control"] = "no-cache"
            WebResourceResponse(mime, encoding, 200, "OK", headers, assets.open(rel))
        }.getOrNull()
    }

    /**
     * Android 11+ 부터는 엣지투엣지(window.setDecorFitsSystemWindows(false))로 그리고
     * 상태바·내비게이션 바·키보드(IME) 높이만큼 루트 뷰에 직접 여백을 준다.
     * → 화면이 상태바/내비게이션 바에 가려지는 문제를 원천 차단한다.
     */
    private fun applyWindowInsets(content: View) {
        val night = isNightMode()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            applyBarAppearance(night)
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.TRANSPARENT
            content.setOnApplyWindowInsetsListener { v, insets ->
                runCatching {
                    val bars = insets.getInsets(
                        WindowInsets.Type.systemBars() or
                            WindowInsets.Type.displayCutout() or
                            WindowInsets.Type.ime()
                    )
                    v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                }
                insets
            }
            content.requestApplyInsets()
        } else {
            // Android 10: 기본 시스템 바 여백 위에 그린다
            @Suppress("DEPRECATION")
            window.statusBarColor = if (night) BG_DARK else BG_LIGHT
            @Suppress("DEPRECATION")
            window.navigationBarColor = if (night) BG_DARK else BG_LIGHT
        }
    }

    /** 앱 내 화면 모드(라이트/다크)에 맞춰 상태바·내비게이션 바 아이콘 밝기를 바꾼다. */
    fun applyBarAppearance(dark: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val controller = window.insetsController ?: return
            val lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            controller.setSystemBarsAppearance(if (dark) 0 else lightBars, lightBars)
        }
    }

    fun showToast(msg: String) {
        runCatching { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
    }

    fun sharePlainText(title: String, text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(send, title)
        runCatching { startActivity(chooser) }.onFailure { showToast("공유 화면을 열지 못했어요") }
    }

    // =====================================================================
    // v2.0: 전화 · 문자 (위험 권한 없음 — ACTION_DIAL / ACTION_SENDTO)
    // =====================================================================

    private fun cleanPhone(raw: String?): String {
        val s = (raw ?: "").trim()
        if (s.isEmpty()) return ""
        val sb = StringBuilder()
        for ((i, ch) in s.withIndex()) {
            if (ch.isDigit()) sb.append(ch)
            else if (ch == '+' && i == 0) sb.append(ch)
        }
        return sb.toString()
    }

    /** 원터치 전화: 다이얼 화면만 열고 실제 발신은 수현님이 누른다. CALL_PHONE 권한 불필요. */
    fun dial(rawPhone: String?): Boolean {
        val number = cleanPhone(rawPhone)
        if (number.isBlank()) {
            showToast("연락처가 없어요")
            return false
        }
        return runCatching {
            val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
            startActivity(intent)
            true
        }.getOrElse {
            showToast("전화 앱을 열지 못했어요")
            false
        }
    }

    /**
     * 문자 앱 열기: ACTION_SENDTO(smsto:) + sms_body.
     * 단체는 세미콜론(`;`)으로 잇고, 열리지 않으면 쉼표(`,`)로 다시 시도한다.
     * SEND_SMS 권한 없음 — 메시지 앱에서 수현님이 보내기를 누른다.
     */
    fun openSms(numbersIn: List<String>?, body: String?): Boolean {
        val nums = (numbersIn ?: emptyList()).map { cleanPhone(it) }.filter { it.isNotBlank() }.distinct()
        if (nums.isEmpty()) {
            showToast("연락처가 없어요")
            return false
        }
        val text = body ?: ""
        val separators = if (nums.size > 1) listOf(";", ",") else listOf(";")
        for (sep in separators) {
            val ok = runCatching {
                val uri = Uri.parse("smsto:" + nums.joinToString(sep))
                val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                    putExtra("sms_body", text)
                    putExtra("exit_on_sent", true)
                }
                startActivity(intent)
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        showToast("문자 앱을 열지 못했어요")
        return false
    }

    // =====================================================================
    // v2.0: 증권 파일 첨부 (SAF persistable URI · 읽기 전용 · 위험 권한 없음)
    // =====================================================================

    fun pickAttachment() {
        if (awaitingJsonPick) return
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf", "image/*"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        runCatching {
            awaitingJsonPick = true
            startActivityForResult(intent, REQ_PICK_ATTACH)
        }.onFailure {
            awaitingJsonPick = false
            showToast("파일 선택 화면을 열지 못했어요")
        }
    }

    private fun handlePickedAttachment(uri: Uri) {
        runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val name = displayName(uri) ?: "증권 파일"
        val mime = contentResolver.getType(uri) ?: guessMime(name)
        val js = "(function(){try{if(window.__onPickedAttachment)window.__onPickedAttachment(" +
            org.json.JSONObject.quote(uri.toString()) + "," +
            org.json.JSONObject.quote(name) + "," +
            org.json.JSONObject.quote(mime) + ");return 'ok';}catch(e){return 'err';}})()"
        evaluateJs(js)
    }

    /** 저장해 둔 첨부 URI를 폰의 PDF·사진 뷰어로 연다. */
    fun openAttachment(uriStr: String?, mime: String?): Boolean {
        if (uriStr.isNullOrBlank()) return false
        return runCatching {
            val uri = Uri.parse(uriStr)
            val m = mime?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                ?: (contentResolver.getType(uri) ?: "*/*")
            val view = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, m)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(view)
            true
        }.getOrElse {
            showToast("이 파일을 열 수 있는 앱이 없어요")
            false
        }
    }

    // =====================================================================
    // v2.0: 통화요약 JSON 자동 가져오기 (persistable SAF URI + 앱 열 때마다 재읽기)
    // =====================================================================

    private fun syncPrefs() = getSharedPreferences(SYNC_PREFS, MODE_PRIVATE)

    fun pickSyncFile() {
        if (awaitingJsonPick) return
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf("application/json", "text/plain", "application/octet-stream")
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        runCatching {
            awaitingJsonPick = true
            startActivityForResult(intent, REQ_PICK_SYNC)
        }.onFailure {
            awaitingJsonPick = false
            showToast("파일 선택 화면을 열지 못했어요")
        }
    }

    private fun handlePickedSyncFile(uri: Uri) {
        runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val name = displayName(uri) ?: "보험영업일지-일정.json"
        syncPrefs().edit()
            .putString("uri", uri.toString())
            .putString("name", name)
            .putBoolean("auto", true)
            .putLong("lastAt", 0L)
            .putString("lastMsg", "")
            .apply()
        triggerAutoSync(true)
    }

    fun getSyncInfo(): String {
        return runCatching {
            val sp = syncPrefs()
            val o = org.json.JSONObject()
            val uri = sp.getString("uri", null)
            o.put("connected", !uri.isNullOrBlank())
            o.put("name", sp.getString("name", "") ?: "")
            o.put("auto", sp.getBoolean("auto", true))
            o.put("lastAt", sp.getLong("lastAt", 0L))
            o.put("lastMsg", sp.getString("lastMsg", "") ?: "")
            o.toString()
        }.getOrDefault("{}")
    }

    fun setSyncAuto(on: Boolean) {
        syncPrefs().edit().putBoolean("auto", on).apply()
        if (on) triggerAutoSync(false)
    }

    fun clearSyncFile() {
        val sp = syncPrefs()
        val uriStr = sp.getString("uri", null)
        if (!uriStr.isNullOrBlank()) {
            runCatching {
                contentResolver.releasePersistableUriPermission(
                    Uri.parse(uriStr), Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        sp.edit()
            .remove("uri").remove("name").remove("lastAt").remove("lastMsg")
            .putBoolean("auto", true)
            .apply()
    }

    /**
     * 저장된 URI를 다시 읽어 window.__onSyncJson(text, forced)로 넘긴다.
     * 중복 제거 병합은 JS가 한다. forced=false(앱 열 때 자동)이면 새 항목이 없을 때 조용히 넘어간다.
     */
    fun triggerAutoSync(force: Boolean) {
        val sp = syncPrefs()
        val uriStr = sp.getString("uri", null)
        if (uriStr.isNullOrBlank()) {
            if (force) showToast("먼저 가져올 파일을 골라 주세요")
            return
        }
        val auto = sp.getBoolean("auto", true)
        if (!force && !auto) return
        if (!webReady) return
        if (syncInFlight) return
        val now = System.currentTimeMillis()
        if (!force && now - lastSyncStartedAt < 2000L) return
        lastSyncStartedAt = now
        syncInFlight = true
        val uri = runCatching { Uri.parse(uriStr) }.getOrNull()
        if (uri == null) {
            syncInFlight = false
            return
        }
        Thread {
            val text = readUriText(uri, MAX_JSON_BYTES)
            runOnUiThread {
                syncInFlight = false
                if (text == null) {
                    syncPrefs().edit()
                        .putLong("lastAt", System.currentTimeMillis())
                        .putString("lastMsg", "파일을 읽지 못했어요. 「파일 고르기」로 다시 연결해 주세요")
                        .apply()
                    if (force) showToast("파일을 읽지 못했어요. 드라이브 파일 접근을 다시 연결해 주세요")
                    notifySyncRefresh()
                } else {
                    syncPrefs().edit().putLong("lastAt", System.currentTimeMillis()).apply()
                    val js = "(function(){try{if(window.__onSyncJson)window.__onSyncJson(" +
                        org.json.JSONObject.quote(text) + "," + (if (force) "true" else "false") +
                        ");return 'ok';}catch(e){return 'err';}})()"
                    evaluateJs(js)
                }
            }
        }.start()
    }

    fun recordSyncResult(addedTodos: Int, addedCusts: Int, ok: Boolean) {
        val msg = if (ok) {
            if (addedTodos + addedCusts > 0) "새 일정 ${addedTodos}건 · 고객 ${addedCusts}명 추가" else "새로 추가된 일정 없음"
        } else "일정 JSON 형식이 아니거나 가져올 항목이 없어요"
        syncPrefs().edit()
            .putLong("lastAt", System.currentTimeMillis())
            .putString("lastMsg", msg)
            .apply()
    }

    private fun notifySyncRefresh() {
        evaluateJs("(function(){try{if(window.__onSyncRefresh)window.__onSyncRefresh();return 'ok';}catch(e){return 'err';}})()")
    }

    // =====================================================================
    // v2.0: 공유 대상 (ACTION_SEND) · 웹 준비 알림
    // =====================================================================

    /** 웹 페이지 부팅이 끝나면 JS가 호출한다: 공유 대기 내용 전달 + 자동 동기화 시작. */
    fun onWebReady() {
        runOnUiThread {
            webReady = true
            deliverPendingShareIfReady()
            triggerAutoSync(false)
        }
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent == null || intent.action != Intent.ACTION_SEND) return
        val type = intent.type ?: "text/plain"
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: ""
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        val stream: Uri? = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        val preferStream = stream != null && (type == "application/json" || text.isNullOrBlank())
        if (!text.isNullOrBlank() && !preferStream) {
            pendingShareText = text
            pendingShareName = subject
            pendingShareMime = type
            deliverPendingShareIfReady()
            return
        }
        if (stream != null) {
            Thread {
                val body = readUriText(stream, MAX_SHARE_BYTES)
                runOnUiThread {
                    if (body != null) {
                        pendingShareText = body
                        pendingShareName = subject.ifBlank { displayName(stream) ?: "공유 파일" }
                        pendingShareMime = type
                    } else {
                        showToast("공유한 내용을 읽지 못했어요")
                    }
                    deliverPendingShareIfReady()
                }
            }.start()
        }
    }

    private fun deliverPendingShareIfReady() {
        val text = pendingShareText ?: return
        if (!webReady) return
        pendingShareText = null
        val name = pendingShareName ?: ""
        val mime = pendingShareMime ?: "text/plain"
        pendingShareName = null
        pendingShareMime = null
        val js = "(function(){try{if(window.__onSharedContent)window.__onSharedContent(" +
            org.json.JSONObject.quote(text) + "," +
            org.json.JSONObject.quote(mime) + "," +
            org.json.JSONObject.quote(name) + ");return 'ok';}catch(e){return 'err';}})()"
        evaluateJs(js)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        runCatching { handleShareIntent(intent) }
    }

    override fun onResume() {
        super.onResume()
        runCatching { triggerAutoSync(false) }
    }

    private fun evaluateJs(js: String) {
        runCatching { webView?.post { runCatching { webView?.evaluateJavascript(js, null) } } }
    }

    // =====================================================================
    // v1.5: 통화요약 일정 한 번만 가져오기 (레거시 브리지) · 파일 읽기 도우미
    // =====================================================================

    fun openJsonPicker() {
        if (awaitingJsonPick) return
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf("application/json", "text/plain", "application/octet-stream")
            )
        }
        runCatching {
            awaitingJsonPick = true
            startActivityForResult(intent, REQ_PICK_JSON)
        }.onFailure {
            awaitingJsonPick = false
            showToast("파일 선택 화면을 열지 못했어요")
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK_JSON && requestCode != REQ_PICK_SYNC && requestCode != REQ_PICK_ATTACH) return
        awaitingJsonPick = false
        if (resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        when (requestCode) {
            REQ_PICK_JSON -> deliverPickedJson(uri)
            REQ_PICK_SYNC -> handlePickedSyncFile(uri)
            REQ_PICK_ATTACH -> handlePickedAttachment(uri)
        }
    }

    private fun deliverPickedJson(uri: Uri) {
        val text = readUriText(uri, MAX_JSON_BYTES)
        if (text == null) {
            showToast("파일을 읽지 못했어요")
            return
        }
        val js = "(function(){try{if(window.__onPickedJson)window.__onPickedJson(" +
            org.json.JSONObject.quote(text) + ");return 'ok';}catch(e){return 'err';}})()"
        evaluateJs(js)
    }

    /** content:// URI를 UTF-8 문자열로 읽는다. maxBytes를 넘거나 실패하면 null. */
    private fun readUriText(uri: Uri, maxBytes: Int): String? {
        return runCatching {
            val input = contentResolver.openInputStream(uri) ?: throw IllegalStateException("empty")
            input.use { ins ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) throw IllegalStateException("too large")
                    out.write(buf, 0, n)
                }
                String(out.toByteArray(), Charsets.UTF_8).removePrefix("\uFEFF")
            }
        }.getOrNull()
    }

    private fun displayName(uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx) else null
                } else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun guessMime(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".pdf") -> "application/pdf"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".webp") -> "image/webp"
            else -> "application/octet-stream"
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        val wv = webView
        if (failedToBuild || wv == null) {
            super.onBackPressed()
            return
        }
        // 앱 안의 모달 닫기 → 다른 탭이면 할일 탭으로 → 그것도 아니면 앱 종료
        wv.evaluateJavascript(BACK_JS) { result ->
            if (result != "true") {
                if (!isFinishing && !isDestroyed) finish()
            }
        }
    }

    /** buildRoot() 자체가 실패했을 때라도 빈 화면 대신 오류 내용을 보여 준다. */
    private fun fallbackView(e: Throwable): View {
        val night = isNightMode()
        val msg = runCatching { e.javaClass.name + ": " + (e.message ?: "") }.getOrDefault("알 수 없는 오류")
        val tv = TextView(this).apply {
            text = "보험 영업일지 화면을 열지 못했어요.\n\n" + msg + "\n\n앱을 다시 열어도 계속되면 이 내용을 알려 주세요."
            textSize = 14f
            setTextColor(if (night) TEXT_DARK_MODE else TEXT_LIGHT_MODE)
            setTextIsSelectable(true)
            setPadding(dp(24), dp(48), dp(24), dp(24))
        }
        return ScrollView(this).apply {
            setBackgroundColor(if (night) BG_DARK else BG_LIGHT)
            addView(
                tv,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
    }

    private fun isNightMode(): Boolean {
        return (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    private fun isDebuggable(): Boolean {
        return (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val ASSET_HOST = "appassets.androidplatform.net"
        private const val ASSET_PATH_PREFIX = "/assets/"
        private const val ASSET_URL = "https://appassets.androidplatform.net/assets/index.html"
        private const val ASSET_PREFIX = "https://appassets.androidplatform.net/assets/"
        private const val BACK_JS =
            "(function(){try{return !!(window.__handleBack&&window.__handleBack());}catch(e){return false;}})()"
        private const val REQ_PICK_JSON = 4105
        private const val REQ_PICK_SYNC = 4106
        private const val REQ_PICK_ATTACH = 4107
        private const val MAX_JSON_BYTES = 2 * 1024 * 1024
        private const val MAX_SHARE_BYTES = 512 * 1024
        private const val SYNC_PREFS = "ins_log_sync"
        private val BG_LIGHT = Color.parseColor("#DCE9F9")
        private val BG_DARK = Color.parseColor("#151C2C")
        private val TEXT_LIGHT_MODE = Color.parseColor("#273047")
        private val TEXT_DARK_MODE = Color.parseColor("#EEF3FC")
    }
}
