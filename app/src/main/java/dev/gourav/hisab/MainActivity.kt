package dev.gourav.hisab

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gourav.hisab.ui.HisabNav
import dev.gourav.hisab.ui.HisabTheme
import dev.gourav.hisab.ui.HisabViewModel
import dev.gourav.hisab.ui.Incoming

class MainActivity : FragmentActivity() {
    private val vm: HisabViewModel by viewModels()
    private var incoming by mutableStateOf<Incoming?>(null)
    private var unlocked by mutableStateOf(false)
    private var leftAt = 0L
    private var asking = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) incoming = read(intent)
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            val s = state?.settings ?: return@setContent
            LaunchedEffect(s.secure) {
                if (s.secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            HisabTheme(s.theme, s.palette, s.black, s.money, s.compact) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (s.lock && !unlocked) {
                        LaunchedEffect(Unit) { unlock() }
                        Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                            Text("Hisab is locked", style = MaterialTheme.typography.headlineSmall)
                            Button({ unlock() }) { Text("Unlock") }
                        }
                    } else HisabNav(vm, state!!, incoming) { incoming = null }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incoming = read(intent)
    }

    override fun onStop() { super.onStop(); leftAt = System.currentTimeMillis() }

    override fun onStart() {
        super.onStart()
        // A quick trip to pick a file shouldn't ask again. A longer absence should.
        if (leftAt > 0 && System.currentTimeMillis() - leftAt > 60_000) unlocked = false
    }

    private fun read(intent: Intent): Incoming? = when (intent.action) {
        Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            // Only files another app has granted, never a raw path into this app's own storage.
            ?.takeIf { it.scheme == "content" && it.authority?.startsWith(packageName) != true }?.let { Incoming(file = it) }
            ?: intent.getStringExtra(Intent.EXTRA_TEXT)?.let { Incoming(text = it) }
        else -> intent.getStringExtra("open")?.let { Incoming(open = it) }
    }

    private fun unlock() {
        if (asking) return
        val ways = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        when (BiometricManager.from(this).canAuthenticate(ways)) {
            BiometricManager.BIOMETRIC_SUCCESS, BiometricManager.BIOMETRIC_STATUS_UNKNOWN -> {}
            // The phone's own lock was removed, so there is nothing left to check against.
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED, BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> { unlocked = true; return }
            else -> {}
        }
        asking = true
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { asking = false; unlocked = true }
            override fun onAuthenticationError(code: Int, message: CharSequence) { asking = false }
        }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock Hisab").setAllowedAuthenticators(ways).build())
    }
}
