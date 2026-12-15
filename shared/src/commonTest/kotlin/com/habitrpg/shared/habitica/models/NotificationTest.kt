package com.habitrpg.shared.habitica.models

import com.habitrpg.shared.habitica.models.notifications.AchievementData
import com.habitrpg.shared.habitica.models.notifications.FirstDropData
import com.habitrpg.shared.habitica.models.notifications.LoginIncentiveData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NotificationTest {
    private fun notification(type: String?) = Notification().apply { this.type = type }

    private fun serialName(type: String?) =
        notification(type)
            .getDataSerializer()
            ?.descriptor
            ?.serialName

    @Test
    fun choosesTheDataForTheType() {
        assertEquals(LoginIncentiveData.serializer().descriptor.serialName, serialName("LOGIN_INCENTIVE"))
        assertEquals(FirstDropData.serializer().descriptor.serialName, serialName("FIRST_DROPS"))
    }

    @Test
    fun readsEveryAchievementAsAchievementData() {
        val achievement = AchievementData.serializer().descriptor.serialName
        val types =
            Notification.Type.entries
                .map { it.type }
                .filter { it.contains("ACHIEVEMENT") }
        (types + "ACHIEVEMENT_ADDED_IN_THE_FUTURE").forEach { assertEquals(achievement, serialName(it), it) }
    }

    @Test
    fun hasNoDataForUnknownTypes() {
        assertNull(serialName("SOMETHING_ELSE"))
        assertNull(serialName(null))
    }

    @Test
    fun ordersImportantNotificationsFirst() {
        val types =
            listOf(
                "SOMETHING_ELSE",
                "NEW_CHAT_MESSAGE",
                "NEW_MYSTERY_ITEMS",
                "UNALLOCATED_STATS_POINTS",
                "PARTY_INVITATION",
                "GUILD_INVITATION",
                "NEW_STUFF",
            )
        assertEquals(types.reversed(), types.sortedBy { notification(it).priority })
    }
}
