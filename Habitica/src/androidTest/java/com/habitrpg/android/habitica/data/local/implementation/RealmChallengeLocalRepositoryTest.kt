package com.habitrpg.android.habitica.data.local.implementation

import com.habitrpg.android.habitica.models.social.CategoryOption
import com.habitrpg.android.habitica.models.social.Challenge
import com.habitrpg.android.habitica.models.social.ChallengeMembership
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.realm.RealmList
import kotlinx.coroutines.flow.first
import org.junit.Test
import java.util.Date

class RealmChallengeLocalRepositoryTest : RealmTestCase() {
    private val repo get() = RealmChallengeLocalRepository(realm)

    private fun challenge(
        id: String,
        name: String? = id,
        official: Boolean = false,
        createdAt: Long = 0,
        leader: String? = null,
    ) = Challenge().apply {
        this.id = id
        this.name = name
        this.official = official
        this.createdAt = Date(createdAt)
        this.leaderId = leader
    }

    private fun memberUser(vararg challengeIDs: String) =
        user().apply { challenges = RealmList(*challengeIDs.map { ChallengeMembership(USER_ID, it) }.toTypedArray()) }

    @Test
    fun challengesExcludeUnnamedAndSortOfficialThenNewest() =
        realmTest {
            insert(
                challenge("old", createdAt = 1),
                challenge("new", createdAt = 2),
                challenge("official", official = true),
                challenge("unnamed", name = null),
            )
            repo.challenges.first().map { it.id } shouldContainExactly listOf("official", "new", "old")
            repo.getChallenge("old").first().name shouldBe "old"
        }

    @Test
    fun setParticipatingAddsAndRemovesMembership() =
        realmTest {
            insert(memberUser())
            repo.isChallengeMember(USER_ID, "c1").first() shouldBe false
            repo.setParticipating(USER_ID, "c1", true)
            repo.isChallengeMember(USER_ID, "c1").first() shouldBe true
            repo.setParticipating(USER_ID, "c1", false)
            repo.isChallengeMember(USER_ID, "c1").first() shouldBe false
            // leaving a challenge you are not in and unknown users are no-ops
            repo.setParticipating(USER_ID, "c2", false)
            repo.setParticipating("unknown", "c1", true)
            liveUser().challenges!!.size shouldBe 0
        }

    @Test
    fun getUserChallengesIncludesMembershipsAndLedChallenges() =
        realmTest {
            insert(
                memberUser("joined"),
                challenge("joined", createdAt = 1),
                challenge("led", createdAt = 2, leader = USER_ID),
                challenge("unrelated"),
            )
            repo.getUserChallenges(USER_ID).first().map { it.id } shouldContainExactly listOf("led", "joined")
        }

    @Test
    fun saveChallengesWithoutClearingKeepsExisting() =
        realmTest {
            insert(challenge("existing"))
            repo.saveChallenges(listOf(challenge("new")), false, false, USER_ID)
            realm.where(Challenge::class.java).findAll().map { it.id } shouldContainExactlyInAnyOrder listOf("existing", "new")
        }

    @Test
    fun saveChallengesClearingKeepsJoinedAndLedChallenges() =
        realmTest {
            insert(
                memberUser("joined"),
                challenge("joined"),
                challenge("led", leader = USER_ID),
                challenge("stale"),
                challenge("again"),
            )
            repo.saveChallenges(listOf(challenge("new"), challenge("again")), true, false, USER_ID)
            realm.where(Challenge::class.java).findAll().map { it.id } shouldContainExactlyInAnyOrder
                listOf("joined", "led", "new", "again")
        }

    @Test
    fun saveChallengesMemberOnlyAlsoClears() =
        realmTest {
            insert(challenge("stale"))
            repo.saveChallenges(listOf(challenge("new")), false, true, USER_ID)
            realm.where(Challenge::class.java).findAll().map { it.id } shouldContainExactly listOf("new")
        }

    @Test
    fun getTasksAndCategoryOptions() =
        realmTest {
            insert(task("t1", owner = "challenge"), task("t2"))
            insert(CategoryOption().apply { key = "health" })
            repo.getTasks("challenge").first().map { it.id } shouldContainExactly listOf("t1")
            repo.getCategoryOptions().first().map { it.key } shouldContainExactly listOf("health")
        }
}
