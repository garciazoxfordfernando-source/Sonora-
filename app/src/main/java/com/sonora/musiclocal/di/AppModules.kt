package com.sonora.musiclocal.di

import android.content.Context
import androidx.room.Room
import com.sonora.musiclocal.data.local.db.MusicDao
import com.sonora.musiclocal.data.local.db.SonoraDatabase
import com.sonora.musiclocal.data.repository.MusicRepositoryImpl
import com.sonora.musiclocal.data.repository.SettingsRepositoryImpl
import com.sonora.musiclocal.domain.repository.MusicRepository
import com.sonora.musiclocal.domain.repository.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

  @Provides
  @Singleton
  fun provideSonoraDatabase(@ApplicationContext context: Context): SonoraDatabase =
    Room.databaseBuilder(context, SonoraDatabase::class.java, "sonora_library.db")
      .addMigrations(
        SonoraDatabase.MIGRATION_1_2,
        SonoraDatabase.MIGRATION_2_3,
        SonoraDatabase.MIGRATION_3_4,
        SonoraDatabase.MIGRATION_4_5,
      )
      .fallbackToDestructiveMigration(dropAllTables = true)
      .build()

  @Provides
  fun provideMusicDao(database: SonoraDatabase): MusicDao = database.musicDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

  @Binds
  @Singleton
  abstract fun bindMusicRepository(impl: MusicRepositoryImpl): MusicRepository

  @Binds
  @Singleton
  abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository
}
