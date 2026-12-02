package com.habitrpg.android.habitica.data.local.implementation

import com.habitrpg.android.habitica.models.inventory.Quest
import com.habitrpg.android.habitica.models.invitations.GuildInvite
import com.habitrpg.android.habitica.models.invitations.Invitations
import com.habitrpg.android.habitica.models.invitations.PartyInvite
import com.habitrpg.android.habitica.models.members.Member
import com.habitrpg.android.habitica.models.social.ChatMessage
import com.habitrpg.android.habitica.models.social.ChatMessageLike
import com.habitrpg.android.habitica.models.social.Group
import com.habitrpg.android.habitica.models.social.GroupMembership
import com.habitrpg.android.habitica.models.social.InboxConversation
import com.habitrpg.android.habitica.models.social.UserParty
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.realm.RealmList
import kotlinx.coroutines.flow.first
import org.junit.Test

class RealmSocialLocalRepositoryTest : RealmTestCase() {
    private val repo get() = RealmSocialLocalRepository(realm)

    private fun group(
        id: String,
        type: String = "guild",
        memberCount: Int = 0,
    ) = Group().apply {
        this.id = id
        this.type = type
        this.memberCount = memberCount
    }

    private fun member(
        id: String,
        partyId: String? = null,
    ) = Member().apply {
        this.id = id
        if (partyId != null) party = UserParty().apply { this.id = partyId }
    }

    private fun message(
        id: String,
        groupId: String? = null,
        inboxWith: String? = null,
        timestamp: Long = 0,
    ) = ChatMessage().apply {
        this.id = id
        this.groupId = groupId
        this.timestamp = timestamp
        if (inboxWith != null) {
            isInboxMessage = true
            uuid = inboxWith
        }
    }

    private fun ids(clazz: Class<ChatMessage>) = realm.where(clazz).findAll().map { it.id }

    @Test
    fun updateMembershipAddsAndRemoves() =
        realmTest {
            repo.updateMembership(USER_ID, "g1", true)
            repo.updateMembership(USER_ID, "g2", true)
            repo.getGroupMembership(USER_ID, "g1").first().groupID shouldBe "g1"
            repo.getGroupMemberships(USER_ID).first().map { it.groupID } shouldContainExactlyInAnyOrder listOf("g1", "g2")
            repo.updateMembership(USER_ID, "g1", false)
            repo.updateMembership(USER_ID, "unknown", false)
            repo.getGroupMemberships(USER_ID).first().map { it.groupID } shouldContainExactly listOf("g2")
        }

    @Test
    fun saveGroupMembershipsRemovesStaleMembershipsOfUser() =
        realmTest {
            insert(GroupMembership(USER_ID, "old"), GroupMembership(OTHER_USER_ID, "old"))
            repo.saveGroupMemberships(USER_ID, listOf(GroupMembership(USER_ID, "new")))
            repo.getGroupMemberships(USER_ID).first().map { it.groupID } shouldContainExactly listOf("new")
            repo.getGroupMemberships(OTHER_USER_ID).first().map { it.groupID } shouldContainExactly listOf("old")
            // without a user id nothing gets removed
            repo.saveGroupMemberships(null, listOf(GroupMembership(USER_ID, "another")))
            repo.getGroupMemberships(USER_ID).first().map { it.groupID } shouldContainExactlyInAnyOrder listOf("new", "another")
        }

    @Test
    fun getUserGroupsFiltersByMembershipAndTypeSortedByMemberCount() =
        realmTest {
            insert(
                group("small", memberCount = 1),
                group("big", memberCount = 10),
                group("notMember", memberCount = 5),
                group("party", type = "party"),
            )
            insert(GroupMembership(USER_ID, "small"), GroupMembership(USER_ID, "big"), GroupMembership(USER_ID, "party"))
            repo.getUserGroups(USER_ID, null).first().map { it.id } shouldContainExactly listOf("big", "small")
            repo.getUserGroups(USER_ID, "party").first().map { it.id } shouldContainExactly listOf("party")
        }

    @Test
    fun saveGroupDeletesQuestWhenGroupHasNone() =
        realmTest {
            repo.saveGroup(group("party").apply { quest = Quest().apply { id = "party" } })
            count(Quest::class.java) shouldBe 1
            repo.saveGroup(group("party"))
            count(Quest::class.java) shouldBe 0
            repo.getGroup("party").first()!!.id shouldBe "party"
            repo.doesGroupExist("party") shouldBe true
            repo.doesGroupExist("missing") shouldBe false
        }

    @Test
    fun removeQuestAndSetQuestActivity() =
        realmTest {
            insert(group("party").apply { quest = Quest().apply { id = "party" } })
            val party = realm.where(Group::class.java).findFirst()!!
            repo.setQuestActivity(party, true)
            party.quest!!.active shouldBe true
            repo.setQuestActivity(null, false)
            repo.removeQuest("party")
            party.quest.shouldBeNull()
            repo.removeQuest("missing")
        }

    @Test
    fun saveInboxMessagesMarksSeenAndRemovesStaleOnFirstPage() =
        realmTest {
            insert(message("known", inboxWith = "friend"), message("stale", inboxWith = "friend"), message("otherChat", inboxWith = "x"))
            repo.saveInboxMessages(USER_ID, "friend", listOf(message("known", inboxWith = "friend"), message("new", inboxWith = "friend")), 0)
            ids(ChatMessage::class.java) shouldContainExactlyInAnyOrder listOf("known", "new", "otherChat")
            val stored = realm.where(ChatMessage::class.java).findAll().associateBy { it.id }
            stored["known"]!!.isSeen shouldBe true
            stored["new"]!!.isSeen shouldBe false
            stored["new"]!!.userID shouldBe USER_ID
        }

    @Test
    fun saveInboxMessagesKeepsOlderMessagesOnLaterPages() =
        realmTest {
            insert(message("older", inboxWith = "friend"))
            repo.saveInboxMessages(USER_ID, "friend", listOf(message("page2", inboxWith = "friend")), 1)
            ids(ChatMessage::class.java) shouldContainExactlyInAnyOrder listOf("older", "page2")
        }

    @Test
    fun getInboxMessagesFiltersAndSortsNewestFirst() =
        realmTest {
            repo.saveInboxMessages(
                USER_ID,
                "friend",
                listOf(message("a", inboxWith = "friend", timestamp = 1), message("b", inboxWith = "friend", timestamp = 2)),
                0,
            )
            insert(message("group", groupId = "g"))
            repo.getInboxMessages(USER_ID, "friend").first().map { it.id } shouldContainExactly listOf("b", "a")
            repo.getInboxMessages(OTHER_USER_ID, "friend").first().shouldBeEmpty()
        }

    @Test
    fun saveInboxConversationsReplacesConversations() =
        realmTest {
            fun conversation(
                uuid: String,
                timestamp: Long,
            ) = InboxConversation().apply {
                this.uuid = uuid
                this.timestamp = java.util.Date(timestamp)
            }
            repo.saveInboxConversations(USER_ID, listOf(conversation("old", 0)))
            repo.saveInboxConversations(USER_ID, listOf(conversation("a", 1), conversation("b", 2)))
            repo.getInboxConversation(USER_ID).first().map { it.uuid } shouldContainExactly listOf("b", "a")
        }

    @Test
    fun saveChatMessagesRemovesStaleMessagesOfGroup() =
        realmTest {
            insert(message("stale", groupId = "g"), message("otherGroup", groupId = "h"))
            repo.saveChatMessages("g", listOf(message("new", groupId = "g")))
            ids(ChatMessage::class.java) shouldContainExactlyInAnyOrder listOf("new", "otherGroup")
            repo.saveChatMessages(null, listOf(message("loose")))
            ids(ChatMessage::class.java) shouldContainExactlyInAnyOrder listOf("new", "otherGroup", "loose")
            repo.deleteMessage("new")
            repo.deleteMessage("missing")
            ids(ChatMessage::class.java) shouldContainExactlyInAnyOrder listOf("otherGroup", "loose")
        }

    @Test
    fun likeMessageAddsAndRemovesLike() =
        realmTest {
            insert(message("m"))
            val live = realm.where(ChatMessage::class.java).findFirst()!!
            repo.likeMessage(live, USER_ID, true)
            live.likeCount shouldBe 1
            live.userLikesMessage(USER_ID) shouldBe true
            // liking twice changes nothing
            repo.likeMessage(live, USER_ID, true)
            live.likeCount shouldBe 1
            repo.likeMessage(live, USER_ID, false)
            live.likeCount shouldBe 0
            live.userLikesMessage(USER_ID) shouldBe false
        }

    @Test
    fun likeMessageOnDeletedMessageReinsertsIt() =
        realmTest {
            insert(message("m"))
            val live = realm.where(ChatMessage::class.java).findFirst()!!
            val frozen = live.freeze<ChatMessage>()
            write { live.deleteFromRealm() }
            repo.likeMessage(frozen, USER_ID, true)
            count(ChatMessage::class.java) shouldBe 1
        }

    @Test
    fun savePartyMembersKeepsQuestParticipationAndRemovesLeftMembers() =
        realmTest {
            insert(
                member("stays", "party").apply { participatesInQuest = true },
                member("left", "party"),
                member("elsewhere", "other"),
            )
            repo.savePartyMembers("party", listOf(member("stays", "party"), member("joined", "party")))
            repo.getPartyMembers("party").first().map { it.id } shouldContainExactlyInAnyOrder listOf("stays", "joined")
            repo.getMember("stays").first()!!.participatesInQuest shouldBe true
            repo.getPartyMembers("other").first().map { it.id } shouldContainExactly listOf("elsewhere")
            repo.savePartyMembers(null, listOf(member("loose")))
            repo.getMember("loose").first()!!.id shouldBe "loose"
        }

    @Test
    fun getGroupMembersResolvesMemberships() =
        realmTest {
            insert(member("a"), member("b"), member("c"))
            insert(GroupMembership("a", "g"), GroupMembership("b", "g"), GroupMembership("c", "h"))
            repo.getGroupMembers("g").first().map { it.id } shouldContainExactlyInAnyOrder listOf("a", "b")
        }

    @Test
    fun updateRSVPNeeded() =
        realmTest {
            insert(user().apply { party = UserParty().apply { quest = Quest().apply { id = "party" } } })
            repo.updateRSVPNeeded(liveUser(), true)
            liveUser().party!!.quest!!.rsvpNeeded shouldBe true
            repo.updateRSVPNeeded(null, false)
            liveUser().party!!.quest!!.rsvpNeeded shouldBe true
        }

    @Test
    fun rejectGroupInvitationRemovesMatchingInvites() =
        realmTest {
            insert(
                user().apply {
                    invitations =
                        Invitations().apply {
                            party = PartyInvite().apply { id = "p" }
                            guilds = RealmList(GuildInvite().apply { id = "g1" }, GuildInvite().apply { id = "g2" })
                        }
                },
            )
            repo.rejectGroupInvitation(USER_ID, "p")
            repo.rejectGroupInvitation(USER_ID, "g1")
            liveUser().invitations!!.party.shouldBeNull()
            liveUser().invitations!!.guilds!!.map { it.id } shouldContainExactly listOf("g2")
        }
}
