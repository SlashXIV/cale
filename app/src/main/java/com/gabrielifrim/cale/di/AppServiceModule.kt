package com.gabrielifrim.cale.di

import com.gabrielifrim.cale.core.fs.OperationServiceController
import com.gabrielifrim.cale.service.AndroidOperationServiceController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AppServiceModule {

    @Binds
    @Singleton
    abstract fun bindOperationServiceController(
        impl: AndroidOperationServiceController,
    ): OperationServiceController
}
