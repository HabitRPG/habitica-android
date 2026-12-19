package com.habitrpg.android.habitica.widget.glance.actions

import android.content.Intent
import androidx.glance.action.Action
import androidx.glance.appwidget.action.actionStartActivity
import com.habitrpg.android.habitica.ui.activities.FullProfileActivity

fun openProfileAction(userID: String?): Action {
    if (userID.isNullOrEmpty()) return openAppAction()
    val intent = Intent(Intent.ACTION_VIEW)
    intent.setClassName("com.habitrpg.android.habitica", FullProfileActivity::class.java.name)
    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    intent.putExtra("userID", userID)
    return actionStartActivity(intent)
}
