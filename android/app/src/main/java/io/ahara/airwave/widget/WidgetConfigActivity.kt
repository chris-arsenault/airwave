package io.ahara.airwave.widget

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import io.ahara.airwave.R

class WidgetConfigActivity : Activity() {
    private lateinit var serverUrl: EditText
    private lateinit var useAuth: CheckBox
    private lateinit var saveButton: Button
    private lateinit var signOutButton: Button
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.config_activity)

        serverUrl = findViewById(R.id.server_url)
        useAuth = findViewById(R.id.use_auth)
        saveButton = findViewById(R.id.save_button)
        signOutButton = findViewById(R.id.sign_out_button)
        status = findViewById(R.id.config_status)

        serverUrl.setText(AirwavePrefs.serverUrl(this))
        useAuth.isChecked = AirwavePrefs.authRequired(this)
        SecureTokenStore.load(this)?.let {
            status.text = getString(R.string.status_signed_in, it.username)
        }
        updateAuthFields()

        useAuth.setOnCheckedChangeListener { _, _ -> updateAuthFields() }
        saveButton.setOnClickListener { saveOrSignIn() }
        signOutButton.setOnClickListener {
            AirwaveAuthManager.signOut(this)
            status.setText(R.string.status_signed_out)
            updateAuthFields()
        }

        handleAuthIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthIntent(intent)
    }

    private fun handleAuthIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != CognitoOAuthClient.REDIRECT_SCHEME) return
        setIntent(Intent(intent).apply { data = null })

        when (uri.path) {
            CognitoOAuthClient.LOGOUT_PATH -> {
                AirwaveAuthManager.signOut(this)
                status.setText(R.string.status_signed_out)
                updateAuthFields()
            }
            CognitoOAuthClient.REDIRECT_PATH -> {
                useAuth.isChecked = true
                setBusy(true)
                status.setText(R.string.status_signing_in)
                val appContext = applicationContext
                Thread {
                    runCatching { AirwaveAuthManager.completeSignIn(appContext, uri) }.fold(
                        onSuccess = { session ->
                            runOnUiThread {
                                if (isFinishing || isDestroyed) return@runOnUiThread
                                setBusy(false)
                                val url = serverUrl.text.toString().trim()
                                    .ifBlank { AirwavePrefs.serverUrl(this) }
                                if (url.startsWith("http://") || url.startsWith("https://")) {
                                    saveConnection(url, true)
                                    status.text = getString(
                                        R.string.status_signed_in_refreshing,
                                        session.username,
                                    )
                                    refreshWidget()
                                } else {
                                    status.text = getString(R.string.status_signed_in, session.username)
                                    updateAuthFields()
                                }
                            }
                        },
                        onFailure = { error ->
                            runOnUiThread {
                                if (isFinishing || isDestroyed) return@runOnUiThread
                                setBusy(false)
                                status.text = error.message ?: getString(R.string.status_auth_failed)
                                updateAuthFields()
                            }
                        },
                    )
                }.start()
            }
        }
    }

    private fun saveOrSignIn() {
        val url = serverUrl.text.toString().trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            status.setText(R.string.status_invalid_server_url)
            return
        }

        if (!useAuth.isChecked) {
            AirwaveAuthManager.signOut(this)
            saveConnection(url, false)
            status.setText(R.string.status_saved_refreshing)
            refreshWidget()
            return
        }

        if (SecureTokenStore.load(this) != null) {
            saveConnection(url, true)
            status.setText(R.string.status_saved_refreshing)
            refreshWidget()
            return
        }

        saveConnection(url, true)
        val authorizeUri = AirwaveAuthManager.startSignIn(this)
        try {
            startActivity(Intent(Intent.ACTION_VIEW, authorizeUri))
            status.setText(R.string.status_opening_browser)
        } catch (_: ActivityNotFoundException) {
            AirwaveAuthManager.signOut(this)
            status.setText(R.string.status_no_browser)
            updateAuthFields()
        }
    }

    private fun saveConnection(url: String, authRequired: Boolean) {
        AirwavePrefs.setServerUrl(this, url)
        AirwavePrefs.setAuthRequired(this, authRequired)
    }

    private fun refreshWidget() {
        AirwaveWidgetProvider.refreshAsync(this)
        setResult(RESULT_OK)
        updateAuthFields()
    }

    private fun updateAuthFields() {
        val authEnabled = useAuth.isChecked
        val signedIn = SecureTokenStore.load(this) != null
        signOutButton.visibility = if (authEnabled && signedIn) View.VISIBLE else View.GONE
        saveButton.text = if (authEnabled && !signedIn) {
            getString(R.string.action_sign_in_save)
        } else {
            getString(R.string.action_save_refresh)
        }
    }

    private fun setBusy(busy: Boolean) {
        saveButton.isEnabled = !busy
        signOutButton.isEnabled = !busy
        useAuth.isEnabled = !busy
        serverUrl.isEnabled = !busy
    }
}
