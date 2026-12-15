package com.habitrpg.android.habitica.ui.helpers

import android.content.Context
import android.widget.Filter
import androidx.test.core.app.ApplicationProvider
import com.habitrpg.android.habitica.models.auth.LocalAuthentication
import com.habitrpg.android.habitica.models.members.Member
import com.habitrpg.android.habitica.models.social.ChatMessage
import com.habitrpg.android.habitica.models.social.FindUsernameResult
import com.habitrpg.android.habitica.models.user.Authentication
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
class AutocompleteTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val adapter = AutocompleteAdapter(context)
    private val tokenizer = AutocompleteTokenizer(listOf('@', ':'))

    /** Runs the filter directly instead of on its background thread. */
    private fun suggestions(text: String): List<Any?> {
        val performFiltering = Filter::class.java.getDeclaredMethod("performFiltering", CharSequence::class.java)
        performFiltering.isAccessible = true
        performFiltering.invoke(adapter.filter, text)
        return List(adapter.count) { adapter.getItem(it) }
    }

    private fun usernames(text: String) = suggestions(text).map { (it as FindUsernameResult).username }

    private fun member(username: String) =
        Member().apply {
            id = "id-$username"
            authentication = Authentication().apply { localAuthentication = LocalAuthentication().apply { this.username = username } }
        }

    private fun message(username: String) = ChatMessage().apply { this.username = username }

    @Test
    fun suggestsMembersIgnoringCase() {
        adapter.groupMembers = listOf(member("Anna"), member("andrew"), member("bob"))
        usernames("@an") shouldBe listOf("Anna", "andrew")
        usernames("@") shouldBe listOf("Anna", "andrew", "bob")
        usernames("@x") shouldBe emptyList()
    }

    @Test
    fun suggestsEveryChatParticipantOnceWithoutMembers() {
        adapter.chatMessages = listOf(message("anna"), message("bob"), message("anna"))
        usernames("@a") shouldBe listOf("anna")
    }

    @Test
    fun suggestsEmojis() {
        val emojis = suggestions(":smile")
        emojis shouldContain ":smile:"
        emojis shouldNotContain ":heart:"
        adapter.getItem(emojis.size) shouldBe null
    }

    @Test
    fun findsTheTokenAroundTheCursor() {
        val text = "Hi @anna how are you"
        tokenizer.findTokenStart(text, 8) shouldBe 3
        tokenizer.findTokenEnd(text, 5) shouldBe 8
        tokenizer.findTokenEnd(text, 15) shouldBe 16
        tokenizer.findTokenEnd(text, 18) shouldBe text.length
    }

    @Test
    fun hasNoTokenInNormalWords() {
        tokenizer.findTokenStart("Hi anna", 7) shouldBe 7
        tokenizer.findTokenStart("", 0) shouldBe 0
    }

    @Test
    fun addsASpaceAfterTheToken() {
        tokenizer.terminateToken("@anna").toString() shouldBe "@anna "
    }
}
