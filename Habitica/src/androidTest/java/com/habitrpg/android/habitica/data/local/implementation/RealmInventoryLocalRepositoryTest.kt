package com.habitrpg.android.habitica.data.local.implementation

import com.habitrpg.android.habitica.models.inventory.Egg
import com.habitrpg.android.habitica.models.inventory.Equipment
import com.habitrpg.android.habitica.models.inventory.EquipmentSet
import com.habitrpg.android.habitica.models.inventory.Food
import com.habitrpg.android.habitica.models.inventory.HatchingPotion
import com.habitrpg.android.habitica.models.inventory.ItemEvent
import com.habitrpg.android.habitica.models.inventory.Mount
import com.habitrpg.android.habitica.models.inventory.Pet
import com.habitrpg.android.habitica.models.inventory.QuestContent
import com.habitrpg.android.habitica.models.inventory.SpecialItem
import com.habitrpg.android.habitica.models.shops.ShopItem
import com.habitrpg.android.habitica.models.user.Gear
import com.habitrpg.android.habitica.models.user.Items
import com.habitrpg.android.habitica.models.user.OwnedEquipment
import com.habitrpg.android.habitica.models.user.OwnedMount
import com.habitrpg.android.habitica.models.user.OwnedPet
import com.habitrpg.android.habitica.models.user.Stats
import com.habitrpg.android.habitica.models.user.User
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.realm.RealmList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RealmInventoryLocalRepositoryTest : RealmTestCase() {
    private val repo get() = RealmInventoryLocalRepository(realm)

    private fun equipment(
        key: String,
        type: String = "weapon",
        klass: String = "warrior",
        gearSet: String = "",
        mystery: String = "",
    ) = Equipment().apply {
        this.key = key
        this.type = type
        this.klass = klass
        this.gearSet = gearSet
        this.mystery = mystery
    }

    private fun userOwningGear(vararg owned: Pair<String, Boolean>) =
        user().apply {
            items!!.gear =
                Gear().apply {
                    this.owned =
                        RealmList(
                            *owned
                                .map { (k, o) ->
                                    OwnedEquipment().apply {
                                        key = k
                                        this.owned = o
                                    }
                                }.toTypedArray(),
                        )
                }
        }

    private fun userWithItems() =
        user().apply {
            items!!.apply {
                eggs!!.addAll(listOf(ownedItem("Wolf", "eggs", 2), ownedItem("Fox", "eggs", 0)))
                hatchingPotions!!.add(ownedItem("Red", "hatchingPotions", 1))
                food!!.add(ownedItem("Meat", "food", 3))
                quests!!.add(ownedItem("dilatory", "quests", 1))
                special!!.add(ownedItem("inventory_present", "special", 2))
                pets!!.add(
                    OwnedPet().apply {
                        key = "Wolf-Base"
                        trained = 5
                    },
                )
            }
        }

    @Test
    fun questContentAndEquipmentLookups() =
        realmTest {
            insert(QuestContent().apply { key = "q1" }, QuestContent().apply { key = "q2" })
            insert(equipment("sword"), equipment("shield", type = "shield"), equipment("hat", type = "head", gearSet = "set1"))
            repo.getQuestContent(listOf("q1")).first().map { it.key } shouldContainExactly listOf("q1")
            repo.getQuestContent("q2").first()!!.key shouldBe "q2"
            repo.getEquipment(listOf("sword", "hat")).first().map { it.key } shouldContainExactlyInAnyOrder listOf("sword", "hat")
            repo.getEquipment("shield").first().type shouldBe "shield"
            repo.getEquipmentType("head", "set1").first().map { it.key } shouldContainExactly listOf("hat")
        }

    @Test
    fun ownedEquipmentRespectsOwnedFlag() =
        realmTest {
            insert(
                equipment("sword"),
                equipment("lostSword"),
                equipment("hat", type = "head"),
                equipment("armoire1", type = "armor", klass = "armoire"),
                equipment("armoire2", klass = "armoire"),
                equipment("armoire3", klass = "armoire"),
            )
            insert(userOwningGear("sword" to true, "lostSword" to false, "hat" to true, "armoire1" to true))
            repo.getOwnedEquipment(USER_ID).first().map { it.key } shouldContainExactlyInAnyOrder listOf("sword", "hat", "armoire1")
            repo.getOwnedEquipment(USER_ID, "weapon").first().map { it.key } shouldContainExactly listOf("sword")
            repo.getArmoireRemainingCount(USER_ID).first() shouldBe 2
        }

    @Test
    fun markAsOwned() =
        realmTest {
            insert(userOwningGear("sword" to false))
            repo.markAsOwned(equipment("sword"), true)
            liveUser().items!!.gear!!.owned!!.elementAt(0).owned shouldBe true
        }

    @Test
    fun incrementGemsBought() =
        realmTest {
            insert(user())
            repo.incrementGemsBought(USER_ID, 4)
            repo.incrementGemsBought(USER_ID, 1)
            repo.incrementGemsBought("unknown", 1)
            liveUser().purchased!!.plan!!.gemsBought shouldBe 5
        }

    @Test
    fun getOwnedItemsByTypeFiltersZero() =
        realmTest {
            insert(userWithItems())
            repo.getOwnedItems("eggs", USER_ID, false).first().map { it.key } shouldContainExactly listOf("Wolf")
            repo.getOwnedItems("eggs", USER_ID, true).first().map { it.key } shouldContainExactly listOf("Wolf", "Fox")
            repo.getOwnedItems("hatchingPotions", USER_ID, false).first().map { it.key } shouldContainExactly listOf("Red")
            repo.getOwnedItems("food", USER_ID, false).first().map { it.key } shouldContainExactly listOf("Meat")
            repo.getOwnedItems("quests", USER_ID, false).first().map { it.key } shouldContainExactly listOf("dilatory")
            repo.getOwnedItems("special", USER_ID, false).first().map { it.key } shouldContainExactly listOf("inventory_present")
            repo.getOwnedItems("unknown", USER_ID, true).first().map { it.key } shouldContainExactly emptyList()
        }

    @Test
    fun getOwnedItemsMapKeyedByKeyAndType() =
        realmTest {
            insert(userWithItems())
            repo.getOwnedItems(USER_ID, false).first().keys shouldContainExactlyInAnyOrder
                listOf("Wolf-eggs", "Red-hatchingPotions", "Meat-food", "dilatory-quests", "inventory_present-special")
            repo.getOwnedItems(USER_ID, true).first().keys.size shouldBe 6
        }

    @Test
    fun getOwnedItem() =
        realmTest {
            insert(userWithItems())
            repo.getOwnedItem(USER_ID, "eggs", "Wolf", false).first().numberOwned shouldBe 2
            repo.getOwnedItem(USER_ID, "food", "Meat", false).first().numberOwned shouldBe 3
            repo.getOwnedItem(USER_ID, "hatchingPotions", "Red", false).first().numberOwned shouldBe 1
            repo.getOwnedItem(USER_ID, "quests", "dilatory", false).first().numberOwned shouldBe 1
            repo.getOwnedItem(USER_ID, "eggs", "Fox", true).first().numberOwned shouldBe 0
            // zero-count items are filtered out, so the flow never emits
            withTimeoutOrNull(200) { repo.getOwnedItem(USER_ID, "eggs", "Fox", false).first() }.shouldBeNull()
        }

    @Test
    fun changeOwnedCountByKey() =
        realmTest {
            insert(userWithItems())
            repo.changeOwnedCount("eggs", "Wolf", USER_ID, 3)
            liveUser().items!!.eggs!!.first { it.key == "Wolf" }.numberOwned shouldBe 5
        }

    @Test
    fun changeOwnedCountAndSetOwnedCountOnManagedItem() =
        realmTest {
            insert(userWithItems())
            repo.changeOwnedCount(liveUser().items!!.food!!.elementAt(0), -1)
            repo.changeOwnedCount(liveUser().items!!.food!!.elementAt(0), null)
            liveUser().items!!.food!!.elementAt(0).numberOwned shouldBe 2
            repo.setOwnedCount(liveUser().items!!.food!!.elementAt(0), 9)
            liveUser().items!!.food!!.elementAt(0).numberOwned shouldBe 9
        }

    @Test
    fun getItemsByClassAndKeys() =
        realmTest {
            insert(Egg().apply { key = "Wolf" }, Egg().apply { key = "Fox" })
            insert(Food().apply { key = "Meat" })
            insert(HatchingPotion().apply { key = "Red" })
            insert(QuestContent().apply { key = "dilatory" })
            insert(SpecialItem().apply { key = "snowball" })
            repo.getItems(Egg::class.java).first().map { it.key } shouldContainExactlyInAnyOrder listOf("Wolf", "Fox")
            repo.getItems(Egg::class.java, arrayOf("Fox")).first().map { it.key } shouldContainExactly listOf("Fox")
            repo.getItem("eggs", "Wolf").first().shouldBeInstanceOf<Egg>()
            repo.getItem("food", "Meat").first().shouldBeInstanceOf<Food>()
            repo.getItem("hatchingPotions", "Red").first().shouldBeInstanceOf<HatchingPotion>()
            repo.getItem("quests", "dilatory").first().shouldBeInstanceOf<QuestContent>()
            repo.getItem("special", "snowball").first().shouldBeInstanceOf<SpecialItem>()
            repo.getItem("whatever", "Fox").first().key shouldBe "Fox"
        }

    @Test
    fun petsAndMountsQueries() =
        realmTest {
            fun pet(
                key: String,
                type: String,
            ) = Pet().apply {
                this.key = key
                this.type = type
                animal = key.split("-")[0]
                color = key.split("-")[1]
            }

            fun mount(
                key: String,
                type: String,
            ) = Mount().apply {
                this.key = key
                this.type = type
                animal = key.split("-")[0]
                color = key.split("-")[1]
            }
            insert(pet("Wolf-Red", "drop"), pet("Fox-Base", "drop"), pet("Wolf-Base", "drop"), pet("Wolf-Ghost", "premium"))
            insert(mount("Wolf-Red", "drop"), mount("Fox-Base", "drop"), mount("Wolf-Ghost", "premium"))
            repo.getPets().first().map { it.type to it.animal } shouldContainExactly
                listOf("drop" to "Fox", "drop" to "Wolf", "drop" to "Wolf", "premium" to "Wolf")
            repo.getPets("Wolf", "drop", null).first().map { it.key } shouldContainExactly listOf("Wolf-Base", "Wolf-Red")
            repo.getPets(null, null, "Base").first().map { it.key } shouldContainExactly listOf("Fox-Base", "Wolf-Base")
            repo.getMounts().first().map { it.key } shouldContainExactly listOf("Fox-Base", "Wolf-Red", "Wolf-Ghost")
            repo.getMounts("Wolf", null, null).first().map { it.key } shouldContainExactly listOf("Wolf-Red", "Wolf-Ghost")
            repo.getMounts(null, "premium", "Ghost").first().map { it.key } shouldContainExactly listOf("Wolf-Ghost")
        }

    @Test
    fun ownedPetsAndMounts() =
        realmTest {
            insert(
                userWithItems().apply {
                    items!!.pets!!.add(
                        OwnedPet().apply {
                            key = "Fox-Base"
                            trained = 0
                        },
                    )
                    items!!.mounts!!.addAll(
                        listOf(
                            OwnedMount().apply {
                                key = "Wolf-Base"
                                owned = true
                            },
                            OwnedMount().apply {
                                key = "Fox-Base"
                                owned = false
                            },
                        ),
                    )
                },
            )
            repo.getOwnedPets(USER_ID).first().map { it.key } shouldContainExactly listOf("Wolf-Base")
            repo.getOwnedMounts(USER_ID).first().map { it.key } shouldContainExactly listOf("Wolf-Base")
        }

    @Test
    fun hatchAndUnhatchPet() =
        realmTest {
            insert(userWithItems())
            repo.hatchPet("Wolf", "Red", USER_ID)
            liveUser().items!!.apply {
                eggs!!.first { it.key == "Wolf" }.numberOwned shouldBe 1
                hatchingPotions!!.elementAt(0).numberOwned shouldBe 0
                pets!!.map { it.key to it.trained } shouldContainExactly listOf("Wolf-Base" to 5, "Wolf-Red" to 5)
            }
            repo.unhatchPet("Wolf", "Red", USER_ID)
            liveUser().items!!.apply {
                eggs!!.first { it.key == "Wolf" }.numberOwned shouldBe 2
                hatchingPotions!!.elementAt(0).numberOwned shouldBe 1
                pets!!.map { it.key } shouldContainExactly listOf("Wolf-Base")
            }
        }

    @Test
    fun hatchPetWithoutEggOrPotionDoesNothing() =
        realmTest {
            insert(userWithItems())
            repo.hatchPet("Dragon", "Red", USER_ID)
            repo.hatchPet("Wolf", "Golden", USER_ID)
            repo.hatchPet("Wolf", "Red", "unknown")
            liveUser().items!!.pets!!.size shouldBe 1
            liveUser().items!!.eggs!!.first { it.key == "Wolf" }.numberOwned shouldBe 2
        }

    @Test
    fun feedPetTrainsAndRaisesMount() =
        realmTest {
            insert(userWithItems())
            repo.feedPet("Meat", "Wolf-Base", 20, USER_ID)
            liveUser().items!!.pets!!.elementAt(0).trained shouldBe 20
            liveUser().items!!.food!!.elementAt(0).numberOwned shouldBe 2
            liveUser().items!!.mounts!!.size shouldBe 0
            repo.feedPet("Meat", "Wolf-Base", -1, USER_ID)
            liveUser().items!!.mounts!!.map { it.key to it.owned } shouldContainExactly listOf("Wolf-Base" to true)
            repo.feedPet("Cake", "Wolf-Base", 5, USER_ID)
            repo.feedPet("Meat", "Fox-Base", 5, USER_ID)
            liveUser().items!!.food!!.elementAt(0).numberOwned shouldBe 1
        }

    @Test
    fun decrementMysteryItemCount() =
        realmTest {
            insert(userWithItems().apply { purchased!!.plan!!.mysteryItemCount = 3 })
            repo.decrementMysteryItemCount(liveUser())
            repo.decrementMysteryItemCount(null)
            liveUser().items!!.special!!.elementAt(0).numberOwned shouldBe 1
            liveUser().purchased!!.plan!!.mysteryItemCount shouldBe 2
        }

    @Test
    fun inAppRewardsAreReplaced() =
        realmTest {
            fun item(key: String) = ShopItem().apply { this.key = key }
            insert(item("stale"), item("kept"))
            repo.saveInAppRewards(listOf(item("kept"), item("new")))
            repo.getInAppRewards().first().map { it.key } shouldContainExactlyInAnyOrder listOf("kept", "new")
            repo.getInAppReward("new").first().key shouldBe "new"
        }

    @Test
    fun saveItemsReplacesUserItemsAndSetsTypes() =
        realmTest {
            insert(userWithItems())
            repo.save(Items().apply { food = RealmList(ownedItem("Cake", "", 4)) }, USER_ID)
            repo.save(Items(), "unknown")
            liveUser().items!!.food!!.map { it.key to it.itemType } shouldContainExactly listOf("Cake" to "food")
            liveUser().items!!.eggs!!.size shouldBe 0
        }

    @Test
    fun soldItemCopiesItemsAndStats() =
        realmTest {
            insert(userWithItems())
            val updated =
                User().apply {
                    items = Items().apply { food = RealmList(ownedItem("Meat", "food", 2)) }
                    stats =
                        Stats().apply {
                            hp = 1.0
                            mp = 2.0
                            exp = 3.0
                            gp = 4.0
                        }
                }
            val result = repo.soldItem(USER_ID, updated)
            result.id shouldBe USER_ID
            liveUser().items!!.food!!.elementAt(0).numberOwned shouldBe 2
            liveUser().stats!!.gp shouldBe 4.0
            liveUser().stats!!.hp shouldBe 1.0
            repo.soldItem("unknown", updated) shouldBe updated
        }

    @Test
    fun latestMysteryItemAndSetMatchCurrentMonth() =
        realmTest {
            val month = SimpleDateFormat("yyyyMM", Locale.US).format(Date())
            insert(
                equipment("armor_mystery_$month", mystery = month),
                equipment("armor_mystery_201401", mystery = "201401"),
            )
            insert(
                EquipmentSet().apply { key = "mystery-$month" },
                EquipmentSet().apply { key = "mystery-201401" },
            )
            repo.getLatestMysteryItem().first().key shouldBe "armor_mystery_$month"
            val (item, set) = repo.getLatestMysteryItemAndSet().first()
            item.key shouldBe "armor_mystery_$month"
            set!!.key shouldBe "mystery-$month"
        }

    @Test
    fun availableLimitedItemsOnlyIncludesRunningEvents() =
        realmTest {
            val running =
                ItemEvent().apply {
                    start = Date(System.currentTimeMillis() - 100_000)
                    end = Date(System.currentTimeMillis() + 100_000)
                }
            val over =
                ItemEvent().apply {
                    start = Date(0)
                    end = Date(1000)
                }
            insert(
                Egg().apply {
                    key = "limitedEgg"
                    event = running
                },
            )
            insert(
                Egg().apply {
                    key = "oldEgg"
                    event = over
                },
            )
            insert(
                Food().apply {
                    key = "limitedFood"
                    event = running
                },
            )
            insert(
                HatchingPotion().apply {
                    key = "limitedPotion"
                    event = running
                },
            )
            insert(
                QuestContent().apply {
                    key = "limitedQuest"
                    event = running
                },
            )
            repo.getAvailableLimitedItems().first().map { it.key } shouldContainExactlyInAnyOrder
                listOf("limitedEgg", "limitedFood", "limitedPotion", "limitedQuest")
        }

    @Test
    fun limitedItemsFlowDoesNotEmitWhenNothingIsAvailable() =
        realmTest {
            withTimeoutOrNull(200) { repo.getAvailableLimitedItems().take(1).toList() }.shouldBeNull()
        }
}
