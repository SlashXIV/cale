package com.gabrielifrim.cale.core.shizuku.di

import com.gabrielifrim.cale.core.domain.repository.ShizukuFileSystemGateway
import com.gabrielifrim.cale.core.shizuku.ShizukuManager
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ShizukuModule {

    @Binds
    @Singleton
    abstract fun bindShizukuGateway(impl: ShizukuManager): ShizukuFileSystemGateway
}
