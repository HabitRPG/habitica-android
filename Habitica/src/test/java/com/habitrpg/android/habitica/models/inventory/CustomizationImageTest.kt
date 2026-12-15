package com.habitrpg.android.habitica.models.inventory

import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe
import java.util.Date

class CustomizationImageTest :
    WordSpec({
        fun customization(
            type: String,
            identifier: String?,
            category: String? = null,
            set: String? = null,
        ) = Customization().apply {
            this.type = type
            this.identifier = identifier
            this.category = category
            customizationSet = set
        }

        "images" should {
            "depend on type, category, size and hair color" {
                mapOf(
                    customization("skin", "ddc994") to "skin_ddc994",
                    customization("shirt", "black") to "slim_shirt_black",
                    customization("hair", "red", "color") to "hair_bangs_1_red",
                    customization("hair", "2", "flower") to "hair_flower_2",
                    customization("hair", "3", "beard") to "hair_beard_3_brown",
                    customization("background", "beach") to "background_beach",
                    customization("chair", "black") to "chair_black",
                    customization("unknown", "1") to null,
                ).forEach { (customization, image) ->
                    customization.getImageName("slim", "brown") shouldBe image
                    customization.getIconName("slim", "brown") shouldBe
                        if (customization.category == "color") "icon_color_hair_bangs_1_red" else image?.let { "icon_$it" }
                }
            }

            "not exist for empty customizations" {
                listOf(null, "", "none", "0").forEach { customization("skin", it).getImageName("slim", "brown") shouldBe null }
            }
        }

        "paths" should {
            "include the set or category" {
                customization("background", "beach", set = "062014").apply { customizationSet = "2014.06" }.path shouldBe
                    "backgrounds.backgrounds062014.beach"
                customization("shirt", "convict", set = "specialShirts").path shouldBe "shirt.specialShirts.convict"
                customization("hair", "red", "color").path shouldBe "hair.color.red"
                customization("hair", "red", "color").unlockPath shouldBe "hair.color.red"
                customization("skin", "ddc994").unlockPath shouldBe "skin.ddc994"
            }
        }

        "purchasable" should {
            val past = Date(1)
            val future = Date(System.currentTimeMillis() + 100_000)

            "respect the availability dates" {
                fun purchasable(
                    from: Date?,
                    until: Date?,
                ) = Customization()
                    .apply {
                        availableFrom = from
                        availableUntil = until
                    }.purchasable
                purchasable(null, null) shouldBe true
                purchasable(past, future) shouldBe true
                purchasable(future, null) shouldBe false
                purchasable(past, past) shouldBe false
            }
        }

        "isUsable" should {
            "need a purchase only if there is a price" {
                Customization().isUsable(false) shouldBe true
                Customization().apply { price = 0 }.isUsable(false) shouldBe true
                Customization().apply { price = 2 }.isUsable(false) shouldBe false
                Customization().apply { price = 2 }.isUsable(true) shouldBe true
            }
        }
    })
