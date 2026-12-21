package com.habitrpg.common.habitica.extensions

import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe

class DataBindingUtilsTest :
    WordSpec({
        afterEach { DataBindingUtils.disableAnimations = false }

        "getFullFilename" should {
            "use png by default" {
                DataBindingUtils.getFullFilename("shop_potion") shouldBe "shop_potion.png"
            }

            "use the requested format" {
                DataBindingUtils.getFullFilename("shop_potion", "gif") shouldBe "shop_potion.gif"
            }

            "use gif for animated sprites" {
                DataBindingUtils.getFullFilename("background_airship") shouldBe "background_airship.gif"
            }

            "use png for animated sprites if animations are disabled" {
                DataBindingUtils.getFullFilename("background_airship", disableAnimations = true) shouldBe "background_airship.png"
                DataBindingUtils.disableAnimations = true
                DataBindingUtils.getFullFilename("background_airship") shouldBe "background_airship.png"
            }

            "replace names that differ from the file" {
                DataBindingUtils.getFullFilename("Pet-Wolf-Cerberus") shouldBe "BackerOnly-Pet-CerberusPup.gif"
                DataBindingUtils.getFullFilename("armor_special_1") shouldBe "ContributorOnly-Equip-CrystalArmor.png"
                DataBindingUtils.getFullFilename("handleless_black") shouldBe "chair_handleless_black.png"
            }
        }

        "existsAsImage" should {
            "reject missing and incomplete names" {
                DataBindingUtils.existsAsImage(null) shouldBe false
                DataBindingUtils.existsAsImage("shop_") shouldBe false
                DataBindingUtils.existsAsImage("shop_potion") shouldBe true
            }
        }
    })
