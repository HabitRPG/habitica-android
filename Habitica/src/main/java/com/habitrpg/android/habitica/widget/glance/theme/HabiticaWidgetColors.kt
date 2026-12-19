package com.habitrpg.android.habitica.widget.glance.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.glance.material3.ColorProviders
import androidx.glance.unit.ColorProvider
import com.habitrpg.android.habitica.R

private val LightColors =
    lightColorScheme(
        primary = Color(0xFF925CF3),
        onPrimary = Color.White,
        secondary = Color(0xFF6133B4),
        onSecondary = Color.White,
        background = Color(0xFFF9F9F9),
        onBackground = Color(0xFF686274),
        surface = Color(0xFFF9F9F9),
        onSurface = Color(0xFF686274),
        surfaceVariant = Color(0xFFC3C0C7),
        onSurfaceVariant = Color(0xFF878190),
        error = Color(0xFFF74E52),
        onError = Color.White,
    )

private val DarkColors =
    darkColorScheme(
        primary = Color(0xFFBDA8FF),
        onPrimary = Color(0xFF36205D),
        secondary = Color(0xFF925CF3),
        onSecondary = Color.White,
        background = Color(0xFF2B2020),
        onBackground = Color(0xFFD5C8FF),
        surface = Color(0xFF2B2020),
        onSurface = Color(0xFFD5C8FF),
        surfaceVariant = Color(0xFF434074),
        onSurfaceVariant = Color(0xFFBDA8FF),
        error = Color(0xFFFF6165),
        onError = Color.White,
    )

object HabiticaWidgetColorScheme {
    val colors = ColorProviders(light = LightColors, dark = DarkColors)
}

object WidgetColors {
    val background = ColorProvider(R.color.widget_bg)
    val cardBackground = ColorProvider(R.color.widget_card_bg)
    val text = ColorProvider(R.color.widget_text)
    val textSecondary = ColorProvider(R.color.widget_text_secondary)
    val progressTrack = ColorProvider(R.color.widget_progress_track)
    val taskListPrimaryText = ColorProvider(R.color.widget_task_list_primary_text)
    val taskListTaskText = ColorProvider(R.color.widget_task_list_task_text)
    val separator = ColorProvider(R.color.widget_separator)
    val checklistBackground = ColorProvider(R.color.widget_checklist_bg)
    val checklistBackgroundDone = ColorProvider(R.color.widget_checklist_bg_done)
    val checkboxFill = ColorProvider(R.color.checkbox_fill)
    val levelChipBackground = ColorProvider(R.color.widget_level_chip_bg)
    val levelChipText = ColorProvider(R.color.widget_level_chip_text)
    val currencyChipBackground = ColorProvider(R.color.widget_currency_chip_bg)
    val currencyChipText = ColorProvider(R.color.widget_currency_chip_text)
}

object WidgetBarColors {
    val red = Color(0xFFFF6165)
    val orange = Color(0xFFFF944C)
    val yellow = Color(0xFFFFBE5D)
    val green = Color(0xFF24CC8F)
    val teal = Color(0xFF3BCAD7)
    val blue = Color(0xFF50B5E9)
    val purple = Color(0xFF925CF3)
    val gray = Color(0xFF34313A)
}

object HabitButtonBarColors {
    val maroonLight = Color(0xFFDE3F3F)
    val maroonMedium = Color(0xFFC92B2B)
    val maroonDark = Color(0xFF4C0001)
    val redLight = Color(0xFFFF6165)
    val redMedium = Color(0xFFF74E52)
    val redDark = Color(0xFF6C0406)
    val orangeLight = Color(0xFFFF944C)
    val orangeMedium = Color(0xFFFA8537)
    val orangeDark = Color(0xFF7F3300)
    val yellowLight = Color(0xFFFFBE5D)
    val yellowMedium = Color(0xFFFFB445)
    val yellowDark = Color(0xFF794B00)
    val greenLight = Color(0xFF24CC8F)
    val greenMedium = Color(0xFF20B780)
    val greenDark = Color(0xFF005737)
    val tealLight = Color(0xFF3BCAD7)
    val tealMedium = Color(0xFF34B5C1)
    val tealDark = Color(0xFF005158)
    val blueLight = Color(0xFF50B5E9)
    val blueMedium = Color(0xFF46A7D9)
    val blueDark = Color(0xFF033F5E)
}

fun colorForTaskValueLight(value: Double): Color =
    when {
        value < -20.0 -> HabitButtonBarColors.maroonLight
        value < -10.0 -> HabitButtonBarColors.redLight
        value < -1.0 -> HabitButtonBarColors.orangeLight
        value < 1.0 -> HabitButtonBarColors.yellowLight
        value < 5.0 -> HabitButtonBarColors.greenLight
        value < 10.0 -> HabitButtonBarColors.tealLight
        else -> HabitButtonBarColors.blueLight
    }

fun colorForTaskValueMedium(value: Double): Color =
    when {
        value < -20.0 -> HabitButtonBarColors.maroonMedium
        value < -10.0 -> HabitButtonBarColors.redMedium
        value < -1.0 -> HabitButtonBarColors.orangeMedium
        value < 1.0 -> HabitButtonBarColors.yellowMedium
        value < 5.0 -> HabitButtonBarColors.greenMedium
        value < 10.0 -> HabitButtonBarColors.tealMedium
        else -> HabitButtonBarColors.blueMedium
    }

fun colorForTaskValueDark(value: Double): Color =
    when {
        value < -20.0 -> HabitButtonBarColors.maroonDark
        value < -10.0 -> HabitButtonBarColors.redDark
        value < -1.0 -> HabitButtonBarColors.orangeDark
        value < 1.0 -> HabitButtonBarColors.yellowDark
        value < 5.0 -> HabitButtonBarColors.greenDark
        value < 10.0 -> HabitButtonBarColors.tealDark
        else -> HabitButtonBarColors.blueDark
    }
