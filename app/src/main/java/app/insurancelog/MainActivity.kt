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
 * 보험 영업일지 — 단일 WebView 앱.
 * - assets/index.html 하나에 모든 UI/로직이 인라인으로 들어 있고 외부 요청이 없다.
 * - v1.3부터는 file:// 대신 앱 안의 가상 주소(https://appassets.androidplatform.net/assets/...)로
 *   asset을 직접 돌려준다(shouldInterceptRequest). 번들 글꼴(woff2)·배경 사진이 같은 출처로
 *   로드돼 file:// CORS 제한에 걸리지 않는다. 실제 네트워크 연결은 일어나지 않는다.
 * - 데이터는 AndroidStore(SharedPreferences "ins_log_store")에 저장한다.
 * - INTERNET 권한이 없어 완전 오프라인으로 동작한다.
 */
class MainActivity : Activity() {

    private var webView: WebView? = null
    private var failedToBuild = false
    private var awaitingJsonPick = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { CrashLog.install(this) }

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

    /**
     * v1.5: 통화요약 일정 JSON을 안드로이드 기본 파일 선택기(ACTION_OPEN_DOCUMENT)로 고른다.
     * INTERNET 권한 없이도 시스템 파일 선택기(드라이브 등)에서 한 파일을 받아 읽을 수 있고,
     * 별도 저장소 권한도 필요 없다(선택한 파일 1건에만 임시 접근).
     * 읽은 내용은 window.__onPickedJson(문자열)으로 웹 페이지에 넘긴다.
     */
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
        if (requestCode != REQ_PICK_JSON) return
        awaitingJsonPick = false
        if (resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        deliverPickedJson(uri)
    }

    private fun deliverPickedJson(uri: Uri) {
        val text: String? = runCatching {
            val input = contentResolver.openInputStream(uri) ?: throw IllegalStateException("empty")
            input.use { ins ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_JSON_BYTES) throw IllegalStateException("too large")
                    out.write(buf, 0, n)
                }
                String(out.toByteArray(), Charsets.UTF_8).removePrefix("\uFEFF")
            }
        }.getOrNull()
        if (text == null) {
            showToast("파일을 읽지 못했어요")
            return
        }
        val js = "(function(){try{if(window.__onPickedJson)window.__onPickedJson(" +
            org.json.JSONObject.quote(text) + ");return 'ok';}catch(e){return 'err';}})()"
        webView?.post { runCatching { webView?.evaluateJavascript(js, null) } }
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
        private const val MAX_JSON_BYTES = 2 * 1024 * 1024
        private val BG_LIGHT = Color.parseColor("#DCE9F9")
        private val BG_DARK = Color.parseColor("#151C2C")
        private val TEXT_LIGHT_MODE = Color.parseColor("#273047")
        private val TEXT_DARK_MODE = Color.parseColor("#EEF3FC")
    }
}
