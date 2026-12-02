package com.habitrpg.android.habitica.models.promotions

import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.habitrpg.android.habitica.R
import com.habitrpg.android.habitica.databinding.FragmentGemPurchaseBinding
import com.habitrpg.android.habitica.databinding.FragmentSubscriptionBinding
import com.habitrpg.android.habitica.databinding.PurchaseGemViewBinding
import com.habitrpg.android.habitica.testing.withHiltActivity
import com.habitrpg.android.habitica.ui.views.promo.PromoMenuView
import com.habitrpg.common.habitica.helpers.MainNavigationController
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.just
import io.mockk.mockkObject
import io.mockk.runs
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Date

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
class PromotionViewsTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    private val start = date(2026, Calendar.NOVEMBER, 24)
    private val end = date(2026, Calendar.DECEMBER, 3)

    private val gemSales: List<ExtraGemSalePromotion> =
        listOf(
            SpringExtraGemsHabiticaPromotion(start, end),
            SummerExtraGemsHabiticaPromotion(start, end),
            FallExtraGemsHabiticaPromotion(start, end),
            SpookyExtraGemsHabiticaPromotion(start, end),
            WinterExtraGemsHabiticaPromotion(start, end),
            FlashExtraGemsHabiticaPromotion(start, end),
        )

    @Before
    fun setUp() {
        hiltRule.inject()
        mockkObject(MainNavigationController)
        every { MainNavigationController.navigate(any<Int>(), any()) } just runs
    }

    @After
    fun tearDown() {
        unmockkObject(MainNavigationController)
    }

    private fun date(
        year: Int,
        month: Int,
        day: Int,
    ): Date = Calendar.getInstance().apply { set(year, month, day, 12, 0, 0) }.time

    private fun themed(block: (AppCompatActivity) -> Unit) =
        withHiltActivity { activity ->
            activity.setTheme(R.style.MainAppTheme)
            block(activity)
        }

    @Test
    fun everyPromotionHasItsOwnMenuIcon() {
        mapOf(
            SpringExtraGemsHabiticaPromotion(null, null) to R.drawable.menu_spring_sale,
            SummerExtraGemsHabiticaPromotion(null, null) to R.drawable.menu_summer_sale,
            FallExtraGemsHabiticaPromotion(null, null) to R.drawable.menu_fall_sale,
            SpookyExtraGemsHabiticaPromotion(null, null) to R.drawable.menu_spooky_sale,
            WinterExtraGemsHabiticaPromotion(null, null) to R.drawable.menu_winter_sale,
            FlashExtraGemsHabiticaPromotion(null, null) to R.drawable.menu_flash_sale,
            GiftOneGetOneHabiticaPromotion(null, null) to R.drawable.menu_g1g1,
        ).forEach { (promo, icon) -> promo.customMenuIcon shouldBe icon }
        Survey2021Promotion().customMenuIcon shouldBe null
    }

    @Test
    fun gemSalesSellGemsAndGiftOneGetOneSellsSubscriptions() {
        gemSales.forEach { it.promoType shouldBe PromoType.GEMS_AMOUNT }
        GiftOneGetOneHabiticaPromotion(start, end).promoType shouldBe PromoType.SUBSCRIPTION
    }

    @Test
    fun gemSalesShowTheBonusAmountForEachBundle() =
        themed { activity ->
            val expected = mapOf(4 to "5", 21 to "30", 42 to "60", 84 to "125")
            gemSales.forEach { promo ->
                expected.forEach { (regular, bonus) ->
                    val binding = PurchaseGemViewBinding.inflate(LayoutInflater.from(activity))
                    promo.configureGemView(binding, regular)
                    binding.gemAmount.text.toString() shouldBe bonus
                    binding.footerTextView.visibility shouldBe View.VISIBLE
                    binding.footerTextView.text.toString() shouldBe activity.getString(R.string.usually_x_gems, regular)
                }
            }
        }

    @Test
    fun gemSalesLeaveUnknownBundleAmountsAlone() =
        themed { activity ->
            val binding = PurchaseGemViewBinding.inflate(LayoutInflater.from(activity))
            binding.gemAmount.text = "unchanged"
            gemSales.first().configureGemView(binding, 7)
            binding.gemAmount.text.toString() shouldBe "unchanged"
        }

    @Test
    fun gemSaleBannerShowsTheSaleDates() =
        themed { activity ->
            gemSales.forEach { promo ->
                val binding = FragmentGemPurchaseBinding.inflate(LayoutInflater.from(activity))
                promo.configurePurchaseBanner(binding)
                binding.promoBanner.visibility shouldBe View.VISIBLE
                binding.promoBannerDurationView.text.toString() shouldBe activity.getString(R.string.x_to_y, "Nov 24", "Dec 3")
            }
        }

    @Test
    fun gemSaleMenuEntryOpensThePromoInfo() =
        themed { activity ->
            gemSales.forEach { promo ->
                val view = PromoMenuView(activity)
                promo.configurePromoMenuView(view)
                view.binding.descriptionView.text.toString() shouldBe activity.getString(R.string.gem_promo_menu_description)
                view.binding.titleTextView.visibility shouldBe View.GONE
                view.binding.titleImageView.visibility shouldBe View.VISIBLE
                view.binding.button.performClick()
            }
            verify(exactly = gemSales.size) { MainNavigationController.navigate(R.id.promoInfoFragment, null) }
        }

    @Test
    fun giftOneGetOneMenuEntryOpensThePromoInfo() =
        themed { activity ->
            val view = PromoMenuView(activity)
            GiftOneGetOneHabiticaPromotion(start, end).configurePromoMenuView(view)
            view.binding.titleTextView.text.toString() shouldBe activity.getString(R.string.promo_g1g1_prompt)
            view.binding.descriptionView.text.toString() shouldBe activity.getString(R.string.promo_g1g1_description)
            view.binding.button.performClick()
            verify { MainNavigationController.navigate(R.id.promoInfoFragment, null) }
        }

    @Test
    fun giftOneGetOneBannersShowTheEndDate() =
        themed { activity ->
            val promo = GiftOneGetOneHabiticaPromotion(start, end)
            val expected = activity.getString(R.string.gift_one_get_one_purchase_banner, "Dec 3")

            val gems = FragmentGemPurchaseBinding.inflate(LayoutInflater.from(activity))
            promo.configurePurchaseBanner(gems)
            gems.promoBannerTitleText.text.toString() shouldBe activity.getString(R.string.gift_one_get_one)
            gems.promoBannerSubtitleText.text.toString() shouldBe expected
            gems.promoBannerTitleImage.visibility shouldBe View.GONE

            val subscription = FragmentSubscriptionBinding.inflate(LayoutInflater.from(activity))
            promo.configurePurchaseBanner(subscription)
            subscription.content.promoBanner.visibility shouldBe View.VISIBLE
            subscription.content.promoBannerSubtitleText.text.toString() shouldBe expected
        }

    @Test
    fun giftOneGetOneDoesNotChangeGemBundles() =
        themed { activity ->
            val binding = PurchaseGemViewBinding.inflate(LayoutInflater.from(activity))
            binding.gemAmount.text = "21"
            GiftOneGetOneHabiticaPromotion(start, end).configureGemView(binding, 21)
            binding.gemAmount.text.toString() shouldBe "21"
            binding.footerTextView.visibility shouldBe View.GONE
        }
}
