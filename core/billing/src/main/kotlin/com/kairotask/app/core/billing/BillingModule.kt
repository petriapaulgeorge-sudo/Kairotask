package com.kairotask.app.core.billing

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class BillingModule {
    @Binds
    @Singleton
    abstract fun bindEntitlementCacheStore(impl: EncryptedEntitlementCacheStore): EntitlementCacheStore

    @Binds
    @Singleton
    abstract fun bindPlayBillingGateway(impl: GooglePlayBillingGateway): PlayBillingGateway
}
