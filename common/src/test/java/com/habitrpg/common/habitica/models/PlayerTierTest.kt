package com.habitrpg.common.habitica.models

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.habitrpg.common.habitica.R
import io.kotest.matchers.collections.shouldBeUnique
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayerTierTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun everyTierHasItsOwnColor() {
        (0..9).map { PlayerTier.getColorForTier(context, it) }.shouldBeUnique()
    }

    @Test
    fun unknownTiersUseTheDefaultColor() {
        val default = ContextCompat.getColor(context, R.color.contributor_0)
        PlayerTier.getColorForTier(context, -1) shouldBe default
        PlayerTier.getColorForTier(context, 10) shouldBe default
    }

    @Test
    fun tiersHaveUniqueIds() {
        PlayerTier.getTiers().map { it.id }.shouldBeUnique()
    }
}
