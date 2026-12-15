package com.sangeeta.careersync.app.data.resume

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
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
        WHERE r.ownerUid = :owner AND v.number = 1
        ORDER BY r.modifiedAt DESC, r.resumeId
    """)
    abstract fun observeLibrary(owner: String): Flow<List<ResumeSummary>>

    @Query("SELECT COUNT(*) FROM resumes WHERE ownerUid = :owner")
    abstract fun observeCount(owner: String): Flow<Int>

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
}

@Database(entities = [ResumeEntity::class, ResumeVersionEntity::class], version = 1, exportSchema = true)
internal abstract class ResumeDatabase : RoomDatabase() {
    abstract fun resumes(): ResumeDao
}
