package com.habitrpg.android.habitica.models.shops

import android.content.Context
import com.habitrpg.android.habitica.R
import com.habitrpg.android.habitica.models.user.Flags
import com.habitrpg.android.habitica.models.user.Stats
import com.habitrpg.android.habitica.models.user.User
import com.habitrpg.shared.habitica.serialization.habiticaJson
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import java.util.Date
import java.util.concurrent.TimeUnit

class ShopItemLogicTest :
    WordSpec({
        // Describes every string as its resource id and arguments
        val context =
            mockk<Context> {
                every { getString(any()) } answers { "${firstArg<Int>()}" }
                every { getString(any(), *anyVararg()) } answers { "${firstArg<Int>()}:${(args[1] as Array<*>).joinToString()}" }
            }

        "imageName" should {
            "fall back to the key" {
                ShopItem().apply { key = "potion" }.imageName shouldBe "shop_potion"
            }

            "use the second part of class names" {
                ShopItem().apply { imageName = "inventory_quest_scroll quest_dilatory" }.imageName shouldBe "quest_dilatory"
            }

            "use icons for customizations" {
                val item = ShopItem().apply { purchaseType = "customization" }
                item.imageName = "shirt_black"
                item.imageName shouldBe "icon_shirt_black"
                item.imageName = "icon_shirt_black"
                item.imageName shouldBe "icon_shirt_black"
            }
        }

        "canAfford" should {
            val user =
                User().apply {
                    balance = 2.5
                    stats = Stats().apply { gp = 20.5 }
                }

            fun canAfford(
                currency: String,
                value: Int,
                quantity: Int = 1,
                user: User? = null,
            ) = ShopItem()
                .apply {
                    this.currency = currency
                    this.value = value
                }.canAfford(user, quantity)

            "compare the full price with the right currency" {
                canAfford("gold", 10, 2, user) shouldBe true
                canAfford("gold", 10, 3, user) shouldBe false
                canAfford("gems", 5, 2, user) shouldBe true
                canAfford("gems", 11, 1, user) shouldBe false
                canAfford("hourglasses", 1, 1, user) shouldBe false
            }

            "be false without a user unless the item is free" {
                canAfford("gold", 1) shouldBe false
                canAfford("gems", 0) shouldBe true
            }
        }

        "locked reasons" should {
            fun condition(json: String) = habiticaJson.decodeFromString<ShopItemUnlockCondition>(json)

            "prefer the unlock condition" {
                val item =
                    ShopItem().apply {
                        unlockCondition = condition("""{"condition":"party invite"}""")
                        level = 5
                    }
                item.lockedReason(context) shouldBe "${R.string.party_invite}"
                item.shortLockedReason(context) shouldBe "${R.string.party_invite_short}"
            }

            "name the quest before in a series" {
                val item =
                    ShopItem().apply {
                        key = "moonstone3"
                        previous = "moonstone2"
                    }
                item.lockedReason(context) shouldBe "${R.string.unlock_previous}:2"
                item.shortLockedReason(context) shouldBe "${R.string.unlock_previous_short}:2"
            }

            "name the level" {
                ShopItem().apply { level = 15 }.lockedReason(context) shouldBe "${R.string.unlock_level}:15"
                ShopItem().apply { level = 15 }.shortLockedReason(context) shouldBe "${R.string.level_unabbreviated}:15"
            }

            "not exist for available items" {
                ShopItem().lockedReason(context) shouldBe null
                ShopItem().shortLockedReason(context) shouldBe null
            }

            "explain every unlock condition" {
                mapOf(
                    """{"condition":"login reward","incentiveThreshold":5}""" to
                        ("${R.string.login_incentive_count}:5" to "${R.string.login_incentive_short_count}:5"),
                    """{"condition":"login reward"}""" to ("${R.string.login_incentive}" to "${R.string.login_incentive_short}"),
                    """{"condition":"create account"}""" to ("${R.string.create_account}" to "${R.string.create_account_short}"),
                    """{"condition":"something new"}""" to ("" to ""),
                ).forEach { (json, reasons) ->
                    val condition = condition(json)
                    condition.readableUnlockCondition(context) to condition.shortReadableUnlockCondition(context) shouldBe reasons
                }
            }
        }

        "the rebirth orb" should {
            fun price(
                level: Int,
                daysSinceLast: Long?,
            ) = ShopItem
                .makeRebirthItem(
                    null,
                    User().apply {
                        stats = Stats().apply { lvl = level }
                        flags =
                            Flags().apply {
                                lastFreeRebirth = daysSinceLast?.let { Date(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(it)) }
                            }
                    },
                ).value

            "be free every 45 days from level 100" {
                price(99, null) shouldBe 6
                price(100, null) shouldBe 0
                price(100, 44) shouldBe 6
                price(100, 45) shouldBe 0
                ShopItem.makeRebirthItem(null, null).value shouldBe 6
            }
        }

        "special items" should {
            "have the server paths for pinning" {
                ShopItem.makeGemItem(null).let { listOf(it.pinType, it.path, it.currency) } shouldBe listOf("gem", "special.gems", "gold")
                ShopItem.makeFortifyItem(null).let { listOf(it.pinType, it.path, it.currency) } shouldBe
                    listOf("fortify", "special.fortify", "gems")
            }
        }
    })
