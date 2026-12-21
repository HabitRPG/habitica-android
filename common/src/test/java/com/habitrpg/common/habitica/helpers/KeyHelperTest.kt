package com.habitrpg.common.habitica.helpers

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.KeyStore
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KeyHelperTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val preferences: SharedPreferences = context.getSharedPreferences("key-helper-test", Context.MODE_PRIVATE)

    private fun helper(keyByte: Byte = 1): KeyHelper {
        val keyStore =
            mockk<KeyStore>(relaxed = true) {
                every { containsAlias(any()) } returns true
                every { getKey(any(), any()) } returns SecretKeySpec(ByteArray(16) { keyByte }, "AES")
            }
        return KeyHelper(context, preferences, keyStore)
    }

    @Test
    fun decryptsWhatItEncrypted() {
        val encrypted = helper().encrypt("api-tokën")
        encrypted shouldNotBe "api-tokën"
        // A new instance stands for the next app start, it has to reuse the stored IV
        helper().decrypt(encrypted) shouldBe "api-tokën"
        preferences.getString(KeyHelper.PUBLIC_IV, null).shouldNotBeNull()
    }

    @Test
    fun returnsNullForValuesOfAnotherKey() {
        helper(2).decrypt(helper(1).encrypt("api-token")) shouldBe null
    }

    @Test
    fun returnsNullForValuesThatWereNeverEncrypted() {
        helper().decrypt("not encrypted!") shouldBe null
        helper().decrypt("") shouldBe null
    }
}
