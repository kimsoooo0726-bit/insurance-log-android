package app.insurancelog

import android.content.Context
import android.content.SharedPreferences
import android.webkit.JavascriptInterface
import org.json.JSONArray
import org.json.JSONObject

/**
 * WebView <-> Android bridge. The web app keeps all of its data as key/value strings
 * (todos, customers, policies, logs, theme settings) and this class stores them in
 * SharedPreferences("ins_log_store", MODE_PRIVATE) so nothing depends on WebView cache.
 *
 * No network access is involved anywhere: the app has no INTERNET permission.
 */
class AndroidStore(private val activity: MainActivity) {

    private fun prefs(): SharedPreferences? = runCatching {
        activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }.getOrNull()

    @JavascriptInterface
    fun getItem(key: String?): String? {
        if (key == null) return null
        return runCatching { prefs()?.getString(key, null) }.getOrNull()
    }

    @JavascriptInterface
    fun setItem(key: String?, value: String?) {
        if (key == null) return
        runCatching {
            val p = prefs() ?: return@runCatching
            val ed = p.edit()
            if (value == null) ed.remove(key) else ed.putString(key, value)
            ed.commit()
        }
    }

    @JavascriptInterface
    fun removeItem(key: String?) {
        if (key == null) return
        runCatching { prefs()?.edit()?.remove(key)?.commit() }
    }

    /** 모든 저장 키를 JSON 배열 문자열로 돌려준다. 예: ["todo_t1","theme_accent"] */
    @JavascriptInterface
    fun keys(): String {
        return runCatching {
            val arr = JSONArray()
            val all = prefs()?.all
            if (all != null) {
                for (k in all.keys) arr.put(k)
            }
            arr.toString()
        }.getOrDefault("[]")
    }

    /** 모든 키와 원본 문자열 값을 JSON 객체 문자열로 돌려준다. */
    @JavascriptInterface
    fun getAllJson(): String {
        return runCatching {
            val obj = JSONObject()
            val all = prefs()?.all
            if (all != null) {
                for ((k, v) in all) {
                    if (v is String) obj.put(k, v)
                }
            }
            obj.toString()
        }.getOrDefault("{}")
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
