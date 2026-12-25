package com.friday.jarvis2.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class JarvisAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Tracks active foreground package for contextual commands
        event?.packageName?.let { lastActivePackage = it.toString() }
    }

    override fun onInterrupt() {}

    fun clickNodeByText(targetText: String): Boolean {
        return try {
            val root = rootInActiveWindow ?: return false
            val matches = root.findAccessibilityNodeInfosByText(targetText)
            val node = matches?.firstOrNull { it.isClickable || it.parent?.isClickable == true }
            if (node != null) {
                val target: AccessibilityNodeInfo = if (node.isClickable) node else node.parent ?: node
                target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set

        @Volatile
        var lastActivePackage: String = ""
            private set

        fun isConnected(): Boolean = instance != null
    }
}
