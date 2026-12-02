package com.habitrpg.android.habitica.data.local.implementation

import com.habitrpg.android.habitica.models.ContentResult
import com.habitrpg.android.habitica.models.FAQArticle
import com.habitrpg.android.habitica.models.Skill
import com.habitrpg.android.habitica.models.Tag
import com.habitrpg.android.habitica.models.TutorialStep
import com.habitrpg.android.habitica.models.WorldState
import com.habitrpg.android.habitica.models.inventory.Customization
import com.habitrpg.android.habitica.models.inventory.Egg
import com.habitrpg.android.habitica.models.inventory.Equipment
import com.habitrpg.android.habitica.models.inventory.Food
import com.habitrpg.android.habitica.models.social.CategoryOption
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import com.habitrpg.android.habitica.models.user.Flags
import io.realm.RealmList
import kotlinx.coroutines.flow.first
import org.junit.Test
import java.util.Date

/** Covers the content-derived repositories: content, customization, FAQ, tag and tutorial. */
class RealmContentLocalRepositoriesTest : RealmTestCase() {
    @Test
    fun saveContentStoresAllSections() =
        realmTest {
            val content =
                ContentResult().apply {
                    potion = Equipment().apply { key = "potion" }
                    armoire = Equipment().apply { key = "armoire" }
                    eggs = RealmList(Egg().apply { key = "Wolf" })
                    food = RealmList(Food().apply { key = "Meat" })
                    spells = RealmList(Skill().apply { key = "fireball" })
                    faq = RealmList(FAQArticle().apply { position = 0 })
                    categoryOptions = RealmList(CategoryOption().apply { key = "health" })
                    appearances = RealmList(Customization().apply { id = "skin_1" })
                }
            RealmContentLocalRepository(realm).saveContent(content)
            realm.where(Equipment::class.java).findAll().map { it.key } shouldContainExactlyInAnyOrder listOf("potion", "armoire")
            count(Egg::class.java) shouldBe 1
            count(Food::class.java) shouldBe 1
            count(Skill::class.java) shouldBe 1
            count(FAQArticle::class.java) shouldBe 1
            count(CategoryOption::class.java) shouldBe 1
            count(Customization::class.java) shouldBe 1
        }

    @Test
    fun worldStateRoundTrip() =
        realmTest {
            val repo = RealmContentLocalRepository(realm)
            repo.saveWorldState(WorldState().apply { worldBossKey = "dysheartener" })
            repo.getWorldState().first().worldBossKey shouldBe "dysheartener"
        }

    @Test
    fun customizationsFilterByTypeCategoryAndAvailability() =
        realmTest {
            val now = System.currentTimeMillis()

            fun customization(
                id: String,
                set: String,
                from: Long? = null,
                until: Long? = null,
                category: String? = "color",
            ) = Customization().apply {
                identifier = id
                type = "hair"
                this.category = category
                customizationSet = set
                availableFrom = from?.let { Date(it) }
                availableUntil = until?.let { Date(it) }
            }
            insert(
                customization("always", "b"),
                customization("running", "a", now - 100_000, now + 100_000),
                customization("expired", "c", 0, 1000),
                customization("future", "d", now + 100_000, now + 200_000),
                customization("otherCategory", "a", category = "base"),
                Customization().apply {
                    identifier = "skin"
                    type = "skin"
                    category = "color"
                },
            )
            val repo = RealmCustomizationLocalRepository(realm)
            repo.getCustomizations("hair", "color", true).first().map { it.identifier } shouldContainExactly listOf("running", "always")
            repo.getCustomizations("hair", "color", false).first().map { it.identifier } shouldContainExactly
                listOf("running", "always", "expired", "future")
        }

    @Test
    fun faqArticles() =
        realmTest {
            insert(
                FAQArticle().apply {
                    position = 0
                    question = "q0"
                },
                FAQArticle().apply {
                    position = 1
                    question = "q1"
                },
            )
            val repo = RealmFAQLocalRepository(realm)
            repo.getArticle(1).first().question shouldBe "q1"
            repo.articles.first().size shouldBe 2
        }

    @Test
    fun tagsAreUserScopedAndDeletable() =
        realmTest {
            fun tag(
                id: String,
                user: String,
            ) = Tag().apply {
                this.id = id
                userId = user
            }
            insert(tag("a", USER_ID), tag("b", USER_ID), tag("c", OTHER_USER_ID))
            val repo = RealmTagLocalRepository(realm)
            repo.getTags(USER_ID).first().map { it.id } shouldContainExactlyInAnyOrder listOf("a", "b")
            repo.deleteTag("a")
            repo.deleteTag("missing")
            repo.getTags(USER_ID).first().map { it.id } shouldContainExactly listOf("b")
        }

    @Test
    fun tutorialStepsByIdentifier() =
        realmTest {
            // TutorialStep is embedded, it only exists inside User.flags
            insert(
                user().apply {
                    flags =
                        Flags().apply {
                            tutorial =
                                RealmList(
                                    *listOf("habits", "party", "stats")
                                        .map {
                                            TutorialStep().apply {
                                                tutorialGroup = "common"
                                                identifier = it
                                            }
                                        }.toTypedArray(),
                                )
                        }
                },
            )
            val repo = RealmTutorialLocalRepository(realm)
            repo.getTutorialStep("party").first().identifier shouldBe "party"
            repo.getTutorialSteps(listOf("habits", "stats")).first().map { it.identifier } shouldContainExactlyInAnyOrder
                listOf("habits", "stats")
        }
}
