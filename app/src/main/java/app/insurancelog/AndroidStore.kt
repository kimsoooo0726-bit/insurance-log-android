package app.insurancelog

import android.content.Context
import android.content.SharedPreferences
import android.webkit.JavascriptInterface

/**
 * WebView <-> Android bridge. The web app keeps all of its data as key/value strings
 * (todos, customers, policies, logs, theme settings) and this class stores them in
 * SharedPreferences("ins_log_store", MODE_PRIVATE) so nothing depends on WebView cache.
 *
 * v1.1 changes:
 *  - keys()/getAllJson() build the JSON text by hand (no org.json dependency) and can
 *    never throw into the WebView bridge.
 *  - setItem()/removeItem() return whether the synchronous commit() succeeded, so the
 *    page can self-check storage at startup.
 *  - ping() lets the page verify the bridge is alive before trusting it.
 *
 * No network access is involved anywhere: the app has no INTERNET permission.
 */
class AndroidStore(private val activity: MainActivity) {

    private fun prefs(): SharedPreferences? = runCatching {
        val ctx = activity.applicationContext ?: activity
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }.getOrNull()

    private fun quote(s: String): String {
        val sb = StringBuilder(s.length + 2)
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch < ' ') sb.append(String.format("\\u%04x", ch.code)) else sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    /** 브리지가 살아 있는지(저장소 파일을 열 수 있는지) 확인한다. */
    @JavascriptInterface
    fun ping(): Boolean = prefs() != null

    @JavascriptInterface
    fun getItem(key: String?): String? {
        if (key == null) return null
        return runCatching { prefs()?.getString(key, null) }.getOrNull()
    }

    /** 저장 성공 여부를 돌려준다(commit 동기 저장). */
    @JavascriptInterface
    fun setItem(key: String?, value: String?): Boolean {
        if (key == null) return false
        return runCatching {
            val p = prefs() ?: return@runCatching false
            val ed = p.edit()
            if (value == null) ed.remove(key) else ed.putString(key, value)
            ed.commit()
        }.getOrDefault(false)
    }

    @JavascriptInterface
    fun removeItem(key: String?): Boolean {
        if (key == null) return false
        return runCatching {
            val p = prefs() ?: return@runCatching false
            p.edit().remove(key).commit()
        }.getOrDefault(false)
    }

    /** 모든 저장 키를 JSON 배열 문자열로 돌려준다. 예: ["todo_t1","theme_accent"] */
    @JavascriptInterface
    fun keys(): String {
        return runCatching {
            val all = prefs()?.all ?: return@runCatching "[]"
            val sb = StringBuilder("[")
            var first = true
            for (k in all.keys) {
                if (!first) sb.append(',')
                first = false
                sb.append(quote(k))
            }
            sb.append(']')
            sb.toString()
        }.getOrDefault("[]")
    }

    /** 모든 키와 원본 문자열 값을 JSON 객체 문자열로 돌려준다. */
    @JavascriptInterface
    fun getAllJson(): String {
        return runCatching {
            val all = prefs()?.all ?: return@runCatching "{}"
            val sb = StringBuilder("{")
            var first = true
            for ((k, v) in all) {
                if (v !is String) continue
                if (!first) sb.append(',')
                first = false
                sb.append(quote(k)).append(':').append(quote(v))
            }
            sb.append('}')
            sb.toString()
        }.getOrDefault("{}")
    }

    /** v1.5: 통화요약 일정 JSON을 고를 수 있게 안드로이드 기본 파일 선택기를 연다.
     *  결과는 MainActivity가 읽어 window.__onPickedJson(text)로 웹 페이지에 전달한다. */
    @JavascriptInterface
    fun pickJsonFile() {
        activity.runOnUiThread {
            runCatching { activity.openJsonPicker() }
        }
    }

    /** JSON 백업 등 긴 글을 공유 시트(카톡·노트·드라이브 등)로 내보낸다. */
    @JavascriptInterface
    fun shareText(title: String?, text: String?) {
        val body = text ?: return
        val label = title ?: "보험 영업일지 백업"
        activity.runOnUiThread {
            runCatching { activity.sharePlainText(label, body) }
        }
    }

    /** 앱의 화면 모드(라이트/다크)에 맞춰 상태바·내비게이션 바 아이콘 색을 맞춘다. */
    @JavascriptInterface
    fun setBarDark(dark: Boolean) {
        activity.runOnUiThread {
            runCatching { activity.applyBarAppearance(dark) }
        }
    }

    @JavascriptInterface
    fun toast(message: String?) {
        val msg = message ?: return
        activity.runOnUiThread {
            runCatching { activity.showToast(msg) }
        }
    }

    companion object {
        const val PREFS_NAME = "ins_log_store"
    }
}
