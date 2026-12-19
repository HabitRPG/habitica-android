package com.habitrpg.android.habitica.widget

import androidx.glance.appwidget.GlanceAppWidget
import com.habitrpg.android.habitica.widget.glance.widgets.TodoTaskListGlanceWidget

class TodoListWidgetProvider : BaseWidgetProvider() {
    override val glanceAppWidget: GlanceAppWidget = TodoTaskListGlanceWidget()
}
