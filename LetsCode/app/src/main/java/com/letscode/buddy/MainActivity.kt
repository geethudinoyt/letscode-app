package com.letscode.buddy

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.letscode.buddy.bridge.AiBridgeService
import com.letscode.buddy.calls.AppVisibility
import com.letscode.buddy.calls.CallCoordinator
import com.letscode.buddy.calls.CallNotifier
import com.letscode.buddy.core.CallReason
import com.letscode.buddy.core.CallRequest
import com.letscode.buddy.ui.AiBridgeNavigation
import com.letscode.buddy.ui.AppRoot
import com.letscode.buddy.ui.AppViewModel
import com.letscode.buddy.ui.CallViewModel
import com.letscode.buddy.ui.ChatViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ServiceLocator.init(applicationContext)
        if (intent?.getBooleanExtra(AiBridgeService.EXTRA_OPEN_AI_BRIDGE, false) == true) {
            AiBridgeNavigation.requestOpen()
            intent.removeExtra(AiBridgeService.EXTRA_OPEN_AI_BRIDGE)
        }
        val launchIntent = intent
        setContent {
            val appVm: AppViewModel = viewModel()
            val chatVm: ChatViewModel = viewModel()
            val callVm: CallViewModel = viewModel()
            AppRoot(appVm, chatVm, callVm)
        }
        if (savedInstanceState == null) handleCallIntent(launchIntent) else clearCallIntent(launchIntent)
    }

    override fun onResume() {
        super.onResume()
        AppVisibility.resumed = true
    }

    override fun onPause() {
        AppVisibility.resumed = false
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(AiBridgeService.EXTRA_OPEN_AI_BRIDGE, false)) {
            AiBridgeNavigation.requestOpen()
            intent.removeExtra(AiBridgeService.EXTRA_OPEN_AI_BRIDGE)
        }
        handleCallIntent(intent)
    }

    private fun handleCallIntent(intent: Intent?) {
        if (intent == null || intent.action != CallNotifier.ACTION_OPEN_CALL) return
        val request = CallRequest(
            title = intent.getStringExtra(CallNotifier.EXTRA_TITLE) ?: "Buddy is calling",
            subtitle = intent.getStringExtra(CallNotifier.EXTRA_SUBTITLE).orEmpty(),
            reason = CallReason.fromKey(intent.getStringExtra(CallNotifier.EXTRA_REASON)),
            note = intent.getStringExtra(CallNotifier.EXTRA_NOTE).orEmpty(),
            autoAccept = intent.getBooleanExtra(CallNotifier.EXTRA_ANSWER, false),
            scheduleId = intent.getLongExtra(CallNotifier.EXTRA_SCHEDULE_ID, -1L),
        )
        CallNotifier.cancelIncoming(applicationContext)
        CallCoordinator.ring(request)
        clearCallIntent(intent)
    }

    private fun clearCallIntent(intent: Intent?) {
        intent?.action = Intent.ACTION_MAIN
    }
}
