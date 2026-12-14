package com.ironkey.app.autofill

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.ironkey.app.IronKeyApp
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.data.VaultState
import com.ironkey.app.ui.screens.LockScreen
import com.ironkey.app.ui.theme.IronKeyTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AutofillUnlockActivity : FragmentActivity() {

    companion object {
        const val EXTRA_USERNAME_ID = "extra_username_id"
        const val EXTRA_PASSWORD_ID = "extra_password_id"
        const val EXTRA_DOMAIN = "extra_domain"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )

        val app = application as IronKeyApp
        val usernameId: AutofillId? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_USERNAME_ID, AutofillId::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_USERNAME_ID)
        }
        val passwordId: AutofillId? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_PASSWORD_ID, AutofillId::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_PASSWORD_ID)
        }
        val domain = intent.getStringExtra(EXTRA_DOMAIN) ?: ""

        setContent {
            IronKeyTheme {
                val state by app.session.state.collectAsState()
                var logins by remember { mutableStateOf<List<VaultEntry>>(emptyList()) }

                LaunchedEffect(Unit) {
                    app.session.refreshInitialState()
                }

                LaunchedEffect(state) {
                    if (state == VaultState.UNLOCKED) {
                        logins = withContext(Dispatchers.IO) {
                            val dao = app.session.dao() ?: return@withContext emptyList()
                            val cleanDomain = domain.removePrefix("www.").substringBefore(".")
                            val matched = if (cleanDomain.length >= 2) dao.findLoginsForDomain(cleanDomain) else emptyList()
                            matched.ifEmpty { dao.getAllActiveEntries().filter { it.type == "LOGIN" } }
                        }
                    }
                }

                Surface(modifier = Modifier.fillMaxSize()) {
                    if (state != VaultState.UNLOCKED) {
                        LockScreen(
                            activity = this@AutofillUnlockActivity,
                            session = app.session
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp)
                        ) {
                            Text(
                                text = "Seleziona credenziale per $domain",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(12.dp))
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(logins) { entry ->
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                returnEntry(entry, usernameId, passwordId)
                                            }
                                    ) {
                                        Column(Modifier.padding(16.dp)) {
                                            Text(entry.title, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                entry.username,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun returnEntry(entry: VaultEntry, usernameId: AutofillId?, passwordId: AutofillId?) {
        val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
            setTextViewText(android.R.id.text1, entry.title)
        }
        val datasetBuilder = Dataset.Builder()
        usernameId?.let { id ->
            if (entry.username.isNotBlank()) {
                datasetBuilder.setValue(id, AutofillValue.forText(entry.username), presentation)
            }
        }
        passwordId?.let { id ->
            if (entry.password.isNotBlank()) {
                datasetBuilder.setValue(id, AutofillValue.forText(entry.password), presentation)
            }
        }
        val response = FillResponse.Builder().addDataset(datasetBuilder.build()).build()
        val reply = Intent().apply {
            putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, response)
        }
        setResult(Activity.RESULT_OK, reply)
        finish()
    }
}
