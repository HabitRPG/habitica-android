package com.habitrpg.android.habitica.widget.glance.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.size
import androidx.glance.unit.ColorProvider
import com.habitrpg.android.habitica.R

@Composable
private fun scoreUpCd(): String = stringRes(R.string.widget_score_up_cd)

@Composable
private fun scoreDownCd(): String = stringRes(R.string.widget_score_down_cd)

@Composable
fun HabitButtonBar(
    showUp: Boolean,
    showDown: Boolean,
    barColor: Color,
    downBarColor: Color,
    iconColor: Color,
    isTall: Boolean,
    onUpClick: Action,
    onDownClick: Action,
    modifier: GlanceModifier = GlanceModifier,
) {
    Box(modifier = modifier) {
        Image(
            provider = ImageProvider(R.drawable.widget_habit_bar_top),
            contentDescription = null,
            modifier = GlanceModifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(ColorProvider(barColor)),
        )
        when {
            showUp && showDown && isTall -> {
                StackedDirections(
                    downBarColor = downBarColor,
                    iconColor = iconColor,
                    onUpClick = onUpClick,
                    onDownClick = onDownClick,
                )
            }

            showUp && showDown -> {
                SplitDirections(
                    downBarColor = downBarColor,
                    iconColor = iconColor,
                    onUpClick = onUpClick,
                    onDownClick = onDownClick,
                )
            }

            showUp -> {
                SingleDirection(
                    iconRes = R.drawable.habit_plus,
                    description = scoreUpCd(),
                    iconColor = iconColor,
                    onClick = onUpClick,
                )
            }

            showDown -> {
                SingleDirection(
                    iconRes = R.drawable.habit_minus,
                    description = scoreDownCd(),
                    iconColor = iconColor,
                    onClick = onDownClick,
                )
            }
        }
    }
}

@Composable
private fun SplitDirections(
    downBarColor: Color,
    iconColor: Color,
    onUpClick: Action,
    onDownClick: Action,
) {
    Row(modifier = GlanceModifier.fillMaxSize()) {
        DirectionRegion(
            iconRes = R.drawable.habit_plus,
            description = scoreUpCd(),
            iconColor = iconColor,
            onClick = onUpClick,
            modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
        )
        DirectionRegion(
            iconRes = R.drawable.habit_minus,
            description = scoreDownCd(),
            iconColor = iconColor,
            onClick = onDownClick,
            modifier =
                GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
                    .background(
                        ImageProvider(R.drawable.widget_habit_bar_top_right),
                        colorFilter = ColorFilter.tint(ColorProvider(downBarColor)),
                    ),
        )
    }
}

@Composable
private fun StackedDirections(
    downBarColor: Color,
    iconColor: Color,
    onUpClick: Action,
    onDownClick: Action,
) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        DirectionRegion(
            iconRes = R.drawable.habit_plus,
            description = scoreUpCd(),
            iconColor = iconColor,
            onClick = onUpClick,
            modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
        )
        DirectionRegion(
            iconRes = R.drawable.habit_minus,
            description = scoreDownCd(),
            iconColor = iconColor,
            onClick = onDownClick,
            modifier = GlanceModifier.defaultWeight().fillMaxWidth().background(ColorProvider(downBarColor)),
        )
    }
}

@Composable
private fun SingleDirection(
    iconRes: Int,
    description: String,
    iconColor: Color,
    onClick: Action,
) {
    DirectionRegion(
        iconRes = iconRes,
        description = description,
        iconColor = iconColor,
        onClick = onClick,
        modifier = GlanceModifier.fillMaxSize(),
    )
}

@Composable
private fun DirectionRegion(
    iconRes: Int,
    description: String,
    iconColor: Color,
    onClick: Action,
    modifier: GlanceModifier,
    circleSize: Dp = 32.dp,
    iconSize: Dp = 16.dp,
) {
    Box(
        modifier = modifier.clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                GlanceModifier
                    .size(circleSize)
                    .cornerRadius(circleSize / 2)
                    .background(ColorProvider(Color.White.copy(alpha = 0.25f))),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(iconRes),
                contentDescription = description,
                modifier = GlanceModifier.size(iconSize),
                colorFilter = ColorFilter.tint(ColorProvider(iconColor)),
            )
        }
    }
}
