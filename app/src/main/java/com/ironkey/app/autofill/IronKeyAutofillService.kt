package com.ironkey.app.autofill

import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.Intent
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import com.ironkey.app.IronKeyApp
import com.ironkey.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class IronKeyAutofillService : AutofillService() {

    data class ParsedFields(
        val usernameId: AutofillId?,
        val passwordId: AutofillId?,
        val webDomain: String?,
        val packageName: String?
    )

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        val structure = request.fillContexts.lastOrNull()?.structure ?: run {
            callback.onSuccess(null)
            return
        }

        val parsed = parseStructure(structure)
        if (parsed.usernameId == null && parsed.passwordId == null) {
            callback.onSuccess(null)
            return
        }

        val app = application as IronKeyApp
        if (!app.session.isUnlocked()) {
            val authIntent = Intent(this, AutofillUnlockActivity::class.java).apply {
                putExtra(AutofillUnlockActivity.EXTRA_USERNAME_ID, parsed.usernameId)
                putExtra(AutofillUnlockActivity.EXTRA_PASSWORD_ID, parsed.passwordId)
                putExtra(AutofillUnlockActivity.EXTRA_DOMAIN, parsed.webDomain ?: parsed.packageName ?: "")
            }
            val pendingIntent = PendingIntent.getActivity(
                this,
                1001,
                authIntent,
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
                setTextViewText(android.R.id.text1, "Sblocca IronKey Vault")
            }

            val ids = listOfNotNull(parsed.usernameId, parsed.passwordId).toTypedArray()
            val response = FillResponse.Builder()
                .setAuthentication(ids, pendingIntent.intentSender, presentation)
                .build()
            callback.onSuccess(response)
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            val dao = app.session.dao()
            if (dao == null) {
                callback.onSuccess(null)
                return@launch
            }
            val queryKey = (parsed.webDomain ?: parsed.packageName ?: "")
                .removePrefix("www.")
                .substringBefore(".")
            val matches = if (queryKey.length >= 2) {
                dao.findLoginsForDomain(queryKey)
            } else {
                dao.getAllActiveEntries().filter { it.type == "LOGIN" }.take(5)
            }

            if (matches.isEmpty()) {
                callback.onSuccess(null)
                return@launch
            }

            val responseBuilder = FillResponse.Builder()
            for (entry in matches.take(8)) {
                val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_2).apply {
                    setTextViewText(android.R.id.text1, "IronKey · ${entry.title}")
                    setTextViewText(android.R.id.text2, entry.username)
                }
                val datasetBuilder = Dataset.Builder()
                parsed.usernameId?.let { id ->
                    if (entry.username.isNotBlank()) {
                        datasetBuilder.setValue(id, AutofillValue.forText(entry.username), presentation)
                    }
                }
                parsed.passwordId?.let { id ->
                    if (entry.password.isNotBlank()) {
                        datasetBuilder.setValue(id, AutofillValue.forText(entry.password), presentation)
                    }
                }
                runCatching { responseBuilder.addDataset(datasetBuilder.build()) }
            }
            callback.onSuccess(responseBuilder.build())
        }
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        callback.onSuccess()
    }

    private fun parseStructure(structure: AssistStructure): ParsedFields {
        var usernameId: AutofillId? = null
        var passwordId: AutofillId? = null
        var webDomain: String? = null
        val pkgName = structure.activityComponent?.packageName

        fun traverse(node: AssistStructure.ViewNode) {
            if (webDomain == null && !node.webDomain.isNullOrBlank()) {
                webDomain = node.webDomain
            }
            val hints = node.autofillHints?.map { it.lowercase() } ?: emptyList()
            val idEntry = node.idEntry?.lowercase() ?: ""
            val hintText = node.hint?.toString()?.lowercase() ?: ""
            val inputType = node.inputType

            val isPassword = hints.any { it.contains("password") } ||
                idEntry.contains("pass") ||
                hintText.contains("password") ||
                (inputType and 0x00000080 != 0) // TYPE_TEXT_VARIATION_PASSWORD

            val isUsername = !isPassword && (
                hints.any { it.contains("username") || it.contains("email") } ||
                    idEntry.contains("user") || idEntry.contains("email") || idEntry.contains("login") ||
                    hintText.contains("email") || hintText.contains("utente") || hintText.contains("username")
                )

            if (isPassword && passwordId == null && node.autofillId != null) {
                passwordId = node.autofillId
            } else if (isUsername && usernameId == null && node.autofillId != null) {
                usernameId = node.autofillId
            }

            for (i in 0 until node.childCount) {
                traverse(node.getChildAt(i))
            }
        }

        for (i in 0 until structure.windowNodeCount) {
            traverse(structure.getWindowNodeAt(i).rootViewNode)
        }
        return ParsedFields(usernameId, passwordId, webDomain, pkgName)
    }
}
