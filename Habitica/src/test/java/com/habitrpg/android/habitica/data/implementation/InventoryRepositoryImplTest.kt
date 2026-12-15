package com.habitrpg.android.habitica.data.implementation

import com.habitrpg.android.habitica.data.ApiClient
import com.habitrpg.android.habitica.data.InventoryRepository
import com.habitrpg.android.habitica.data.local.InventoryLocalRepository
import com.habitrpg.android.habitica.helpers.AppConfigManager
import com.habitrpg.android.habitica.models.inventory.Egg
import com.habitrpg.android.habitica.models.inventory.Equipment
import com.habitrpg.android.habitica.models.inventory.Food
import com.habitrpg.android.habitica.models.inventory.HatchingPotion
import com.habitrpg.android.habitica.models.inventory.Item
import com.habitrpg.android.habitica.models.inventory.Pet
import com.habitrpg.android.habitica.models.inventory.QuestContent
import com.habitrpg.android.habitica.models.responses.BuyResponse
import com.habitrpg.android.habitica.models.shops.ShopItem
import com.habitrpg.android.habitica.models.user.Gear
import com.habitrpg.android.habitica.models.user.Items
import com.habitrpg.android.habitica.models.user.Outfit
import com.habitrpg.android.habitica.models.user.OwnedItem
import com.habitrpg.android.habitica.models.user.OwnedMount
import com.habitrpg.android.habitica.models.user.OwnedPet
import com.habitrpg.android.habitica.models.user.Stats
import com.habitrpg.android.habitica.models.user.User
import com.habitrpg.android.habitica.modules.AuthenticationHandler
import com.habitrpg.shared.habitica.models.responses.FeedResponse
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

class InventoryRepositoryImplTest :
    WordSpec({
        lateinit var repository: InventoryRepository
        val localRepository = mockk<InventoryLocalRepository>()
        val apiClient = mockk<ApiClient>()
        val authenticationHandler = mockk<AuthenticationHandler>()
        val appConfigManager = mockk<AppConfigManager>()
        beforeEach {
            every { authenticationHandler.currentUserID } returns "user-1"
            repository = InventoryRepositoryImpl(localRepository, apiClient, authenticationHandler, appConfigManager)
        }
        afterEach { clearAllMocks() }
        "retrieveInAppRewards" should {
            "save the rewards returned by the API" {
                val rewards = listOf(ShopItem())
                coEvery { apiClient.retrieveInAppRewards() } returns rewards
                every { localRepository.saveInAppRewards(rewards) } returns Unit
                val result = repository.retrieveInAppRewards()
                result shouldBe rewards
                verify { localRepository.saveInAppRewards(rewards) }
            }

            "do nothing when the API returns nothing" {
                coEvery { apiClient.retrieveInAppRewards() } returns null
                repository.retrieveInAppRewards()
                verify(exactly = 0) { localRepository.saveInAppRewards(any()) }
            }
        }
        "openMysteryItem" should {
            "mark the item owned and decrement the mystery count" {
                val equipment = Equipment().apply { key = "gear_1" }
                coEvery { apiClient.openMysteryItem() } returns equipment
                every { localRepository.getEquipment("gear_1") } returns flowOf(equipment)
                every { localRepository.markAsOwned(equipment, true) } returns Unit
                every { localRepository.decrementMysteryItemCount(null) } returns Unit
                val result = repository.openMysteryItem(null)
                result shouldBe equipment
                verify { localRepository.markAsOwned(equipment, true) }
                verify { localRepository.decrementMysteryItemCount(null) }
            }

            "return null when no matching equipment is found" {
                coEvery { apiClient.openMysteryItem() } returns null
                @Suppress("UNCHECKED_CAST")
                every { localRepository.getEquipment("") } returns flowOf<Equipment?>(null) as kotlinx.coroutines.flow.Flow<Equipment>
                val result = repository.openMysteryItem(null)
                result shouldBe null
                verify(exactly = 0) { localRepository.markAsOwned(any(), any()) }
            }
        }
        "sellItem by type/key" should {
            "return null when the owned item can't be found" {
                @Suppress("UNCHECKED_CAST")
                every { localRepository.getOwnedItem("user-1", "eggs", "key-1", true) } returns
                    flowOf<OwnedItem?>(null) as kotlinx.coroutines.flow.Flow<OwnedItem>
                val result = repository.sellItem("eggs", "key-1")
                result shouldBe null
            }

            "sell the owned item when found" {
                val ownedItem =
                    OwnedItem().apply {
                        key = "key-1"
                        itemType = "eggs"
                        numberOwned = 3
                    }
                val itemData = mockk<Item>()
                val user = User()
                every { localRepository.getOwnedItem("user-1", "eggs", "key-1", true) } returns flowOf(ownedItem)
                every { localRepository.getItem("eggs", "key-1") } returns flowOf(itemData)
                every { itemData.type } returns "eggs"
                every { itemData.key } returns "key-1"
                every { localRepository.setOwnedCount(ownedItem, 2) } returns Unit
                coEvery { apiClient.sellItem("eggs", "key-1") } returns user
                every { localRepository.soldItem("user-1", user) } returns user
                val result = repository.sellItem("eggs", "key-1")
                result shouldBe user
                verify { localRepository.setOwnedCount(ownedItem, 2) }
                verify { localRepository.soldItem("user-1", user) }
            }
        }
        "equip" should {
            "update the current mount locally and remotely" {
                val user = User().apply { items = Items() }
                every { localRepository.getLiveUser("user-1") } returns user
                every { localRepository.modify(user, any()) } answers { secondArg<(User) -> Unit>().invoke(user) }
                val returnedItems = Items().apply { currentMount = "mount_1" }
                coEvery { apiClient.equipItem("mount", "mount_1") } returns returnedItems
                val result = repository.equip("mount", "mount_1")
                result shouldBe returnedItems
                user.items?.currentMount shouldBe "mount_1"
            }

            "return null when there is no live user" {
                every { localRepository.getLiveUser("user-1") } returns null
                coEvery { apiClient.equipItem("mount", "mount_1") } returns Items()
                val result = repository.equip("mount", "mount_1")
                result shouldBe null
            }
        }
        "sellItem" should {
            "decrement the owned count and save the updated user" {
                val owned =
                    OwnedItem().apply {
                        itemType = "food"
                        key = "Meat"
                        numberOwned = 3
                    }
                val food = Food().apply { key = "Meat" }
                val user = User()
                every { localRepository.getOwnedItem("user-1", "food", "Meat", true) } returns flowOf(owned)
                every { localRepository.getItem("food", "Meat") } returns flowOf(food)
                every { localRepository.setOwnedCount(owned, 2) } returns Unit
                coEvery { apiClient.sellItem(food.type, "Meat") } returns user
                every { localRepository.soldItem("user-1", user) } returns user
                repository.sellItem("food", "Meat") shouldBe user
                verify { localRepository.setOwnedCount(owned, 2) }
            }

            "do nothing if the item is not owned" {
                every { localRepository.getOwnedItem("user-1", "food", "Meat", true) } returns flowOf()
                repository.sellItem("food", "Meat") shouldBe null
                coVerify(exactly = 0) { apiClient.sellItem(any(), any()) }
            }
        }
        "feedPet" should {
            "save the new feeding progress" {
                val response = FeedResponse().apply { value = 20 }
                coEvery { apiClient.feedPet("Wolf-Base", "Meat") } returns response
                every { localRepository.feedPet("Meat", "Wolf-Base", 20, "user-1") } returns Unit
                repository.feedPet(Pet().apply { key = "Wolf-Base" }, Food().apply { key = "Meat" }) shouldBe response
                verify { localRepository.feedPet("Meat", "Wolf-Base", 20, "user-1") }
            }

            "not change anything if feeding failed" {
                coEvery { apiClient.feedPet(any(), any()) } returns null
                repository.feedPet(Pet().apply { key = "Wolf-Base" }, Food().apply { key = "Meat" }) shouldBe null
                verify(exactly = 0) { localRepository.feedPet(any(), any(), any(), any()) }
            }
        }
        "inviteToQuest" should {
            "invite the party and use up the quest scroll" {
                coEvery { apiClient.inviteToQuest("party", "dilatory") } returns null
                coEvery { localRepository.changeOwnedCount("quests", "dilatory", "user-1", -1) } returns Unit
                repository.inviteToQuest(QuestContent().apply { key = "dilatory" })
                coVerify { localRepository.changeOwnedCount("quests", "dilatory", "user-1", -1) }
            }
        }
        "togglePinnedItem" should {
            "toggle the item and reload the rewards" {
                val item =
                    ShopItem().apply {
                        pinType = "marketGear"
                        path = "gear.flat.weapon_1"
                    }
                coEvery { apiClient.togglePinnedItem("marketGear", "gear.flat.weapon_1") } returns null
                coEvery { apiClient.retrieveInAppRewards() } returns null
                repository.togglePinnedItem(item)
                coVerify { apiClient.togglePinnedItem("marketGear", "gear.flat.weapon_1") }
                coVerify { apiClient.retrieveInAppRewards() }
            }
        }
        "equipGear" should {
            "equip the item as costume if requested" {
                every { localRepository.getLiveUser("user-1") } returns null
                coEvery { apiClient.equipItem("costume", "weapon_1") } returns null
                repository.equipGear("weapon_1", true) shouldBe null
                coVerify { apiClient.equipItem("costume", "weapon_1") }
            }
        }
        "equip" should {
            fun liveUser(): User {
                val user =
                    User().apply {
                        items =
                            Items().apply {
                                gear =
                                    Gear().apply {
                                        equipped = Outfit()
                                        costume = Outfit()
                                    }
                            }
                    }
                every { localRepository.getLiveUser("user-1") } returns user
                every { localRepository.modify(user, any()) } answers { secondArg<(User) -> Unit>().invoke(user) }
                return user
            }

            val slots: Map<String, (Outfit) -> String?> =
                mapOf(
                    "weapon_1" to { it.weapon },
                    "armor_1" to { it.armor },
                    "shield_1" to { it.shield },
                    "eyewear_1" to { it.eyeWear },
                    "head_1" to { it.head },
                    "back_1" to { it.back },
                    "headAccessory_1" to { it.headAccessory },
                    "body_1" to { it.body },
                )
            slots.forEach { (key, slot) ->
                "put $key into its slot before the server responds" {
                    val gear = liveUser().items?.gear
                    coEvery { apiClient.equipItem(any(), key) } returns null
                    repository.equip("equipped", key)
                    gear?.equipped?.let(slot) shouldBe key
                    gear?.costume?.let(slot) shouldBe ""
                    repository.equip("costume", key)
                    gear?.costume?.let(slot) shouldBe key
                }
            }

            "set the current pet and mount" {
                val user = liveUser()
                coEvery { apiClient.equipItem(any(), any()) } returns null
                repository.equip("pet", "Wolf-Base")
                repository.equip("mount", "Fox-Base")
                user.items?.currentPet shouldBe "Wolf-Base"
                user.items?.currentMount shouldBe "Fox-Base"
            }

            "use the pet and mount from the response" {
                val user = liveUser()
                val items = Items().apply { currentPet = "Cactus-Base" }
                coEvery { apiClient.equipItem("pet", "Wolf-Base") } returns items
                repository.equip("pet", "Wolf-Base") shouldBe items
                user.items?.currentPet shouldBe "Cactus-Base"
            }
        }
        "hatchPet" should {
            "apply the local change immediately" {
                val egg = Egg().apply { key = "egg-1" }
                val potion = HatchingPotion().apply { key = "potion-1" }
                every { localRepository.hatchPet("egg-1", "potion-1", "user-1") } returns Unit
                val items = Items()
                coEvery { apiClient.hatchPet("egg-1", "potion-1") } returns items
                every { localRepository.save(items, "user-1") } returns Unit
                var successCalls = 0
                val result = repository.hatchPet(egg, potion) { successCalls++ }
                result shouldBe items
                successCalls shouldBe 1
                verify { localRepository.hatchPet("egg-1", "potion-1", "user-1") }
            }
        }
        "buyItem" should {
            "compute the gold delta locally when the API doesn't return a new gp value" {
                val user = User().apply { stats = Stats().apply { gp = 100.0 } }
                every { localRepository.getUnmanagedCopy(user) } returns user
                val response = BuyResponse()
                coEvery { apiClient.buyItem("gear_1", 2) } returns response
                every { localRepository.save(user) } returns Unit
                val result = repository.buyItem(user, "gear_1", 10.0, 2)
                result shouldBe response
                user.stats?.gp shouldBe 80.0
                verify { localRepository.save(user) }
            }

            "use the stats and items of the response" {
                val user =
                    User().apply {
                        stats =
                            Stats().apply {
                                gp = 100.0
                                mp = 3.0
                            }
                    }
                every { localRepository.getUnmanagedCopy(user) } returns user
                every { localRepository.save(user) } returns Unit
                val response =
                    BuyResponse().apply {
                        items = Items()
                        hp = 50.0
                        exp = 12.0
                        gp = 75.0
                        lvl = 4
                    }
                coEvery { apiClient.buyItem("potion", 1) } returns response
                repository.buyItem(user, "potion", 10.0, 1)
                user.items shouldBe response.items
                user.stats?.hp shouldBe 50.0
                user.stats?.exp shouldBe 12.0
                user.stats?.gp shouldBe 75.0
                user.stats?.lvl shouldBe 4
                user.stats?.mp shouldBe 3.0
            }

            "return null when the API returns nothing" {
                coEvery { apiClient.buyItem("gear_1", 1) } returns null
                val result = repository.buyItem(User(), "gear_1", 10.0, 1)
                result shouldBe null
            }
        }
        "user specific queries" should {
            "use the id of the logged in user" {
                val eggs = listOf(OwnedItem().apply { key = "Wolf" })
                val pets = listOf(OwnedPet().apply { key = "Wolf-Base" })
                val mounts = listOf(OwnedMount().apply { key = "Fox-Base" })
                every { authenticationHandler.userIDFlow } returns flowOf("user-1")
                every { localRepository.getOwnedItems("eggs", "user-1", false) } returns flowOf(eggs)
                every { localRepository.getOwnedPets("user-1") } returns flowOf(pets)
                every { localRepository.getOwnedMounts("user-1") } returns flowOf(mounts)
                repository.getOwnedItems("eggs", false).first() shouldBe eggs
                repository.getOwnedPets().first() shouldBe pets
                repository.getOwnedMounts().first() shouldBe mounts
            }
        }
        "purchaseItem" should {
            "increment gems bought only for gem purchases" {
                coEvery { apiClient.purchaseItem("gems", "gem", 5) } returns null
                every { localRepository.incrementGemsBought("user-1", 5) } returns Unit
                repository.purchaseItem("gems", "gem", 5)
                verify { localRepository.incrementGemsBought("user-1", 5) }
            }

            "not touch gems bought for non-gem purchases" {
                coEvery { apiClient.purchaseItem("marketGear", "armor_1", 1) } returns null
                repository.purchaseItem("marketGear", "armor_1", 1)
                verify(exactly = 0) { localRepository.incrementGemsBought(any(), any()) }
            }
        }
    })
