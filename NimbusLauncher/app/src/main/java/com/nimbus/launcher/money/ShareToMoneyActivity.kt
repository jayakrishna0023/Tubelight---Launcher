package com.nimbus.launcher.money

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** Public text-only entry point. Never forward a sender's component, URI grants or receipt extras. */
class ShareToMoneyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            if (intent.action != Intent.ACTION_SEND || intent.type != "text/plain") return
            val text = runCatching { intent.getCharSequenceExtra(Intent.EXTRA_TEXT) }.getOrNull() ?: return
            if (text.length !in 1..SharedText.MAX_INPUT) return
            startActivity(Intent(this, PaySheetActivity::class.java)
                .setAction(Intent.ACTION_SEND)
                .setType("text/plain")
                .setIdentifier(java.util.UUID.randomUUID().toString())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(Intent.EXTRA_TEXT, text.toString()))
        } finally {
            finish()
        }
    }
}
