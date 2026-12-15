package com.habitrpg.android.habitica.widget.glance.theme

import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe

class HabiticaWidgetColorsTest :
    WordSpec({
        "widget task colors" should {
            listOf(
                Triple(-20.1, HabitButtonBarColors.maroonLight, HabitButtonBarColors.maroonMedium),
                Triple(-20.0, HabitButtonBarColors.redLight, HabitButtonBarColors.redMedium),
                Triple(-10.0, HabitButtonBarColors.orangeLight, HabitButtonBarColors.orangeMedium),
                Triple(-1.0, HabitButtonBarColors.yellowLight, HabitButtonBarColors.yellowMedium),
                Triple(1.0, HabitButtonBarColors.greenLight, HabitButtonBarColors.greenMedium),
                Triple(5.0, HabitButtonBarColors.tealLight, HabitButtonBarColors.tealMedium),
                Triple(10.0, HabitButtonBarColors.blueLight, HabitButtonBarColors.blueMedium),
            ).forEach { (value, light, medium) ->
                "match a value of $value" {
                    colorForTaskValueLight(value) shouldBe light
                    colorForHabitValueLight(value) shouldBe light
                    colorForHabitValueMedium(value) shouldBe medium
                }
            }
        }
    })
