package com.habitrpg.android.habitica.models.user

import com.habitrpg.android.habitica.models.CustomizationFilter
import com.habitrpg.android.habitica.models.inventory.QuestBoss
import com.habitrpg.android.habitica.models.inventory.QuestCollect
import com.habitrpg.android.habitica.models.inventory.QuestContent
import com.habitrpg.android.habitica.models.inventory.QuestDrops
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.realm.RealmList

class ItemsTest :
    WordSpec({
        fun owned(
            key: String,
            count: Int = 1,
        ) = RealmList(
            OwnedItem().apply {
                this.key = key
                numberOwned = count
            },
        )

        "owned items" should {
            "know their type" {
                val items =
                    Items().apply {
                        eggs = owned("Wolf")
                        food = owned("Meat")
                        hatchingPotions = owned("Base")
                        quests = owned("dilatory")
                        special = owned("snowball")
                    }

                fun types() =
                    listOf(items.eggs, items.food, items.hatchingPotions, items.quests, items.special).map { it?.single()?.itemType }
                val expected = listOf("eggs", "food", "hatchingPotions", "quests", "special")
                types() shouldBe expected
                items.eggs?.single()?.itemType = null
                items.setItemTypes()
                types() shouldBe expected
            }
        }

        "hasTransformationItems" should {
            "need at least one usable item" {
                listOf("seafoam", "shinySeed", "snowball", "spookySparkles").forEach {
                    Items().apply { special = owned(it) }.hasTransformationItems shouldBe true
                    Items().apply { special = owned(it, 0) }.hasTransformationItems shouldBe false
                }
                Items().apply { special = owned("birthday") }.hasTransformationItems shouldBe false
                Items().hasTransformationItems shouldBe false
            }
        }

        "buffs" should {
            "keep old stats that are missing in the update" {
                val buffs =
                    Buffs().apply {
                        str = 1f
                        con = 2f
                    }
                buffs.merge(
                    Buffs().apply {
                        str = 5f
                        intelligence = 3f
                    },
                )
                buffs.merge(null)
                listOf(buffs.str, buffs.con, buffs.intelligence, buffs.per) shouldBe listOf(5f, 2f, 3f, null)
            }
        }

        "quest content" should {
            "pass its key on to the parts" {
                val quest =
                    QuestContent().apply {
                        boss = QuestBoss()
                        drop = QuestDrops()
                        key = "dilatory"
                    }
                quest.boss?.key shouldBe "dilatory"
                quest.drop?.key shouldBe "dilatory"
                quest.isBossQuest shouldBe true
            }

            "find the items to collect" {
                val quest = QuestContent().apply { collect = RealmList(QuestCollect().apply { key = "shell" }) }
                quest.getCollectWithKey("shell")?.key shouldBe "shell"
                quest.getCollectWithKey("pearl") shouldBe null
                QuestContent().getCollectWithKey("shell") shouldBe null
                quest.isBossQuest shouldBe false
            }
        }

        "customization filter" should {
            "ignore the order of the months" {
                val filter = CustomizationFilter(months = mutableListOf("01", "02"))
                filter shouldBe CustomizationFilter(months = mutableListOf("02", "01"))
                filter shouldNotBe CustomizationFilter(months = mutableListOf("01"))
            }

            "only count restrictions as filtering" {
                CustomizationFilter(ascending = true).isFiltering shouldBe false
                CustomizationFilter(onlyPurchased = true).isFiltering shouldBe true
                CustomizationFilter(months = mutableListOf("01")).isFiltering shouldBe true
            }
        }
    })
