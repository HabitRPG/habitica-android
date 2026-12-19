package com.habitrpg.android.habitica.widget

import androidx.glance.appwidget.GlanceAppWidget
import com.habitrpg.android.habitica.widget.glance.widgets.AvatarStatsGlanceWidget

class AvatarStatsWidgetProvider : BaseWidgetProvider() {
    override val glanceAppWidget: GlanceAppWidget = AvatarStatsGlanceWidget()
}
