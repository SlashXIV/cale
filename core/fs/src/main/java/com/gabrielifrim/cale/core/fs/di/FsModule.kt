package com.gabrielifrim.cale.core.fs.di

import com.gabrielifrim.cale.core.domain.repository.FileInspectionRepository
import com.gabrielifrim.cale.core.domain.repository.FileOperationsRepository
import com.gabrielifrim.cale.core.domain.repository.FileSystemRepository
import com.gabrielifrim.cale.core.domain.repository.TrashRepository
import com.gabrielifrim.cale.core.fs.LocalFileInspectionRepository
import com.gabrielifrim.cale.core.fs.LocalFileOperationsRepository
import com.gabrielifrim.cale.core.fs.LocalNioFileSystemRepository
import com.gabrielifrim.cale.core.fs.VolumeTrashRepository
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

    @Binds
    @Singleton
    abstract fun bindFileOperationsRepository(impl: LocalFileOperationsRepository): FileOperationsRepository

    @Binds
    @Singleton
    abstract fun bindTrashRepository(impl: VolumeTrashRepository): TrashRepository

    @Binds
    @Singleton
    abstract fun bindFileInspectionRepository(impl: LocalFileInspectionRepository): FileInspectionRepository
}
