package com.habitrpg.common.habitica.helpers

import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LanguageHelperTest {
    @Test
    fun mapsPreferencesToLocaleAndServerLanguage() {
        mapOf(
            "de" to (Locale("de") to "de"),
            "iw" to (Locale("iw") to "he"),
            "in" to (Locale("in") to "id"),
            "hr" to (Locale("hr", "HR") to "hr"),
            "pt" to (Locale("pt", "PT") to "pt"),
            "pt_BR" to (Locale("pt", "BR") to "pt_BR"),
            "zh_TW" to (Locale("zh", "TW") to "zh_TW"),
        ).forEach { (preference, expected) ->
            val helper = LanguageHelper(preference)
            helper.locale to helper.languageCode shouldBe expected
            helper.localeListCompat[0] shouldBe expected.first
        }
    }

    @Test
    fun usesEnglishWithoutAPreference() {
        LanguageHelper(null).locale shouldBe Locale("en")
    }

    @Test
    fun createsLanguageTags() {
        mapOf(
            null to "en",
            "de" to "de",
            "iw" to "iw",
            "in" to "in",
            "hr" to "hr-HR",
            "pt" to "pt-PT",
            "pt_BR" to "pt-BR",
            "en_GB" to "en-GB",
            "zh_TW" to "zh-TW",
            "es_MX" to "es-MX",
        ).forEach { (preference, tag) -> LanguageHelper.getLanguageTag(preference) shouldBe tag }
    }
}
