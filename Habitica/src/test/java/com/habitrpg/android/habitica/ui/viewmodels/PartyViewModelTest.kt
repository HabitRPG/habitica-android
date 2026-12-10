package com.habitrpg.android.habitica.ui.viewmodels

import androidx.lifecycle.MutableLiveData
import com.habitrpg.android.habitica.data.ChallengeRepository
import com.habitrpg.android.habitica.data.SocialRepository
import com.habitrpg.android.habitica.data.UserRepository
import com.habitrpg.android.habitica.helpers.NotificationsManager
import com.habitrpg.android.habitica.models.inventory.Quest
import com.habitrpg.android.habitica.models.inventory.QuestMember
import com.habitrpg.android.habitica.models.members.Member
import com.habitrpg.android.habitica.models.social.Group
import com.habitrpg.android.habitica.models.social.UserParty
import com.habitrpg.android.habitica.models.user.ContributorInfo
import com.habitrpg.android.habitica.models.user.Profile
import com.habitrpg.android.habitica.models.user.Stats
import com.habitrpg.android.habitica.models.user.User
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearMocks
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.realm.RealmList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class PartyViewModelTest :
    WordSpec({
        val testDispatcher: TestDispatcher = UnconfinedTestDispatcher()
        val userRepository = mockk<UserRepository>(relaxed = true)
        val mainUserViewModel = mockk<MainUserViewModel>()
        val challengeRepository = mockk<ChallengeRepository>(relaxed = true)
        val socialRepository = mockk<SocialRepository>(relaxed = true)
        val notificationsManager = mockk<NotificationsManager>()
        val userData = MutableLiveData<User?>()

        every { mainUserViewModel.user } returns userData
        every { notificationsManager.getNotifications() } returns flowOf(emptyList())

        fun makeViewModel(party: Group? = null) =
            PartyViewModel(userRepository, mainUserViewModel, challengeRepository, socialRepository, notificationsManager).apply {
                if (party != null) {
                    every { socialRepository.getGroup(party.id) } returns flowOf(party)
                    setGroupID(party.id)
                    getGroupData().getOrAwaitValue()
                }
            }

        fun party(quest: Quest) =
            Group().apply {
                id = "party-1"
                this.quest = quest
            }

        beforeEach {
            Dispatchers.setMain(testDispatcher)
            userData.value = User().apply { id = "user-1" }
        }
        afterEach { clearMocks(userRepository, socialRepository, answers = false) }

        "isQuestActive" should {
            "return true if the party quest is active" {
                makeViewModel(party(Quest().apply { active = true })).isQuestActive shouldBe true
            }

            "return false without a party" {
                makeViewModel().isQuestActive shouldBe false
            }
        }

        "isUserOnQuest" should {
            "return true if the user is a quest member" {
                val quest = Quest().apply { members = RealmList(QuestMember().apply { key = "user-1" }) }
                makeViewModel(party(quest)).isUserOnQuest shouldBe true
            }

            "return false if the user is not a quest member" {
                val quest = Quest().apply { members = RealmList(QuestMember().apply { key = "user-2" }) }
                makeViewModel(party(quest)).isUserOnQuest shouldBe false
            }
        }

        "isUserQuestLeader" should {
            "return true if the user leads the quest" {
                makeViewModel(party(Quest().apply { leader = "user-1" })).isUserQuestLeader shouldBe true
            }

            "return false if someone else leads the quest" {
                makeViewModel(party(Quest().apply { leader = "user-2" })).isUserQuestLeader shouldBe false
            }
        }

        "showParticipantButtons" should {
            "return true if the user needs to respond to an inactive quest" {
                userData.value = User().apply { party = UserParty().apply { quest = Quest().apply { rsvpNeeded = true } } }
                makeViewModel().showParticipantButtons() shouldBe true
            }

            "return false if the quest is already active" {
                userData.value = User().apply { party = UserParty().apply { quest = Quest().apply { rsvpNeeded = true } } }
                makeViewModel(party(Quest().apply { active = true })).showParticipantButtons() shouldBe false
            }

            "return false if no response is needed" {
                userData.value = User().apply { party = UserParty().apply { quest = Quest() } }
                makeViewModel().showParticipantButtons() shouldBe false
            }
        }

        "acceptQuest" should {
            "accept the quest and refresh party and user" {
                makeViewModel(party(Quest())).acceptQuest()
                coVerify(exactly = 1) { socialRepository.acceptQuest(userData.value, "party-1") }
                coVerify(exactly = 1) { socialRepository.retrieveGroup("party-1") }
                coVerify(exactly = 1) { userRepository.retrieveUser() }
            }

            "do nothing without a party" {
                makeViewModel().acceptQuest()
                coVerify(exactly = 0) { socialRepository.acceptQuest(any(), any()) }
            }
        }

        "rejectQuest" should {
            "reject the quest and refresh party and user" {
                makeViewModel(party(Quest())).rejectQuest()
                coVerify(exactly = 1) { socialRepository.rejectQuest(userData.value, "party-1") }
                coVerify(exactly = 1) { socialRepository.retrieveGroup("party-1") }
                coVerify(exactly = 1) { userRepository.retrieveUser() }
            }
        }

        "loadPartyID" should {
            "use the party of the user as group" {
                every { userRepository.getUser() } returns flowOf(User().apply { party = UserParty().apply { id = "party-2" } })
                val viewModel = makeViewModel()
                viewModel.loadPartyID()
                viewModel.groupID shouldBe "party-2"
            }
        }

        "getMembersData" should {
            "load the members of the party" {
                val members = listOf(Member().apply { id = "user-1" })
                every { socialRepository.getPartyMembers("party-1") } returns flowOf(members)
                makeViewModel(party(Quest())).getMembersData().getOrAwaitValue() shouldBe members
            }

            "sort the members by the party order of the user" {
                userData.value =
                    User().apply {
                        id = "user-1"
                        party =
                            UserParty().apply {
                                partyOrder = "stats.lvl"
                                orderAscending = "desc"
                            }
                    }
                val members = listOf(member("a", lvl = 5), member("b", lvl = 30), member("user-1", lvl = 1), member("c", lvl = 12))
                every { socialRepository.getPartyMembers("party-1") } returns flowOf(members)
                makeViewModel(party(Quest())).getMembersData().getOrAwaitValue().map { it.id } shouldBe listOf("user-1", "b", "c", "a")
            }
        }

        "sortMembers" should {
            val members =
                listOf(
                    member("c", lvl = 10, name = "bob"),
                    member("a", lvl = 20, name = "Carl"),
                    member("b", lvl = 10, name = "alice"),
                )

            "keep the server order by id without a known order" {
                PartyViewModel.sortMembers(members, null, null).map { it.id } shouldBe listOf("a", "b", "c")
                PartyViewModel.sortMembers(members, "level", "ascending").map { it.id } shouldBe listOf("a", "b", "c")
            }

            "sort ascending and break ties by id" {
                PartyViewModel.sortMembers(members, "stats.lvl", "asc").map { it.id } shouldBe listOf("b", "c", "a")
            }

            "sort descending and break ties by id" {
                PartyViewModel.sortMembers(members, "stats.lvl", "desc").map { it.id } shouldBe listOf("a", "b", "c")
            }

            "sort names ignoring case" {
                PartyViewModel.sortMembers(members, "profile.name", "asc").map { it.id } shouldBe listOf("b", "c", "a")
            }

            "put members without a value last when ascending and first when descending" {
                val withMissing = listOf(member("a", lvl = 3), member("b", lvl = null), member("c", lvl = 1))
                PartyViewModel.sortMembers(withMissing, "stats.lvl", "asc").map { it.id } shouldBe listOf("c", "a", "b")
                PartyViewModel.sortMembers(withMissing, "stats.lvl", "desc").map { it.id } shouldBe listOf("b", "a", "c")
            }

            "put the user first and sort the others" {
                PartyViewModel.sortMembers(members, null, null, "c").map { it.id } shouldBe listOf("c", "a", "b")
                PartyViewModel.sortMembers(members, "stats.lvl", "desc", "b").map { it.id } shouldBe listOf("b", "a", "c")
                PartyViewModel.sortMembers(members, "profile.name", "asc", "a").map { it.id } shouldBe listOf("a", "b", "c")
            }

            "treat members without a contributor tier as missing" {
                val tiers = listOf(member("a", tier = 0), member("b", tier = 3), member("c", tier = 1))
                PartyViewModel.sortMembers(tiers, "contributor.level", "asc").map { it.id } shouldBe listOf("c", "b", "a")
            }
        }
    })

private fun member(
    id: String,
    lvl: Int? = null,
    name: String? = null,
    tier: Int = 0,
) = Member().apply {
    this.id = id
    stats = Stats().apply { this.lvl = lvl }
    profile = Profile().apply { this.name = name }
    contributor = ContributorInfo().apply { level = tier }
}
