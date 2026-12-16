package com.novmiui.hisenseeq

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

class EqKeyService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            Log.i("EqKeyService", "KEY_DOWN keyCode=${event.keyCode} scanCode=${event.scanCode}")
        }
        if (event.scanCode == 362 || event.keyCode == KeyEvent.KEYCODE_GUIDE || event.scanCode == 240) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                AudioFxService.toggleOverlay(this)
            }
            return true
        }
        return super.onKeyEvent(event)
    }
}
