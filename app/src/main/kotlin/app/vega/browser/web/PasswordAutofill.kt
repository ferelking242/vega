package app.vega.browser.web

import android.app.Activity
import android.app.AlertDialog
import android.webkit.JavascriptInterface
import android.view.LayoutInflater
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import app.vega.browser.R
import app.vega.browser.data.Credential
import app.vega.browser.data.Credentials
import app.vega.browser.data.CredentialsRepository
import app.vega.browser.home.DestructiveButton
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The password manager's Android half: injects the capture and autofill scripts, and
 * asks before saving a login the bridge reports.
 *
 * The bridge is attached once and can be called by any page, so nothing it says is
 * trusted: the host must be the page on screen, one prompt at a time, and a login is
 * only offered when it differs from what is already saved.
 */
class PasswordAutofill(
    private val activity: Activity,
    private val store: CredentialsRepository,
    private val enabled: () -> Boolean
) {
    private var webView: WebView? = null
    private var site: String? = null
    private var lastOffered: String? = null
    private val asking = AtomicBoolean(false)

    fun attach(webView: WebView) {
        this.webView = webView
        webView.addJavascriptInterface(Bridge(), CredentialScripts.BRIDGE)
    }

    /** Inject on every committed page: the capture listener, plus autofill when this site has a login. */
    fun onPageFinished(url: String) {
        if (!enabled()) return
        val view = webView ?: return
        site = siteOf(url)
        view.evaluateJavascript(CredentialScripts.capture(), null)
        val current = site ?: return
        val saved = store.find(current) ?: return
        view.evaluateJavascript(CredentialScripts.autofill(saved.username, saved.password), null)
    }

    internal fun onSubmitted(host: String, username: String, password: String) {
        activity.runOnUiThread { offer(host, username, password) }
    }

    private fun offer(host: String, username: String, password: String) {
        if (!enabled() || asking.get()) return
        val target = RegistrableDomain.of(host)
        // Only the page that is actually loaded may propose a login for itself.
        if (target.isBlank() || target != site) return
        if (!Credentials.isSavable(target, password)) return
        if (username.length > MAX_USERNAME) return
        val existing = store.find(target)
        if (existing != null && existing.username == username && existing.password == password) return
        val key = "$target\n$username\n$password"
        if (key == lastOffered) return
        lastOffered = key
        asking.set(true)
        AlertDialog.Builder(activity)
            .setTitle(R.string.save_password_title)
            .setMessage(activity.getString(R.string.save_password_message, target, username.ifBlank { "—" }))
            .setPositiveButton(R.string.save_password_save) { _, _ ->
                store.save(Credential(target, username, password, System.currentTimeMillis()))
                Toast.makeText(activity, R.string.password_saved, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.save_password_not_now, null)
            .setOnDismissListener { asking.set(false) }
            .show()
    }

    private fun siteOf(url: String): String? {
        val host = UrlHost.of(url) ?: return null
        return RegistrableDomain.of(host).ifBlank { null }
    }

    private inner class Bridge {
        @JavascriptInterface
        fun save(host: String?, username: String?, password: String?) {
            if (host == null || password == null) return
            onSubmitted(host, username.orEmpty(), password)
        }
    }

    companion object {
        private const val MAX_USERNAME = 200

        /** The saved logins as a list, each removable, for the Settings row. */
        fun showManager(activity: Activity, store: CredentialsRepository) {
            val items = store.findAll()
            if (items.isEmpty()) {
                AlertDialog.Builder(activity)
                    .setTitle(R.string.passwords_title)
                    .setMessage(R.string.passwords_none)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
                return
            }
            val density = activity.resources.displayMetrics.density
            val list = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                val pad = (12 * density).toInt()
                setPadding(pad, pad, pad, 0)
            }
            for (credential in items) {
                val row = LayoutInflater.from(activity).inflate(R.layout.credential_row, list, false)
                row.findViewById<TextView>(R.id.credentialSite).text = credential.site
                row.findViewById<TextView>(R.id.credentialUser).text =
                    credential.username.ifBlank { activity.getString(R.string.password_no_username) }
                row.contentDescription = activity.getString(
                    R.string.password_row_description, credential.site
                )
                row.setOnClickListener { confirmDelete(activity, store, credential, list) }
                list.addView(row)
            }
            AlertDialog.Builder(activity)
                .setTitle(R.string.passwords_title)
                .setView(ScrollView(activity).apply { addView(list) })
                .setPositiveButton(R.string.close, null)
                .show()
        }

        private fun confirmDelete(
            activity: Activity,
            store: CredentialsRepository,
            credential: Credential,
            list: LinearLayout
        ) {
            AlertDialog.Builder(activity)
                .setTitle(R.string.password_delete_title)
                .setMessage(activity.getString(R.string.password_delete_message, credential.site))
                .setPositiveButton(R.string.delete) { _, _ ->
                    store.remove(credential.site)
                    Toast.makeText(activity, R.string.password_deleted, Toast.LENGTH_SHORT).show()
                    list.removeAllViews()
                    showManager(activity, store)
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
                .also { DestructiveButton.apply(it, AlertDialog.BUTTON_POSITIVE) }
        }
    }
}
