package com.habitrpg.android.habitica.modules

import android.content.Context
import com.habitrpg.android.habitica.data.ApiClient
import com.habitrpg.android.habitica.data.ContentRepository
import com.habitrpg.android.habitica.data.implementation.ContentRepositoryImpl
import com.habitrpg.android.habitica.data.local.ContentLocalRepository
import com.habitrpg.android.habitica.data.local.InventoryLocalRepository
import com.habitrpg.android.habitica.data.local.implementation.RealmContentLocalRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.realm.Realm
import io.realm.RealmConfiguration
import javax.inject.Singleton

@InstallIn(SingletonComponent::class)
@Module
open class RepositoryModule {
    @Singleton
    @Provides
    fun initRealm(
        @ApplicationContext context: Context,
    ): RealmConfiguration {
        Realm.init(context)
        val builder =
            RealmConfiguration
                .Builder()
                .deleteRealmIfMigrationNeeded()
                .allowWritesOnUiThread(true)
                .compactOnLaunch { totalBytes, usedBytes ->
                    // Compact if the file is over 50MB in size and less than 50% 'used'.
                    // Must be floating point division: Long division is always 0, which compacted on every cold start.
                    val fiftyMB = 50 * 1024 * 1024
                    (totalBytes > fiftyMB) && (usedBytes.toDouble() / totalBytes) < 0.5
                }
        val config = builder.build()
        Realm.setDefaultConfiguration(config)
        return config
    }

    @Provides
    open fun providesRealm(config: RealmConfiguration): Realm = Realm.getInstance(config)

    @Provides
    fun providesContentLocalRepository(realm: Realm): ContentLocalRepository = RealmContentLocalRepository(realm)

    @Provides
    fun providesContentRepository(
        contentLocalRepository: ContentLocalRepository,
        apiClient: ApiClient,
        @ApplicationContext context: Context,
        authenticationHandler: AuthenticationHandler,
        inventoryLocalRepository: InventoryLocalRepository,
    ): ContentRepository =
        ContentRepositoryImpl(
            contentLocalRepository,
            apiClient,
            context,
            authenticationHandler,
            inventoryLocalRepository,
        )
}
