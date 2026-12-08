package com.habitrpg.android.habitica.extensions

import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsetsController
import androidx.core.view.WindowCompat

fun Window.updateStatusBarAppearance(isLight: Boolean) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        return
    }
    WindowCompat.getInsetsController(this, decorView).isAppearanceLightStatusBars = isLight
}

@Suppress("DEPRECATION")
fun Window.setNavigationBarDarkIcons(dark: Boolean) {
    when {
        Build.VERSION_CODES.R <= Build.VERSION.SDK_INT -> {
            insetsController?.setSystemBarsAppearance(
                if (dark) WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS else 0,
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            )
        }

        else -> {
            decorView.systemUiVisibility =
                if (dark) {
                    decorView.systemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                } else {
                    decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
                }
        }
    }
}
