package com.habitrpg.android.habitica.interactors

import android.app.Dialog
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.habitrpg.android.habitica.R
import com.habitrpg.android.habitica.data.UserRepository
import com.habitrpg.android.habitica.models.user.User
import com.habitrpg.shared.habitica.models.Notification
import com.habitrpg.shared.habitica.models.notifications.AchievementData
import com.habitrpg.shared.habitica.models.notifications.ChallengeWonData
import com.habitrpg.shared.habitica.models.notifications.FirstDropData
import com.habitrpg.shared.habitica.models.notifications.LoginIncentiveData
import com.habitrpg.shared.habitica.models.notifications.NotificationData
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
class ShowNotificationInteractorTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    private val userRepository = mockk<UserRepository>(relaxed = true)
    private lateinit var activity: TestSnackbarActivity
    private lateinit var interactor: ShowNotificationInteractor

    @Before
    fun setUp() {
        hiltRule.inject()
        activity = Robolectric.buildActivity(TestSnackbarActivity::class.java).setup().get()
        every { userRepository.getUser() } returns flowOf(User().apply { loginIncentives = 10 })
        interactor = ShowNotificationInteractor(activity, activity.lifecycleScope, userRepository)
    }

    @After
    fun tearDown() {
        ShadowDialog.getShownDialogs().forEach { if (it.isShowing) it.dismiss() }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun handle(
        type: String,
        data: NotificationData? = null,
    ): Boolean {
        val handled =
            interactor.handleNotification(
                Notification().apply {
                    this.type = type
                    this.data = data
                },
            )
        shadowOf(Looper.getMainLooper()).idle()
        return handled
    }

    private fun latestDialog(): Dialog = ShadowDialog.getLatestDialog().shouldNotBeNull()

    private fun Dialog.text(id: Int) = findViewById<TextView>(id).text.toString()

    private fun incentive(
        nextRewardAt: Int?,
        rewardKey: List<String>? = null,
    ) = LoginIncentiveData().apply {
        message = "Welcome back!"
        rewardText = "a Royal Purple Potion"
        this.nextRewardAt = nextRewardAt
        this.rewardKey = rewardKey
    }

    @Test
    fun showsCheckInsWithoutRewardAsSnackbar() {
        handle(Notification.Type.LOGIN_INCENTIVE.type, incentive(14)) shouldBe true
        activity.lastSnackbarContent shouldBe activity.resources.getQuantityString(R.plurals.nextPrizeUnlocksNew, 3, 3)
        ShadowDialog.getLatestDialog().shouldBeNull()
    }

    @Test
    fun showsCheckInRewardsInADialog() {
        handle(Notification.Type.LOGIN_INCENTIVE.type, incentive(14, listOf("armor_special_1")))
        val dialog = latestDialog()
        dialog.text(R.id.titleTextView) shouldBe "Welcome back!"
        dialog.text(R.id.you_earned_message) shouldContain "a Royal Purple Potion"
        dialog.text(R.id.next_unlock_message) shouldBe activity.resources.getQuantityString(R.plurals.nextPrizeUnlocksNew, 3, 3)
    }

    @Test
    fun hidesTheNextRewardWhenThereIsNone() {
        handle(Notification.Type.LOGIN_INCENTIVE.type, incentive(null, listOf("Pet_Egg_Wolf")))
        latestDialog().findViewById<View>(R.id.next_unlock_message).visibility shouldBe View.GONE
    }

    @Test
    fun showsNoCheckInDialogWhenTheActivityIsFinishing() {
        activity.finish()
        handle(Notification.Type.LOGIN_INCENTIVE.type, incentive(14, listOf("Pet_Egg_Wolf")))
        ShadowDialog.getLatestDialog().shouldBeNull()
    }

    @Test
    fun showsAchievements() {
        handle(Notification.Type.ACHIEVEMENT_PARTY_UP.type) shouldBe true
        latestDialog().text(R.id.title_view) shouldBe activity.getString(R.string.partyUpTitle)
    }

    @Test
    fun showsTheOnboardingAchievement() {
        handle(Notification.Type.ACHIEVEMENT_ONBOARDING_COMPLETE.type) shouldBe true
        latestDialog().findViewById<View>(R.id.onboarding_done_icon).visibility shouldBe View.VISIBLE
    }

    @Test
    fun namesTheWonChallenge() {
        handle(
            Notification.Type.WON_CHALLENGE.type,
            ChallengeWonData().apply {
                name = "Drink Water"
                prize = 5
            },
        )
        latestDialog().text(R.id.description_view) shouldContain "Drink Water"
    }

    @Test
    fun showsTheFirstDropOnlyWithData() {
        handle(Notification.Type.FIRST_DROP.type) shouldBe true
        ShadowDialog.getLatestDialog().shouldBeNull()

        handle(Notification.Type.FIRST_DROP.type, FirstDropData().apply { egg = "Wolf" })
        latestDialog().text(R.id.titleTextView) shouldBe activity.getString(R.string.first_drop_title)
    }

    @Test
    fun showsRebirthDialogs() {
        handle(Notification.Type.REBIRTH_ENABLED.type)
        latestDialog().text(R.id.titleTextView) shouldBe activity.getString(R.string.rebirth_enabled_title)
    }

    @Test
    fun showsTheRebirthCountOfTheReloadedUser() {
        coEvery { userRepository.retrieveUser(any(), true, any()) } returns
            User().apply {
                rebirths = 7
                rebirthLevel = 42
            }
        handle(Notification.Type.REBIRTH_ACHIEVEMENT.type)
        latestDialog().text(R.id.description_view) shouldContain "7"
        latestDialog().text(R.id.description_view) shouldContain "42"
    }

    @Test
    fun onlyHandlesKnownNotifications() {
        handle("NEW_STUFF", AchievementData()) shouldBe false
        handle("ACHIEVEMENT_FROM_THE_FUTURE") shouldBe true
        ShadowDialog.getLatestDialog().shouldBeNull()
    }
}
