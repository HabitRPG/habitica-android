package com.habitrpg.common.habitica.api

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.habitrpg.common.habitica.helpers.KeyHelper
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HostConfigStorageTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val preferences: SharedPreferences = context.getSharedPreferences("host-config-test", Context.MODE_PRIVATE)
    private val keyHelper =
        mockk<KeyHelper> {
            every { encrypt(any()) } answers { "encrypted-${firstArg<String>()}" }
            every { decrypt(any()) } answers { firstArg<String>().removePrefix("encrypted-") }
        }
    private val brokenKeyHelper = mockk<KeyHelper> { every { encrypt(any()) } throws IllegalStateException() }
    private val hostConfig = HostConfig("https://habitica.com", "443", "", "user-1")

    @Test
    fun readsBackASavedKey() {
        HostConfig.saveAPIKey(preferences, keyHelper, "user-1", "token")
        preferences.getString("UserID", null) shouldBe "user-1"
        preferences.getString("user-1", null) shouldBe "encrypted-token"
        preferences.contains("APIToken") shouldBe false
        hostConfig.loadAPIKey(preferences, keyHelper) shouldBe "token"
    }

    @Test
    fun keepsTheLoginWhenTheKeystoreIsBroken() {
        HostConfig.saveAPIKey(preferences, brokenKeyHelper, "user-1", "token")
        hostConfig.loadAPIKey(preferences, brokenKeyHelper) shouldBe "token"
        preferences.getString("APIToken", null) shouldBe "token"
    }

    @Test
    fun encryptsAPlainKeyOnceTheKeystoreWorks() {
        preferences.edit { putString("APIToken", "token") }
        hostConfig.loadAPIKey(preferences, keyHelper) shouldBe "token"
        preferences.getString("user-1", null) shouldBe "encrypted-token"
        preferences.contains("APIToken") shouldBe false
    }

    @Test
    fun hasNoKeyWithoutALogin() {
        hostConfig.loadAPIKey(preferences, keyHelper) shouldBe ""
        preferences.edit { putString("user-1", " ") }
        hostConfig.loadAPIKey(preferences, keyHelper) shouldBe ""
    }
}
