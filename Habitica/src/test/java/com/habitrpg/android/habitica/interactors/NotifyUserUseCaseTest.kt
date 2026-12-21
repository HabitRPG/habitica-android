package com.habitrpg.android.habitica.interactors

import android.content.Context
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import com.habitrpg.android.habitica.data.UserRepository
import com.habitrpg.android.habitica.models.user.Flags
import com.habitrpg.android.habitica.models.user.Stats
import com.habitrpg.android.habitica.models.user.User
import com.habitrpg.android.habitica.ui.views.HabiticaSnackbar.SnackbarDisplayType
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import io.kotest.matchers.shouldBe
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
class NotifyUserUseCaseTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val levelUpUseCase = mockk<LevelUpUseCase>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)

    private val warrior =
        User().apply {
            stats =
                Stats().apply {
                    lvl = 20
                    habitClass = "warrior"
                }
            flags = Flags().apply { classSelected = true }
        }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun notification(
        xp: Double? = null,
        hp: Double? = null,
        gold: Double? = null,
        mp: Double? = null,
        questDamage: Double? = null,
        user: User? = warrior,
    ): Pair<List<String>?, SnackbarDisplayType?> {
        val result = NotifyUserUseCase.getNotificationAndAddStatsToUser(context, xp, hp, gold, mp, questDamage, user)
        val labels = (result.first as ViewGroup?)?.children?.map { (it as TextView).text.toString() }?.toList()
        return labels to result.second
    }

    @Test
    fun showsEveryGain() {
        notification(xp = 10.0, hp = 1.5, gold = 2.256, mp = 3.0, questDamage = 4.0) shouldBe
            (listOf(" + 10", " + 1.5", " + 2.26", " + 3", " + 4") to SnackbarDisplayType.SUCCESS)
    }

    @Test
    fun showsLossesAsFailure() {
        notification(hp = -2.0) shouldBe (listOf(" - 2") to SnackbarDisplayType.FAILURE)
        notification(xp = 5.0, gold = -1.0) shouldBe (listOf(" + 5", " - 1") to SnackbarDisplayType.FAILURE)
    }

    @Test
    fun showsManaOnlyWithAClass() {
        notification(mp = 3.0, user = User()).first shouldBe null
    }

    @Test
    fun showsNothingWithoutChanges() {
        notification(xp = 0.0, hp = 0.0, gold = 0.0, mp = 0.0, questDamage = 0.0).first shouldBe null
        notification().first shouldBe null
    }

    @Test
    fun describesChangesAsText() {
        val gain = NotifyUserUseCase.getNotificationAndAddStatsToUserAsText(10.0, 1.0, 2.5, 3.0, 4.0)
        gain.first.toString() shouldBe " + 10 Exp + 1 Health + 2.5 Gold + 3 Mana + 4 Quest Damage"
        gain.second shouldBe SnackbarDisplayType.NORMAL

        val loss = NotifyUserUseCase.getNotificationAndAddStatsToUserAsText(-1.0, -2.0, null, 0.0)
        loss.first.toString() shouldBe " - 1 Exp - 2 Health"
        loss.second shouldBe SnackbarDisplayType.FAILURE

        NotifyUserUseCase.getNotificationAndAddStatsToUserAsText(null, null, -1.0, null).second shouldBe SnackbarDisplayType.FAILURE
    }

    private fun notify(
        user: User?,
        hasLeveledUp: Boolean,
    ) = runBlocking {
        NotifyUserUseCase(levelUpUseCase, userRepository).callInteractor(
            NotifyUserUseCase.RequestValues(
                Robolectric.buildActivity(TestBaseActivity::class.java).get(),
                FrameLayout(context),
                user,
                null,
                null,
                null,
                null,
                null,
                hasLeveledUp,
                21,
            ),
        )
    }

    @Test
    fun celebratesLevelUpsAndReloadsTheUser() {
        notify(warrior, true) shouldBe warrior.stats
        coVerify(exactly = 1) {
            levelUpUseCase.callInteractor(match { it.user == warrior && it.newLevel == 21 })
            userRepository.retrieveUser(false)
        }
    }

    @Test
    fun doesNotReloadTheUserWithoutALevelUp() {
        notify(warrior, false) shouldBe warrior.stats
        notify(null, true) shouldBe null
        coVerify(exactly = 0) { userRepository.retrieveUser(any()) }
    }
}
