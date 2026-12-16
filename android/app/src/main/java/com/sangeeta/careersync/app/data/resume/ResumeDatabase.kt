package com.sangeeta.careersync.app.data.resume

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Embedded
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sangeeta.careersync.app.data.application.JobApplication
import com.sangeeta.careersync.app.data.application.JobDao
import com.sangeeta.careersync.app.data.application.JobStatusEvent
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "resumes",
    primaryKeys = ["ownerUid", "resumeId"],
    indices = [Index(value = ["ownerUid", "modifiedAt"])],
)
internal data class ResumeEntity(
    val ownerUid: String,
    val resumeId: String,
    val name: String,
    val targetRole: String?,
    val createdAt: Long,
    val modifiedAt: Long,
)

@Entity(
    tableName = "resume_versions",
    primaryKeys = ["ownerUid", "resumeId", "versionId"],
    foreignKeys = [ForeignKey(
        entity = ResumeEntity::class,
        parentColumns = ["ownerUid", "resumeId"],
        childColumns = ["ownerUid", "resumeId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [
        Index(value = ["ownerUid", "resumeId", "number"], unique = true),
        Index(value = ["relativePath"], unique = true),
    ],
)
internal data class ResumeVersionEntity(
    val ownerUid: String,
    val resumeId: String,
    val versionId: String,
    val number: Int,
    val relativePath: String,
    val originalFilename: String,
    val sizeBytes: Long,
    val createdAt: Long,
    val notes: String? = null,
)

internal data class ResumeVersionRow(
    @Embedded val version: ResumeVersionEntity,
    val name: String,
    val targetRole: String?,
    val resumeCreatedAt: Long,
    val modifiedAt: Long,
)

internal data class ResumeSummary(
    val resumeId: String,
    val name: String,
    val targetRole: String?,
    val createdAt: Long,
    val sizeBytes: Long,
)

@Dao
internal abstract class ResumeDao {
    @Query("""
        SELECT r.resumeId, r.name, r.targetRole, r.createdAt, v.sizeBytes
        FROM resumes r JOIN resume_versions v
          ON r.ownerUid = v.ownerUid AND r.resumeId = v.resumeId
        WHERE r.ownerUid = :owner AND v.number = (
            SELECT MAX(number) FROM resume_versions WHERE ownerUid = r.ownerUid AND resumeId = r.resumeId
        )
        ORDER BY r.modifiedAt DESC, r.resumeId
    """)
    abstract fun observeLibrary(owner: String): Flow<List<ResumeSummary>>

    @Query("SELECT COUNT(*) FROM resumes WHERE ownerUid = :owner")
    abstract fun observeCount(owner: String): Flow<Int>

    @Query("""
        SELECT v.*, r.name, r.targetRole, r.createdAt AS resumeCreatedAt, r.modifiedAt
        FROM resumes r JOIN resume_versions v ON r.ownerUid = v.ownerUid AND r.resumeId = v.resumeId
        WHERE r.ownerUid = :owner AND r.resumeId = :resumeId ORDER BY v.number DESC
    """)
    abstract fun observeVersions(owner: String, resumeId: String): Flow<List<ResumeVersionRow>>

    @Query("SELECT * FROM resume_versions WHERE ownerUid = :owner AND resumeId = :resumeId AND versionId = :versionId")
    abstract suspend fun version(owner: String, resumeId: String, versionId: String): ResumeVersionEntity?

    @Query("SELECT MAX(number) FROM resume_versions WHERE ownerUid = :owner AND resumeId = :resumeId")
    protected abstract suspend fun latestNumber(owner: String, resumeId: String): Int?

    @Query("UPDATE resumes SET modifiedAt = MAX(modifiedAt, :time) WHERE ownerUid = :owner AND resumeId = :resumeId")
    protected abstract suspend fun touch(owner: String, resumeId: String, time: Long): Int

    @Query("""
        UPDATE resumes SET name = :name, targetRole = :role, modifiedAt = MAX(modifiedAt, :time)
        WHERE ownerUid = :owner AND resumeId = :resumeId
    """)
    abstract suspend fun edit(owner: String, resumeId: String, name: String, role: String?, time: Long): Int

    // Internal maintenance only. Reconciliation must protect references from every account.
    @Query("SELECT relativePath FROM resume_versions")
    abstract suspend fun allReferencedPaths(): List<String>

    @Query("SELECT EXISTS(SELECT 1 FROM resume_versions WHERE ownerUid = :owner AND relativePath = :path)")
    abstract suspend fun references(owner: String, path: String): Boolean

    @Insert
    protected abstract suspend fun insertResume(resume: ResumeEntity)

    @Insert
    protected abstract suspend fun insertVersion(version: ResumeVersionEntity)

    @Transaction
    open suspend fun insertInitialVersion(resume: ResumeEntity, version: ResumeVersionEntity) {
        require(resume.ownerUid == version.ownerUid && resume.resumeId == version.resumeId && version.number == 1)
        insertResume(resume)
        insertVersion(version)
    }

    @Transaction
    open suspend fun appendVersion(version: ResumeVersionEntity) {
        val latest = latestNumber(version.ownerUid, version.resumeId) ?: throw MissingResume()
        check(latest < Int.MAX_VALUE)
        insertVersion(version.copy(number = latest + 1))
        check(touch(version.ownerUid, version.resumeId, version.createdAt) == 1)
    }
}

internal val ResumeMigration1To2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE resume_versions ADD COLUMN notes TEXT")
    }
}

@Database(entities = [ResumeEntity::class, ResumeVersionEntity::class, JobApplication::class, JobStatusEvent::class],
    version = 3, exportSchema = true)
internal abstract class ResumeDatabase : RoomDatabase() {
    abstract fun resumes(): ResumeDao
    abstract fun jobs(): JobDao
}
