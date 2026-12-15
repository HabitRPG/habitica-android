package com.habitrpg.android.habitica.models.tasks

import com.habitrpg.android.habitica.R
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.collections.shouldBeUnique
import io.kotest.matchers.shouldBe

class TaskColorTest :
    WordSpec({
        // The first value of each color, from worst to best
        val steps = listOf(-21.0, -20.0, -10.0, -1.0, 1.0, 5.0, 10.0)
        val shades: Map<String, (Task) -> Int> =
            mapOf(
                "lightest" to { it.lightestTaskColor },
                "extraExtraLight" to { it.extraExtraLightTaskColor },
                "extraLight" to { it.extraLightTaskColor },
                "light" to { it.lightTaskColor },
                "medium" to { it.mediumTaskColor },
                "dark" to { it.darkTaskColor },
                "extraDark" to { it.extraDarkTaskColor },
                "lowSaturation" to { it.lowSaturationTaskColor },
                "extraExtraDark" to { it.extraExtraDarkTaskColor },
                "darkest" to { it.darkestTaskColor },
            )

        fun task(value: Double) = Task().apply { this.value = value }

        "task colors" should {
            shades.forEach { (name, shade) ->
                "have seven steps for $name" {
                    steps.map { shade(task(it)) }.shouldBeUnique()
                }

                "change exactly at the limits for $name" {
                    steps.drop(1).zipWithNext().forEach { (start, next) ->
                        shade(task(next - 0.01)) shouldBe shade(task(start))
                    }
                }
            }

            "go from maroon to blue" {
                task(-21.0).mediumTaskColor shouldBe R.color.maroon_50
                task(0.0).mediumTaskColor shouldBe R.color.yellow_10
                task(10.0).mediumTaskColor shouldBe R.color.blue_50
            }
        }
    })
