package app.insurancelog

import android.content.Context
import android.content.SharedPreferences
import android.webkit.JavascriptInterface

/**
 * WebView <-> Android bridge. The web app keeps all of its data as key/value strings
 * (todos, customers, policies, logs, theme settings) and this class stores them in
 * SharedPreferences("ins_log_store", MODE_PRIVATE) so nothing depends on WebView cache.
 *
 * v1.1: keys()/getAllJson() build JSON by hand and never throw into the WebView bridge.
 * v1.5: pickJsonFile() opens the SAF picker for the schedule JSON.
 * v2.0: dial / smsOne / smsMany / openAttachment / pickAttachment / pickSyncFile /
 *       getSyncInfo / setSyncAuto / clearSyncFile / syncNow / onWebReady / recordSyncResult.
 *       Everything uses ACTION_DIAL, ACTION_SENDTO, ACTION_OPEN_DOCUMENT or ACTION_VIEW —
 *       no dangerous permissions at all, and no network access anywhere.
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

    /** v1.5: 통화요약 일정 JSON을 한 번만 골라 가져온다. */
    @JavascriptInterface
    fun pickJsonFile() {
        activity.runOnUiThread {
            runCatching { activity.openJsonPicker() }
        }
    }

    // ---------------------------------------------------------------
    // v2.0: 전화 · 문자
    // (JS 브리지 메서드는 JavaBridge 스레드에서 불리므로 UI 스레드로 넘겨 실행)
    // ---------------------------------------------------------------

    private fun onUi(block: () -> Boolean): Boolean {
        var result = false
        val latch = java.util.concurrent.CountDownLatch(1)
        activity.runOnUiThread {
            result = runCatching(block).getOrDefault(false)
            latch.countDown()
        }
        runCatching { latch.await(3, java.util.concurrent.TimeUnit.SECONDS) }
        return result
    }

    /** 원터치 전화 (ACTION_DIAL — 다이얼 화면만 연다. CALL_PHONE 권한 없음). */
    @JavascriptInterface
    fun dial(phone: String?): Boolean {
        return onUi { activity.dial(phone) }
    }

    /** 개별 문자 (ACTION_SENDTO smsto: + sms_body). */
    @JavascriptInterface
    fun smsOne(phone: String?, body: String?): Boolean {
        return onUi { activity.openSms(listOf(phone ?: ""), body) }
    }

    /** 단체 문자: numbers는 `;` `,` 줄바꿈으로 이어 보낸다. */
    @JavascriptInterface
    fun smsMany(numbers: String?, body: String?): Boolean {
        val list = (numbers ?: "").split(';', ',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        return onUi { activity.openSms(list, body) }
    }

    // ---------------------------------------------------------------
    // v2.0: 증권 첨부 (SAF persistable URI)
    // ---------------------------------------------------------------

    /** 증권 PDF·사진을 고르는 파일 선택기 열기. 결과는 window.__onPickedAttachment로 전달. */
    @JavascriptInterface
    fun pickAttachment() {
        activity.runOnUiThread {
            runCatching { activity.pickAttachment() }
        }
    }

    /** 저장해 둔 첨부 URI 열기 (PDF·사진 뷰어). */
    @JavascriptInterface
    fun openAttachment(uri: String?, mime: String?): Boolean {
        return onUi { activity.openAttachment(uri, mime) }
    }

    // ---------------------------------------------------------------
    // v2.0: 통화요약 JSON 자동 가져오기
    // ---------------------------------------------------------------

    /** 자동 가져오기 파일 연결: 파일 선택기로 고른 JSON을 persistable 권한으로 기억한다. */
    @JavascriptInterface
    fun pickSyncFile() {
        activity.runOnUiThread {
            runCatching { activity.pickSyncFile() }
        }
    }

    /** { connected, name, auto, lastAt, lastMsg } JSON 문자열. */
    @JavascriptInterface
    fun getSyncInfo(): String {
        return runCatching { activity.getSyncInfo() }.getOrDefault("{}")
    }

    @JavascriptInterface
    fun setSyncAuto(on: Boolean) {
        activity.runOnUiThread {
            runCatching { activity.setSyncAuto(on) }
        }
    }

    @JavascriptInterface
    fun clearSyncFile() {
        activity.runOnUiThread {
            runCatching { activity.clearSyncFile() }
        }
    }

    /** 저장된 파일을 지금 다시 읽어 병합한다. */
    @JavascriptInterface
    fun syncNow() {
        activity.runOnUiThread {
            runCatching { activity.triggerAutoSync(true) }
        }
    }

    /** 웹 페이지 부팅 완료 알림 → 대기 중인 공유 내용 전달 + 자동 동기화 시작. */
    @JavascriptInterface
    fun onWebReady() {
        runCatching { activity.onWebReady() }
    }

    /** 병합 결과를 저장해 백업 탭의 "마지막 동기화" 안내에 보여 준다. */
    @JavascriptInterface
    fun recordSyncResult(addedTodos: Int, addedCusts: Int, skipped: Int, ok: Boolean) {
        runCatching { activity.recordSyncResult(addedTodos, addedCusts, ok) }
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
