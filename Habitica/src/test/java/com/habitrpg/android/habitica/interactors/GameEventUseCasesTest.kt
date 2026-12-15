package com.habitrpg.android.habitica.interactors

import android.app.Dialog
import android.os.Bundle
import android.os.Looper
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.habitrpg.android.habitica.R
import com.habitrpg.android.habitica.data.InventoryRepository
import com.habitrpg.android.habitica.helpers.SoundManager
import com.habitrpg.android.habitica.models.inventory.Egg
import com.habitrpg.android.habitica.models.inventory.Food
import com.habitrpg.android.habitica.models.inventory.HatchingPotion
import com.habitrpg.android.habitica.models.inventory.Pet
import com.habitrpg.android.habitica.models.user.Flags
import com.habitrpg.android.habitica.models.user.Items
import com.habitrpg.android.habitica.models.user.Preferences
import com.habitrpg.android.habitica.models.user.Stats
import com.habitrpg.android.habitica.models.user.SuppressedModals
import com.habitrpg.android.habitica.models.user.User
import com.habitrpg.android.habitica.ui.activities.BaseActivity
import com.habitrpg.android.habitica.ui.activities.ClassSelectionActivity
import com.habitrpg.android.habitica.ui.views.SnackbarActivity
import com.habitrpg.shared.habitica.models.responses.FeedResponse
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** BaseActivity's own onCreate needs the real HabiticaApplication, so tests use an attached but not created instance. */
class TestBaseActivity : BaseActivity() {
    override fun getLayoutResId(): Int? = null
}

class TestSnackbarActivity :
    AppCompatActivity(),
    SnackbarActivity {
    val container by lazy { FrameLayout(this) }
    var lastSnackbarContent: CharSequence? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.MainAppTheme)
        super.onCreate(savedInstanceState)
        setContentView(container)
    }

    override fun snackbarContainer(): ViewGroup = container

    override fun showSnackbar(
        leftImage: android.graphics.drawable.Drawable?,
        title: CharSequence?,
        content: CharSequence?,
        specialView: android.view.View?,
        rightIcon: android.graphics.drawable.Drawable?,
        rightTextColor: Int?,
        rightText: String?,
        displayType: com.habitrpg.android.habitica.ui.views.HabiticaSnackbar.SnackbarDisplayType,
        isCelebratory: Boolean,
        hideIconBackground: Boolean,
    ) {
        lastSnackbarContent = content
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
class GameEventUseCasesTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    private val soundManager: SoundManager = mockk(relaxed = true)
    private val inventoryRepository: InventoryRepository = mockk(relaxed = true)
    private lateinit var baseActivity: TestBaseActivity
    private lateinit var snackbarActivity: TestSnackbarActivity

    @Before
    fun setUp() {
        hiltRule.inject()
        // UseCase switches to Dispatchers.Main, which would deadlock with runBlocking on the main thread.
        Dispatchers.setMain(UnconfinedTestDispatcher())
        baseActivity = Robolectric.buildActivity(TestBaseActivity::class.java).get()
        baseActivity.setTheme(R.style.MainAppTheme)
        snackbarActivity = Robolectric.buildActivity(TestSnackbarActivity::class.java).setup().get()
    }

    @After
    fun tearDown() {
        ShadowDialog.getShownDialogs().forEach { if (it.isShowing) it.dismiss() }
        shadowOf(Looper.getMainLooper()).idle()
        Dispatchers.resetMain()
    }

    private fun latestDialog(): Dialog = ShadowDialog.getLatestDialog().shouldNotBeNull()

    private fun Dialog.title() = findViewById<TextView>(R.id.titleTextView).text.toString()

    private fun Dialog.buttons() = findViewById<ViewGroup>(R.id.buttons_wrapper)

    private fun user(
        level: Int,
        suppressLevelUp: Boolean = false,
        classSelected: Boolean = false,
        disableClasses: Boolean = false,
    ) = User().apply {
        stats = Stats().apply { lvl = level }
        preferences =
            Preferences().apply {
                suppressModals = SuppressedModals().apply { levelUp = suppressLevelUp }
                this.disableClasses = disableClasses
            }
        flags = Flags().apply { this.classSelected = classSelected }
    }

    private fun levelUp(
        user: User,
        level: Int,
        snackbarTarget: ViewGroup = FrameLayout(baseActivity),
    ): Stats? =
        runBlocking {
            LevelUpUseCase(soundManager, CheckClassSelectionUseCase())
                .callInteractor(LevelUpUseCase.RequestValues(user, level, baseActivity, snackbarTarget))
        }.also { shadowOf(Looper.getMainLooper()).idle() }

    // Level up

    @Test
    fun levelUpPlaysTheSoundAndShowsACelebration() {
        val user = user(5)
        levelUp(user, 5) shouldBe user.stats

        verify { soundManager.loadAndPlayAudio(SoundManager.SOUND_LEVEL_UP) }
        latestDialog().title() shouldBe baseActivity.getString(R.string.levelup_header, 5)
        latestDialog().buttons().childCount shouldBe 2
    }

    @Test
    fun levelTenOffersClassSelection() {
        levelUp(user(10), 10)

        latestDialog().title() shouldBe baseActivity.getString(R.string.levelup_header, 10)
        latestDialog().buttons().getChildAt(0).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        shadowOf(baseActivity).nextStartedActivity.component?.className shouldBe ClassSelectionActivity::class.java.name
    }

    @Test
    fun suppressedLevelUpModalShowsNoDialog() {
        levelUp(user(5, suppressLevelUp = true), 5)
        ShadowDialog.getLatestDialog().shouldBeNull()
        verify { soundManager.loadAndPlayAudio(SoundManager.SOUND_LEVEL_UP) }
    }

    @Test
    fun levelTenDialogIsShownEvenWhenLevelUpModalsAreSuppressed() {
        levelUp(user(10, suppressLevelUp = true), 10)
        latestDialog().title() shouldBe baseActivity.getString(R.string.levelup_header, 10)
    }

    @Test
    fun noDialogIsShownForAFinishingActivity() {
        baseActivity.finish()
        levelUp(user(5), 5)
        ShadowDialog.getLatestDialog().shouldBeNull()
    }

    // Class selection

    private fun checkClass(
        user: User,
        currentClass: String? = null,
    ) = runBlocking {
        CheckClassSelectionUseCase().callInteractor(CheckClassSelectionUseCase.RequestValues(user, true, currentClass, baseActivity))
    }

    @Test
    fun classSelectionOpensForUsersFromLevelNineWithoutAClass() {
        checkClass(user(9))
        val intent = shadowOf(baseActivity).nextStartedActivity
        intent.component?.className shouldBe ClassSelectionActivity::class.java.name
        intent.getBooleanExtra("isClassSelected", true) shouldBe false
    }

    @Test
    fun classSelectionStaysClosedBelowLevelNineOrWhenClassesAreOffOrChosen() {
        checkClass(user(8))
        checkClass(user(12, disableClasses = true))
        checkClass(user(12, classSelected = true))
        shadowOf(baseActivity).nextStartedActivity.shouldBeNull()
    }

    @Test
    fun changingClassAlwaysOpensClassSelectionWithTheCurrentClass() {
        checkClass(user(3), currentClass = "wizard")
        val intent = shadowOf(baseActivity).nextStartedActivity
        intent.getStringExtra("currentClass") shouldBe "wizard"
        intent.getBooleanExtra("isClassSelected", false) shouldBe true
    }

    // Feeding

    private val egg = Egg().apply { key = "Wolf"; text = "Wolf"; mountText = "Wolf" }
    private val potion = HatchingPotion().apply { key = "Base"; text = "Base" }

    private fun feed(response: FeedResponse?): FeedResponse? {
        val pet = Pet().apply { key = "Wolf-Base" }
        val food = Food().apply { key = "Meat" }
        coEvery { inventoryRepository.feedPet(pet, food) } returns response
        return runBlocking {
            FeedPetUseCase(inventoryRepository).callInteractor(FeedPetUseCase.RequestValues(pet, egg, potion, food, snackbarActivity))
        }.also { shadowOf(Looper.getMainLooper()).idle() }
    }

    @Test
    fun feedingShowsTheServerMessage() {
        val response = FeedResponse().apply { value = 10; message = "Wolf really likes the Meat!" }
        feed(response) shouldBe response

        snackbarActivity.lastSnackbarContent shouldBe "Wolf really likes the Meat!"
        ShadowDialog.getLatestDialog().shouldBeNull()
    }

    @Test
    fun feedingAPetIntoAMountCelebrates() {
        feed(FeedResponse().apply { value = -1; message = "You have tamed Wolf" })
        latestDialog().title() shouldBe snackbarActivity.getString(R.string.evolved_pet_title, "Base Wolf")
    }

    @Test
    fun failedFeedingShowsNothing() {
        feed(null).shouldBeNull()
        snackbarActivity.lastSnackbarContent.shouldBeNull()
        ShadowDialog.getLatestDialog().shouldBeNull()
    }

    // Hatching

    @Test
    fun hatchingShowsTheNewPetAndCanEquipIt() {
        val items = Items()
        coEvery { inventoryRepository.hatchPet(egg, potion, any()) } coAnswers {
            thirdArg<() -> Unit>().invoke()
            items
        }

        val result = runBlocking { HatchPetUseCase(inventoryRepository).callInteractor(HatchPetUseCase.RequestValues(potion, egg, snackbarActivity)) }
        shadowOf(Looper.getMainLooper()).idle()

        result shouldBe items
        latestDialog().title() shouldBe snackbarActivity.getString(R.string.hatched_pet_title, "Base", "Wolf")
        latestDialog().buttons().getChildAt(0).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        coVerify { inventoryRepository.equip("pet", "Wolf-Base") }
    }

    @Test
    fun failedHatchingShowsNothing() {
        coEvery { inventoryRepository.hatchPet(egg, potion, any()) } returns null
        runBlocking { HatchPetUseCase(inventoryRepository).callInteractor(HatchPetUseCase.RequestValues(potion, egg, snackbarActivity)) }.shouldBeNull()
        ShadowDialog.getLatestDialog().shouldBeNull()
    }
}
