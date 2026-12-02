package com.habitrpg.android.habitica.data.local.implementation

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.habitrpg.android.habitica.models.inventory.Quest
import com.habitrpg.android.habitica.models.inventory.QuestProgress
import com.habitrpg.android.habitica.models.social.UserParty
import com.habitrpg.android.habitica.models.tasks.Task
import com.habitrpg.android.habitica.models.user.Items
import com.habitrpg.android.habitica.models.user.OwnedItem
import com.habitrpg.android.habitica.models.user.Preferences
import com.habitrpg.android.habitica.models.user.Purchases
import com.habitrpg.android.habitica.models.user.Stats
import com.habitrpg.android.habitica.models.user.SubscriptionPlan
import com.habitrpg.android.habitica.models.user.User
import com.habitrpg.shared.habitica.models.tasks.TaskType
import io.realm.Realm
import io.realm.RealmConfiguration
import io.realm.RealmList
import io.realm.RealmModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs each test on the main (Looper) thread against a fresh in-memory Realm, because the repositories'
 * flows are built on RealmResults.toFlow(), which needs a Looper. Mirrors the app config (default module).
 */
@RunWith(AndroidJUnit4::class)
abstract class RealmTestCase {
    protected lateinit var realm: Realm

    protected fun realmTest(block: suspend CoroutineScope.() -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        Realm.init(instrumentation.targetContext)
        resetPendingSaves()
        var error: Throwable? = null
        instrumentation.runOnMainSync {
            val config =
                RealmConfiguration
                    .Builder()
                    .inMemory()
                    .name("test-${UUID.randomUUID()}")
                    .allowWritesOnUiThread(true)
                    .allowQueriesOnUiThread(true)
                    .build()
            realm = Realm.getInstance(config)
            try {
                runBlocking { block() }
            } catch (e: Throwable) {
                error = e
            } finally {
                if (!realm.isClosed) {
                    if (realm.isInTransaction) realm.cancelTransaction()
                    realm.close()
                }
                try {
                    Realm.deleteRealm(config)
                } catch (e: Throwable) {
                    if (error == null) error = e
                }
            }
        }
        error?.let { throw it }
    }

    protected fun write(block: (Realm) -> Unit) = realm.executeTransaction(block)

    protected fun <T : RealmModel> insert(vararg objects: T) = write { r -> objects.forEach { r.insertOrUpdate(it) } }

    protected fun <T : RealmModel> count(clazz: Class<T>) = realm.where(clazz).count()

    protected fun liveUser(id: String = USER_ID): User = realm.where(User::class.java).equalTo("id", id).findFirst()!!

    protected fun liveTask(
        id: String,
        owner: String = USER_ID,
    ): Task =
        realm
            .where(Task::class.java)
            .equalTo("id", id)
            .equalTo("ownerID", owner)
            .findFirst()!!

    companion object {
        const val USER_ID = "user-1"
        const val OTHER_USER_ID = "user-2"

        // The base repository keeps its save queue in static state; reset it so one failing test can't poison the next.
        fun resetPendingSaves() {
            val clazz = RealmBaseLocalRepository::class.java
            (clazz.getDeclaredField("isSaving").apply { isAccessible = true }.get(null) as AtomicBoolean).set(false)
            (clazz.getDeclaredField("pendingSaves").apply { isAccessible = true }.get(null) as MutableList<*>)
                .let { (it as MutableList<Any>).clear() }
        }

        fun task(
            id: String,
            owner: String = USER_ID,
            type: TaskType = TaskType.HABIT,
            position: Int = 0,
            completed: Boolean = false,
            text: String = id,
        ) = Task().apply {
            this.id = id
            this.ownerID = owner
            this.type = type
            this.position = position
            this.completed = completed
            this.text = text
        }

        fun ownedItem(
            key: String,
            type: String,
            count: Int,
            userID: String = USER_ID,
        ) = OwnedItem().apply {
            this.key = key
            this.itemType = type
            this.numberOwned = count
            this.userID = userID
        }

        fun user(
            id: String = USER_ID,
            versionNumber: Int = 0,
        ) = User().apply {
            this.id = id
            this.versionNumber = versionNumber
            stats = Stats().apply { hp = 50.0 }
            preferences = Preferences()
            items =
                Items().apply {
                    eggs = RealmList()
                    food = RealmList()
                    hatchingPotions = RealmList()
                    quests = RealmList()
                    special = RealmList()
                    pets = RealmList()
                    mounts = RealmList()
                }
            party = UserParty()
            purchased = Purchases().apply { plan = SubscriptionPlan() }
        }

        fun questWithProgress(id: String) =
            Quest().apply {
                this.id = id
                key = "quest-$id"
                progress = QuestProgress()
            }
    }
}
