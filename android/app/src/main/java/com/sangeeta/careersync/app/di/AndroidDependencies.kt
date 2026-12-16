package com.sangeeta.careersync.app.di

import android.content.Context
import android.os.Build
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sangeeta.careersync.app.data.application.JobMigration2To3
import com.sangeeta.careersync.app.data.application.installJobGuards
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.sangeeta.careersync.app.BuildConfig
import com.sangeeta.careersync.app.auth.AccountApi
import com.sangeeta.careersync.app.auth.FirebaseSessionGateway
import com.sangeeta.careersync.app.auth.SessionDependencies
import com.sangeeta.careersync.app.auth.permitsBackendUrl
import com.sangeeta.careersync.app.data.local.PreferencesWorkspaceStore
import com.sangeeta.careersync.app.data.local.WorkspaceStore
import com.sangeeta.careersync.app.data.local.workspacePreferences
import com.sangeeta.careersync.app.data.resume.ContentPdfDocuments
import com.sangeeta.careersync.app.data.resume.IsolatedPdfValidator
import com.sangeeta.careersync.app.data.resume.LocalResumeRepository
import com.sangeeta.careersync.app.data.resume.PdfDocuments
import com.sangeeta.careersync.app.data.resume.ResumeDatabase
import com.sangeeta.careersync.app.data.resume.ResumeMigration1To2
import com.sangeeta.careersync.app.data.resume.ResumeRepository
import com.sangeeta.careersync.app.data.resume.ResumeStorage
import com.sangeeta.careersync.app.data.resume.ResumeVersions
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.net.URI
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object AndroidDependencies {
    @Provides
    @Singleton
    fun session(@ApplicationContext context: Context): SessionDependencies {
        val webClientId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        val gateway = webClientId.takeIf { it != 0 && context.getString(it).isNotBlank() }
            ?.let { FirebaseApp.initializeApp(context) }?.let(FirebaseAuth::getInstance)?.let(::FirebaseSessionGateway)
        val api = runCatching { URI(BuildConfig.BACKEND_URL) }.getOrNull()
            ?.takeIf { permitsBackendUrl(it, BuildConfig.DEBUG, Build.VERSION.SDK_INT) }?.let(::AccountApi)
        return SessionDependencies(gateway, api?.let { it::currentAccount })
    }

    @Provides
    @Singleton
    fun workspace(@ApplicationContext context: Context): WorkspaceStore =
        PreferencesWorkspaceStore(context.workspacePreferences)

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): ResumeDatabase =
        Room.databaseBuilder(context, ResumeDatabase::class.java, "career-resumes.db")
            .addMigrations(ResumeMigration1To2, JobMigration2To3)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) = installJobGuards(db)
            }).build()

    @Provides
    fun jobs(database: ResumeDatabase) = database.jobs()

    @Provides
    fun dao(database: ResumeDatabase) = database.resumes()

    @Provides
    @Singleton
    fun storage(@ApplicationContext context: Context) = ResumeStorage(context.filesDir.resolve("resumes"))

    @Provides
    fun validator(@ApplicationContext context: Context): com.sangeeta.careersync.app.data.resume.PdfValidator =
        IsolatedPdfValidator(context)

    @Provides
    @Singleton
    fun repository(
        dao: com.sangeeta.careersync.app.data.resume.ResumeDao,
        storage: ResumeStorage,
        validator: com.sangeeta.careersync.app.data.resume.PdfValidator,
    ): LocalResumeRepository = LocalResumeRepository(dao, storage, validator)

    @Provides
    fun library(repository: LocalResumeRepository): ResumeRepository = repository

    @Provides
    fun versions(repository: LocalResumeRepository): ResumeVersions = repository

    @Provides
    fun documents(@ApplicationContext context: Context): PdfDocuments = ContentPdfDocuments(context.contentResolver)
}
