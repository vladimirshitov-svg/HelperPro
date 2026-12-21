package com.zakazhelper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.speech.tts.TextToSpeech
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

class OrderAccessibilityService : AccessibilityService(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var lastClickedTime = 0L
    private var lastSpokenCode = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        tts = TextToSpeech(this, this)
        val info = serviceInfo
        info.eventTypes = AccessibilityEvent.TYPES_ALL_MASK
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        info.flags = info.flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        info.notificationTimeout = 100
        serviceInfo = info
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("ru")
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val root = rootInActiveWindow ?: return

        // 1. Проверяем, не появился ли экран с проверочным кодом (3 цифры)
        val code = findVerificationCode(root)
        if (code != null && code != lastSpokenCode) {
            lastSpokenCode = code
            speak("Код подтверждения: ${code.split("").joinToString(" ")}")
            return
        }

        // 2. Ищем сумму заказа и кнопку "Принять"
        val amounts = findAmounts(root)
        val maxAmount = amounts.maxOrNull() ?: return

        if (maxAmount >= 3000) {
            val now = System.currentTimeMillis()
            if (now - lastClickedTime < 3000) return // антиспам-задержка

            val acceptButton = findAcceptButton(root)
            if (acceptButton != null) {
                acceptButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                lastClickedTime = now
                speak("Заказ $maxAmount, принял")
            }
        }
    }

    private fun findAmounts(root: AccessibilityNodeInfo): List<Int> {
        val result = mutableListOf<Int>()
        val regex = Regex("""(\d[\d\s]*)\s*₸""")
        traverse(root) { node ->
            val text = node.text?.toString() ?: ""
            regex.findAll(text).forEach { match ->
                val num = match.groupValues[1].replace(" ", "").toIntOrNull()
                if (num != null) result.add(num)
            }
        }
        return result
    }

    private fun findAcceptButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var found: AccessibilityNodeInfo? = null
        traverse(root) { node ->
            if (found == null) {
                val text = node.text?.toString() ?: ""
                if (text.contains("Принять", ignoreCase = true) && node.isClickable) {
                    found = node
                }
            }
        }
        return found
    }

    private fun findVerificationCode(root: AccessibilityNodeInfo): String? {
        val regex = Regex("""^\d{3}$""")
        var found: String? = null
        traverse(root) { node ->
            if (found == null) {
                val text = node.text?.toString()?.trim() ?: ""
                if (regex.matches(text)) found = text
            }
        }
        return found
    }

    private fun traverse(node: AccessibilityNodeInfo, action: (AccessibilityNodeInfo) -> Unit) {
        action(node)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            traverse(child, action)
        }
    }

    private fun speak(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "zakaz")
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }
}
