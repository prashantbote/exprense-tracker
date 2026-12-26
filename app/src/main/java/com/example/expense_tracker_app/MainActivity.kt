package com.example.expense_tracker_app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.expense_tracker_app.ui.App
import com.example.expense_tracker_app.ui.AppTheme
import com.example.expense_tracker_app.ui.AppViewModel
import com.example.expense_tracker_app.ui.Panel
import com.example.expense_tracker_app.ui.Tab
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.light(0, 0), SystemBarStyle.light(0, 0))
        if (savedInstanceState == null) handle(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // With the lock on, also hide the screen from the recent-apps preview.
                vm.user.collect { if (it?.appLock == true) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
            }
        }
        setContent { AppTheme { App(vm, this) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onStart() { super.onStart(); vm.onStart() }
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) vm.onStop() }

    private fun handle(intent: Intent) {
        when (intent.action) {
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(vm::readScreenshot)
            ACTION_ADD -> vm.panel = Panel.Add
            ACTION_REVIEW -> { vm.settingsOpen = false; vm.tab = Tab.TRANSACTIONS }
            ACTION_PLAN -> { vm.settingsOpen = false; vm.tab = Tab.PLAN }
        }
    }

    /** True when the phone has a fingerprint, face or screen lock to ask for. */
    fun canUsePhoneLock() = BiometricManager.from(this).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS

    fun askPhoneLock(title: String, onSuccess: () -> Unit) {
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
        }
        val info = BiometricPrompt.PromptInfo.Builder().setTitle(title).setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL).build()
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), callback).authenticate(info)
    }

    companion object {
        const val ACTION_ADD = "com.example.expense_tracker_app.ADD"
        const val ACTION_REVIEW = "com.example.expense_tracker_app.REVIEW"
        const val ACTION_PLAN = "com.example.expense_tracker_app.PLAN"
    }
}
