package com.habitrpg.android.habitica.ui.menu

import android.graphics.drawable.Drawable
import android.os.Bundle
import com.habitrpg.android.habitica.models.user.User

data class HabiticaDrawerItem(
    var transitionId: Int,
    val identifier: String,
    val text: String,
    var icon: Int? = null,
    val isHeader: Boolean = false,
    val preventReselect: Boolean = true,
) {
    constructor(transitionId: Int, identifier: String) : this(transitionId, identifier, "")

    var bundle: Bundle? = null
    var itemViewType: Int? = null
    var subtitle: String? = null
    var subtitleTextColor: Int? = null
    var pillText: String? = null
    var pillBackground: Drawable? = null
    var pillTextColor: Int? = null
    var showBubble: Boolean = false
    var isVisible: Boolean = true
    var isEnabled: Boolean = true

    var user: User? = null
}
