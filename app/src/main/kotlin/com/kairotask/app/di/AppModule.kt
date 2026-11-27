package com.kairotask.app.di

import com.kairotask.app.BuildConfig
import com.kairotask.app.core.billing.IsDebugBuild
import com.kairotask.app.core.engine.HysteresisGeofenceTracker
import com.kairotask.app.core.engine.TriggerEvaluationEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    @IsDebugBuild
    fun provideIsDebugBuild(): Boolean = BuildConfig.DEBUG

    @Provides
    @Singleton
    fun provideHysteresisGeofenceTracker(): HysteresisGeofenceTracker = HysteresisGeofenceTracker()

    @Provides
    @Singleton
    fun provideTriggerEvaluationEngine(
        tracker: HysteresisGeofenceTracker
    ): TriggerEvaluationEngine = TriggerEvaluationEngine(tracker)
}
