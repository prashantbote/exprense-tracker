package com.example.expense_tracker_app.ui

import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContracts

/** The phone's file picker, opened in the automatic backup folder. If that folder is missing, the picker opens as usual. */
class OpenBackup : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent = super.createIntent(context, input).putExtra(
        DocumentsContract.EXTRA_INITIAL_URI,
        DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download/Expense Tracker"),
    )
}
