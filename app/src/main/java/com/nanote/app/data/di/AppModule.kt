package com.nanote.app.data.di

import android.content.Context
import androidx.room.Room
import com.nanote.app.data.db.AppDatabase
import com.nanote.app.data.db.FolderDao
import com.nanote.app.data.db.MIGRATION_1_2
import com.nanote.app.data.db.MIGRATION_2_3
import com.nanote.app.data.db.MIGRATION_3_4
import com.nanote.app.data.db.MIGRATION_4_5
import com.nanote.app.data.db.MIGRATION_5_6
import com.nanote.app.data.db.NotebookDao
import com.nanote.app.data.db.PageDao
import com.nanote.app.data.db.StudyAttemptDao
import com.nanote.app.data.db.StudyCardDao
import com.nanote.app.data.db.StudyDeckDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "nanote.db")
            // Real migrations only — never wipe user notebooks on upgrade.
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
            .build()

    @Provides
    fun provideFolderDao(db: AppDatabase): FolderDao = db.folderDao()

    @Provides
    fun provideNotebookDao(db: AppDatabase): NotebookDao = db.notebookDao()

    @Provides
    fun providePageDao(db: AppDatabase): PageDao = db.pageDao()

    @Provides
    fun provideStudyDeckDao(db: AppDatabase): StudyDeckDao = db.studyDeckDao()

    @Provides
    fun provideStudyCardDao(db: AppDatabase): StudyCardDao = db.studyCardDao()

    @Provides
    fun provideStudyAttemptDao(db: AppDatabase): StudyAttemptDao = db.studyAttemptDao()
}
