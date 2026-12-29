package app.fluffy.voice.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import app.fluffy.voice.R
import app.fluffy.voice.util.HomePreferences

internal fun Activity.openRuStoreReview() {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.main_pro_review_url))))
        HomePreferences.markReviewInviteSeen(this)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "Не удалось открыть страницу Fluffy в RuStore", Toast.LENGTH_SHORT).show()
    }
}
