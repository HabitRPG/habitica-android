package com.habitrpg.shared.habitica.models.responses

import com.habitrpg.shared.habitica.models.AvatarBuffs
import com.habitrpg.shared.habitica.models.AvatarStats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeStats(
    override var lvl: Int? = 5,
    override var exp: Double? = 90.0,
    override var hp: Double? = 30.0,
    override var gp: Double? = 10.0,
    override var mp: Double? = 20.0,
    override var toNextLevel: Int? = 100,
) : AvatarStats {
    override val buffs: AvatarBuffs? = null
    override var habitClass: String? = null
    override var points: Int? = null
    override var maxHealth: Int? = 50
    override var maxMP: Int? = 50
}

class TaskScoringResultTest {
    private fun data(
        level: Int = 5,
        experience: Double = 95.0,
        health: Double = 30.0,
    ) = TaskDirectionData().apply {
        lvl = level
        exp = experience
        hp = health
        gp = 12.5
        mp = 19.0
    }

    @Test
    fun calculatesTheDifferenceToTheOldStats() {
        val result = TaskScoringResult(data(health = 28.0), FakeStats())
        assertEquals(5.0, result.experienceDelta)
        assertEquals(-2.0, result.healthDelta)
        assertEquals(2.5, result.goldDelta)
        assertEquals(-1.0, result.manaDelta)
        assertEquals(5, result.level)
        assertFalse(result.hasLeveledUp)
        assertFalse(result.hasDied)
    }

    @Test
    fun includesTheRestOfTheOldLevelWhenLevelingUp() {
        val result = TaskScoringResult(data(level = 6, experience = 4.0), FakeStats())
        assertTrue(result.hasLeveledUp)
        assertEquals(14.0, result.experienceDelta)
    }

    @Test
    fun detectsDeath() {
        assertTrue(TaskScoringResult(data(health = 0.0), FakeStats()).hasDied)
        assertTrue(TaskScoringResult(data(health = -3.0), FakeStats()).hasDied)
    }

    @Test
    fun includesDropsAndQuestProgress() {
        val data =
            data().apply {
                _tmp =
                    TaskDirectionDataTemp().apply {
                        drop = TaskDirectionDataDrop(key = "Wolf", type = "Egg")
                        quest =
                            TaskDirectionDataQuest().apply {
                                progressDelta = 3.5
                                collection = 2
                            }
                    }
            }
        val result = TaskScoringResult(data, FakeStats())
        assertEquals("Wolf", result.drop?.key)
        assertEquals(3.5, result.questDamage)
        assertEquals(2, result.questItemsFound)
    }

    @Test
    fun hasNoQuestProgressOutsideOfQuests() {
        val result = TaskScoringResult(data(), FakeStats())
        assertNull(result.drop)
        assertNull(result.questDamage)
        assertNull(result.questItemsFound)
    }

    @Test
    fun treatsMissingStatsAsZero() {
        val result = TaskScoringResult(data(), null)
        assertEquals(30.0, result.healthDelta)
        assertEquals(12.5, result.goldDelta)
        assertTrue(result.hasLeveledUp)
    }
}
