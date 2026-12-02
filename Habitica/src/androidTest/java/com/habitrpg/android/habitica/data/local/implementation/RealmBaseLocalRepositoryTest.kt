package com.habitrpg.android.habitica.data.local.implementation

import com.habitrpg.android.habitica.models.Tag
import com.habitrpg.android.habitica.models.tasks.Task
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import org.junit.Test

/** Exercises the shared save/modify/delete machinery through the smallest concrete repository. */
class RealmBaseLocalRepositoryTest : RealmTestCase() {
    private val repo get() = RealmTagLocalRepository(realm)

    @Test
    fun saveSingleObjectAndList() =
        realmTest {
            repo.save(task("a"))
            repo.save(listOf(task("b"), task("c")))
            count(Task::class.java) shouldBe 3
        }

    @Test
    fun modifyUpdatesLiveObjectAndDeleteRemovesIt() =
        realmTest {
            insert(task("a"))
            val frozen = RealmTaskLocalRepository(realm).getTask("a").first()
            repo.modify(frozen) { it.text = "changed" }
            liveTask("a").text shouldBe "changed"
            repo.delete(frozen)
            count(Task::class.java) shouldBe 0
            // object no longer exists: both are no-ops
            repo.modify(frozen) { it.text = "again" }
            repo.delete(frozen)
        }

    @Test
    fun getLiveObjectReturnsUnmanagedObjectsAsIs() =
        realmTest {
            val unmanaged = task("a")
            repo.getLiveObject(unmanaged) shouldBeSameInstanceAs unmanaged
            // a managed object that isn't a BaseMainObject can't be re-queried
            insert(Tag().apply { id = "t" })
            repo.getLiveObject(realm.where(Tag::class.java).findFirst()!!).shouldBeNull()
        }

    @Test
    fun unmanagedCopies() =
        realmTest {
            insert(task("a"), task("b"))
            repo.getUnmanagedCopy(liveTask("a")).isManaged shouldBe false
            val unmanaged = task("x")
            repo.getUnmanagedCopy(unmanaged) shouldBeSameInstanceAs unmanaged
            repo.getUnmanagedCopy(realm.where(Task::class.java).findAll()).all { !it.isManaged } shouldBe true
        }

    @Test
    fun liveUserAndQueryUser() =
        realmTest {
            insert(user())
            repo.getLiveUser(USER_ID)!!.id shouldBe USER_ID
            repo.getLiveUser("unknown").shouldBeNull()
            repo.queryUser(USER_ID).first().id shouldBe USER_ID
        }

    @Test
    fun closedRepositoryIsInert() =
        realmTest {
            insert(task("a"))
            val managed = liveTask("a")
            val r = repo
            r.refreshLocalData()
            r.close()
            r.isClosed shouldBe true
            r.refreshLocalData()
            r.getUnmanagedCopy(listOf(managed)).shouldBeEmpty()
            r.getLiveObject(managed).shouldBeNull()
            r.modify(managed) { it.text = "x" }
            r.delete(managed)
            r.getTags(USER_ID).toList().shouldBeEmpty()
        }

    @Test
    fun saveAfterClosedRepositoryStillWorksForOtherRepositories() =
        realmTest {
            val closedRealm =
                io.realm.Realm.getInstance(
                    io.realm.RealmConfiguration
                        .Builder()
                        .inMemory()
                        .name("closed-${java.util.UUID.randomUUID()}")
                        .allowWritesOnUiThread(true)
                        .allowQueriesOnUiThread(true)
                        .build(),
                )
            val closed = RealmTagLocalRepository(closedRealm)
            closedRealm.close()
            closed.save(task("lost"))
            repo.save(task("a"))
            count(Task::class.java) shouldBe 1
        }

    @Test
    fun failingTransactionDoesNotBlockLaterSaves() =
        realmTest {
            runCatching { RealmTaskLocalRepository(realm).executeTransaction { error("boom") } }
            repo.save(task("a"))
            count(Task::class.java) shouldBe 1
        }
}
