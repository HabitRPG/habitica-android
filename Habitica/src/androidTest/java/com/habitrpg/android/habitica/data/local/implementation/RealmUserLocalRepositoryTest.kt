package com.habitrpg.android.habitica.data.local.implementation

import com.habitrpg.android.habitica.models.Achievement
import com.habitrpg.android.habitica.models.QuestAchievement
import com.habitrpg.android.habitica.models.Skill
import com.habitrpg.android.habitica.models.Tag
import com.habitrpg.android.habitica.models.TeamPlan
import com.habitrpg.android.habitica.models.TutorialStep
import com.habitrpg.android.habitica.models.inventory.Quest
import com.habitrpg.android.habitica.models.inventory.QuestMember
import com.habitrpg.android.habitica.models.inventory.QuestProgress
import com.habitrpg.android.habitica.models.inventory.QuestProgressCollect
import com.habitrpg.android.habitica.models.social.ChatMessage
import com.habitrpg.android.habitica.models.social.Group
import com.habitrpg.android.habitica.models.user.Flags
import com.habitrpg.android.habitica.models.user.Stats
import com.habitrpg.android.habitica.models.user.UserQuestStatus
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.realm.RealmList
import kotlinx.coroutines.flow.first
import org.junit.Test
import java.util.Date

class RealmUserLocalRepositoryTest : RealmTestCase() {
    private val repo get() = RealmUserLocalRepository(realm)

    private fun tag(
        id: String,
        userId: String = USER_ID,
    ) = Tag().apply {
        this.id = id
        this.userId = userId
    }

    @Test
    fun saveUserStoresAndRemovesStaleTags() =
        realmTest {
            insert(tag("stale"), tag("foreign", OTHER_USER_ID))
            repo.saveUser(user().apply { tags = RealmList(tag("t1")) }, false)
            repo.getUser(USER_ID).first()!!.id shouldBe USER_ID
            realm.where(Tag::class.java).findAll().map { it.id } shouldContainExactlyInAnyOrder listOf("t1", "foreign")
        }

    @Test
    fun saveUserIgnoresOlderVersionUnlessOverridden() =
        realmTest {
            repo.saveUser(user(versionNumber = 5).apply { balance = 1.0 }, false)
            repo.saveUser(user(versionNumber = 4).apply { balance = 2.0 }, false)
            liveUser().balance shouldBe 1.0
            repo.saveUser(user(versionNumber = 5).apply { balance = 3.0 }, false)
            liveUser().balance shouldBe 1.0
            repo.saveUser(user(versionNumber = 4).apply { balance = 4.0 }, true)
            liveUser().balance shouldBe 4.0
            repo.saveUser(user(versionNumber = 6).apply { balance = 5.0 }, false)
            liveUser().balance shouldBe 5.0
        }

    @Test
    fun saveUserClearsNeedsCronWhenIncomingCronIsOlder() =
        realmTest {
            repo.saveUser(user(versionNumber = 5).apply { lastCron = Date(2000) }, false)
            repo.saveUser(
                user(versionNumber = 1).apply {
                    needsCron = true
                    lastCron = Date(1000)
                },
                false,
            )
            liveUser().needsCron shouldBe false
            liveUser().versionNumber shouldBe 1
        }

    @Test
    fun saveUserKeepsNeedsCronWhenIncomingCronIsNewer() =
        realmTest {
            repo.saveUser(user(versionNumber = 5).apply { lastCron = Date(1000) }, false)
            repo.saveUser(
                user(versionNumber = 1).apply {
                    needsCron = true
                    lastCron = Date(2000)
                },
                false,
            )
            liveUser().needsCron shouldBe true
        }

    @Test
    fun updateDayStartTime() =
        realmTest {
            insert(user())
            repo.updateDayStartTime(USER_ID, 4)!!.preferences!!.dayStart shouldBe 4
            liveUser().preferences!!.dayStart shouldBe 4
            repo.updateDayStartTime("unknown", 4).shouldBeNull()
        }

    @Test
    fun updateStatsOnlyOverwritesProvidedValues() =
        realmTest {
            insert(
                user().apply {
                    stats =
                        Stats().apply {
                            hp = 50.0
                            gp = 10.0
                            lvl = 3
                        }
                },
            )
            repo.updateStats(
                USER_ID,
                Stats().apply {
                    gp = 20.0
                    mp = 7.0
                    exp = 8.0
                    lvl = 4
                    strength = 1
                    intelligence = 2
                    constitution = 3
                    per = 4
                    points = 5
                    maxMP = 6
                    toNextLevel = 100
                    habitClass = "wizard"
                },
            )
            liveUser().stats!!.apply {
                hp shouldBe 50.0
                gp shouldBe 20.0
                mp shouldBe 7.0
                exp shouldBe 8.0
                lvl shouldBe 4
                strength shouldBe 1
                intelligence shouldBe 2
                constitution shouldBe 3
                per shouldBe 4
                points shouldBe 5
                maxMP shouldBe 6
                toNextLevel shouldBe 100
                habitClass shouldBe "wizard"
            }
            repo.updateStats("unknown", Stats().apply { hp = 1.0 })
        }

    @Test
    fun getAchievementsSortedByIndex() =
        realmTest {
            insert(
                Achievement().apply {
                    key = "b"
                    index = 2
                },
                Achievement().apply {
                    key = "a"
                    index = 1
                },
            )
            repo.getAchievements().first().map { it.key } shouldContainExactly listOf("a", "b")
        }

    @Test
    fun getQuestAchievements() =
        realmTest {
            insert(
                user().apply {
                    questAchievements =
                        RealmList(
                            QuestAchievement().apply {
                                userID = USER_ID
                                questKey = "q1"
                            },
                        )
                },
            )
            repo.getQuestAchievements(USER_ID).first().map { it.questKey } shouldContainExactly listOf("q1")
        }

    @Test
    fun getTutorialSteps() =
        realmTest {
            insert(user().apply { flags = Flags().apply { tutorial = RealmList(TutorialStep().apply { identifier = "habits" }) } })
            repo.getTutorialSteps().first().map { it.identifier } shouldContainExactly listOf("habits")
        }

    @Test
    fun saveMessages() =
        realmTest {
            repo.saveMessages(listOf(ChatMessage().apply { id = "m1" }, ChatMessage().apply { id = "m2" }))
            count(ChatMessage::class.java) shouldBe 2
        }

    @Test
    fun getTeamPlansAndTeamPlan() =
        realmTest {
            insert(
                TeamPlan().apply {
                    id = "team"
                    userID = USER_ID
                },
                TeamPlan().apply {
                    id = "foreign"
                    userID = OTHER_USER_ID
                },
                Group().apply { id = "team" },
            )
            repo.getTeamPlans(USER_ID).first().map { it.id } shouldContainExactly listOf("team")
            repo.getTeamPlan("team").first()!!.id shouldBe "team"
            repo.getTeamPlan("missing").first().shouldBeNull()
        }

    @Test
    fun getSkillsUsesClassOrNoneWhenClassesDisabled() =
        realmTest {
            insert(
                Skill().apply {
                    key = "fireball"
                    habitClass = "wizard"
                    lvl = 11
                },
                Skill().apply {
                    key = "mpheal"
                    habitClass = "wizard"
                    lvl = 12
                },
                Skill().apply {
                    key = "heal"
                    habitClass = "healer"
                },
                Skill().apply {
                    key = "snowball"
                    habitClass = "none"
                },
            )
            val wizard = user().apply { stats!!.habitClass = "wizard" }
            repo.getSkills(wizard).first().map { it.key } shouldContainExactly listOf("fireball", "mpheal")
            wizard.preferences!!.disableClasses = true
            repo.getSkills(wizard).first().map { it.key } shouldContainExactly listOf("snowball")
        }

    @Test
    fun getSpecialItemsReturnsOnlyOwnedTransformationItems() =
        realmTest {
            insert(
                Skill().apply { key = "snowball" },
                Skill().apply { key = "seafoam" },
                Skill().apply { key = "shinySeed" },
            )
            val u =
                user().apply {
                    items!!.special!!.add(ownedItem("snowball", "special", 1))
                    items!!.special!!.add(ownedItem("seafoam", "special", 0))
                }
            repo.getSpecialItems(u).first().map { it.key } shouldContainExactly listOf("snowball")
        }

    private suspend fun questStatusFor(quest: Quest?): UserQuestStatus {
        insert(user().apply { party!!.id = "party" })
        insert(Group().apply { id = "party" }.also { it.quest = quest })
        return repo.getUserQuestStatus(USER_ID).first()
    }

    private fun quest(
        member: Boolean = true,
        progress: QuestProgress? = QuestProgress(),
    ) = Quest().apply {
        id = "party"
        key = "q"
        if (member) members = RealmList(QuestMember().apply { key = USER_ID })
        this.progress = progress
    }

    @Test
    fun userQuestStatusNoQuest() =
        realmTest {
            questStatusFor(quest(member = false)) shouldBe UserQuestStatus.NO_QUEST
        }

    @Test
    fun userQuestStatusCollect() =
        realmTest {
            questStatusFor(
                quest(progress = QuestProgress().apply { collect = RealmList(QuestProgressCollect().apply { key = "x" }) }),
            ) shouldBe UserQuestStatus.QUEST_COLLECT
        }

    @Test
    fun userQuestStatusBoss() =
        realmTest {
            questStatusFor(quest(progress = QuestProgress().apply { hp = 100.0 })) shouldBe UserQuestStatus.QUEST_BOSS
        }

    @Test
    fun userQuestStatusUnknown() =
        realmTest {
            questStatusFor(quest()) shouldBe UserQuestStatus.QUEST_UNKNOWN
        }
}
