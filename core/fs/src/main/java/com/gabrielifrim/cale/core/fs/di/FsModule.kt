package com.gabrielifrim.cale.core.fs.di

import com.gabrielifrim.cale.core.domain.repository.FileSystemRepository
import com.gabrielifrim.cale.core.fs.LocalNioFileSystemRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class FsModule {

    @Binds
    @Singleton
    abstract fun bindFileSystemRepository(impl: LocalNioFileSystemRepository): FileSystemRepository
}
