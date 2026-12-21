package com.habitrpg.shared.habitica.models

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

private class FakeAvatar(
    override val balance: Double = 0.0,
    private val valid: Boolean = true,
) : Avatar {
    override val id: String? = "user-1"
    override val authentication: AvatarAuthentication? = null
    override val stats: AvatarStats? = null
    override val preferences: AvatarPreferences? = null
    override val flags: AvatarFlags? = null
    override val items: AvatarItems? = null
    override val hourglassCount: Int = 0

    override fun isValid() = valid
}

class AvatarTest {
    @Test
    fun hasFourGemsPerBalance() {
        assertEquals(10, FakeAvatar(balance = 2.5).gemCount)
    }

    @Test
    fun hasNoGemsWhenInvalid() {
        assertEquals(0, FakeAvatar(balance = 2.5, valid = false).gemCount)
    }

    @Test
    fun fallsBackToDefaultsForMissingData() {
        val avatar = FakeAvatar()
        assertNull(avatar.username)
        assertNull(avatar.formattedUsername)
        assertNull(avatar.costume)
        assertNull(avatar.equipped)
        assertEquals("", avatar.currentMount)
        assertEquals("", avatar.currentPet)
        assertFalse(avatar.sleep)
        assertFalse(avatar.hasClass)
    }
}
