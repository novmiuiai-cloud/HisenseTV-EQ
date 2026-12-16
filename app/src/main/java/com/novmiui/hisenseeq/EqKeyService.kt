package com.novmiui.hisenseeq

import android.accessibilityservice.AccessibilityService
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

class EqKeyService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.scanCode == 362 || event.keyCode == KeyEvent.KEYCODE_GUIDE) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                AudioFxService.toggleOverlay(this)
            }
            return true
        }
        return super.onKeyEvent(event)
    }
}
