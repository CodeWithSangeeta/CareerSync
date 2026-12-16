package com.sangeeta.careersync.app.data.application

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sangeeta.careersync.app.data.resume.ResumeVersionEntity
import kotlinx.coroutines.flow.Flow

private const val TABLE = "job_applications"
private const val HISTORY = "application_status_history"

internal enum class JobStatus(val code: String, val label: String) {
    Saved("saved", "Saved"), Applied("applied", "Applied"), Assessment("assessment", "Assessment"),
    Interviewing("interviewing", "Interviewing"), Offer("offer", "Offer received"),
    Accepted("accepted", "Accepted"), Rejected("rejected", "Rejected"), Withdrawn("withdrawn", "Withdrawn");
}

internal data class JobFields(
    val company: String, val title: String, val location: String? = null, val postingUrl: String? = null,
    val description: String? = null, val notes: String? = null,
)

internal data class VersionRef(val resumeId: String, val versionId: String)

@Entity(
    tableName = TABLE, primaryKeys = ["ownerUid", "applicationId"],
    foreignKeys = [
        ForeignKey(entity = ResumeVersionEntity::class, parentColumns = ["ownerUid", "resumeId", "versionId"],
            childColumns = ["ownerUid", "plannedResumeId", "plannedVersionId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = ResumeVersionEntity::class, parentColumns = ["ownerUid", "resumeId", "versionId"],
            childColumns = ["ownerUid", "submittedResumeId", "submittedVersionId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index(value = ["ownerUid", "archivedAt", "modifiedAt"]), Index(value = ["ownerUid", "plannedResumeId", "plannedVersionId"]),
        Index(value = ["ownerUid", "submittedResumeId", "submittedVersionId"])],
)
internal data class JobApplication(
    val ownerUid: String, val applicationId: String, @Embedded val fields: JobFields,
    val status: String, val appliedDate: String?, val plannedResumeId: String?, val plannedVersionId: String?,
    val submittedResumeId: String?, val submittedVersionId: String?, val submissionRecordedAt: Long?,
    val createdAt: Long, val modifiedAt: Long, val archivedAt: Long? = null,
) {
    val planned get() = plannedResumeId?.let { VersionRef(it, checkNotNull(plannedVersionId)) }
    val submitted get() = submittedResumeId?.let { VersionRef(it, checkNotNull(submittedVersionId)) }
}

@Entity(tableName = HISTORY, foreignKeys = [
    ForeignKey(entity = JobApplication::class, parentColumns = ["ownerUid", "applicationId"], childColumns = ["ownerUid", "applicationId"], onDelete = ForeignKey.CASCADE),
], indices = [Index(value = ["ownerUid", "applicationId", "eventId"])])
internal data class JobStatusEvent(
    val ownerUid: String, val applicationId: String, val status: String, val changedAt: Long,
    @PrimaryKey(autoGenerate = true) val eventId: Long = 0,
)

internal data class JobRow(
    @Embedded val job: JobApplication,
    val resumeName: String?, val submittedNumber: Int?, val latestNumber: Int?,
) {
    val newer get() = submittedNumber != null && latestNumber != null && latestNumber > submittedNumber
}

internal data class JobResumeOption(val resumeId: String, val versionId: String, val name: String, val number: Int)

@Dao
internal abstract class JobDao {
    @Query("""
        SELECT a.*, r.name AS resumeName, v.number AS submittedNumber,
            (SELECT MAX(n.number) FROM resume_versions n WHERE n.ownerUid=a.ownerUid
                AND n.resumeId=a.submittedResumeId) AS latestNumber
        FROM job_applications a
        LEFT JOIN resumes r ON r.ownerUid=a.ownerUid AND r.resumeId=a.submittedResumeId
        LEFT JOIN resume_versions v ON v.ownerUid=a.ownerUid AND v.resumeId=a.submittedResumeId
            AND v.versionId=a.submittedVersionId
        WHERE a.ownerUid=:owner ORDER BY a.modifiedAt DESC, a.applicationId
    """)
    abstract fun observe(owner: String): Flow<List<JobRow>>

    @Query("SELECT * FROM application_status_history WHERE ownerUid=:owner AND applicationId=:id ORDER BY eventId DESC")
    abstract fun history(owner: String, id: String): Flow<List<JobStatusEvent>>

    @Query("""
        SELECT r.resumeId, v.versionId, r.name, v.number FROM resumes r JOIN resume_versions v
        ON v.ownerUid=r.ownerUid AND v.resumeId=r.resumeId WHERE r.ownerUid=:owner
        ORDER BY r.name, r.resumeId, v.number DESC
    """)
    abstract fun options(owner: String): Flow<List<JobResumeOption>>

    @Query("SELECT * FROM job_applications WHERE ownerUid=:owner AND applicationId=:id")
    abstract suspend fun get(owner: String, id: String): JobApplication?

    @Insert protected abstract suspend fun insert(app: JobApplication)
    @Insert protected abstract suspend fun event(event: JobStatusEvent)
    @Update protected abstract suspend fun update(app: JobApplication): Int

    @Transaction
    open suspend fun create(app: JobApplication, active: () -> Boolean) {
        if (!active()) throw kotlinx.coroutines.CancellationException()
        insert(app)
        event(JobStatusEvent(app.ownerUid, app.applicationId, app.status, app.createdAt))
    }

    @Transaction
    open suspend fun change(owner: String, id: String, active: () -> Boolean, transform: (JobApplication) -> JobApplication) {
        val old = checkNotNull(get(owner, id))
        if (!active()) throw kotlinx.coroutines.CancellationException()
        val next = transform(old)
        check(old.ownerUid == next.ownerUid && old.applicationId == next.applicationId)
        check(update(next) == 1)
        if (old.status != next.status) event(JobStatusEvent(owner, id, next.status, next.modifiedAt))
    }
}

internal fun installJobGuards(db: SupportSQLiteDatabase) {
    for (action in listOf("INSERT", "UPDATE")) {
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS job_reference_${action.lowercase()} BEFORE $action ON $TABLE
            WHEN (NEW.plannedResumeId IS NULL) != (NEW.plannedVersionId IS NULL)
                OR (NEW.submittedResumeId IS NULL) != (NEW.submittedVersionId IS NULL)
                OR (NEW.submissionRecordedAt IS NULL AND (NEW.submittedResumeId IS NOT NULL OR NEW.appliedDate IS NOT NULL))
                OR (NEW.submissionRecordedAt IS NOT NULL AND NEW.plannedResumeId IS NOT NULL)
            BEGIN SELECT RAISE(ABORT, 'Invalid application reference'); END
        """.trimIndent())
    }
    db.execSQL("""
        CREATE TRIGGER IF NOT EXISTS job_submission_immutable BEFORE UPDATE ON $TABLE
        WHEN OLD.submissionRecordedAt IS NOT NULL AND (
            NEW.submissionRecordedAt IS NOT OLD.submissionRecordedAt OR
            NEW.submittedResumeId IS NOT OLD.submittedResumeId OR NEW.submittedVersionId IS NOT OLD.submittedVersionId)
        BEGIN SELECT RAISE(ABORT, 'Confirmed submission is immutable'); END
    """.trimIndent())
}

internal val JobMigration2To3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE job_applications (
            ownerUid TEXT NOT NULL, applicationId TEXT NOT NULL, company TEXT NOT NULL, title TEXT NOT NULL,
            location TEXT, postingUrl TEXT, description TEXT, notes TEXT, status TEXT NOT NULL, appliedDate TEXT,
            plannedResumeId TEXT, plannedVersionId TEXT, submittedResumeId TEXT, submittedVersionId TEXT,
            submissionRecordedAt INTEGER, createdAt INTEGER NOT NULL, modifiedAt INTEGER NOT NULL, archivedAt INTEGER,
            PRIMARY KEY(ownerUid, applicationId),
            FOREIGN KEY(ownerUid, plannedResumeId, plannedVersionId) REFERENCES resume_versions(ownerUid, resumeId, versionId) ON DELETE RESTRICT,
            FOREIGN KEY(ownerUid, submittedResumeId, submittedVersionId) REFERENCES resume_versions(ownerUid, resumeId, versionId) ON DELETE RESTRICT)
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE application_status_history (
            ownerUid TEXT NOT NULL, applicationId TEXT NOT NULL, status TEXT NOT NULL, changedAt INTEGER NOT NULL,
            eventId INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            FOREIGN KEY(ownerUid, applicationId) REFERENCES job_applications(ownerUid, applicationId) ON DELETE CASCADE)
        """.trimIndent())
        db.execSQL("CREATE INDEX index_job_applications_ownerUid_archivedAt_modifiedAt ON job_applications(ownerUid, archivedAt, modifiedAt)")
        db.execSQL("CREATE INDEX index_job_applications_ownerUid_plannedResumeId_plannedVersionId ON job_applications(ownerUid, plannedResumeId, plannedVersionId)")
        db.execSQL("CREATE INDEX index_job_applications_ownerUid_submittedResumeId_submittedVersionId ON job_applications(ownerUid, submittedResumeId, submittedVersionId)")
        db.execSQL("CREATE INDEX index_application_status_history_ownerUid_applicationId_eventId ON application_status_history(ownerUid, applicationId, eventId)")
        installJobGuards(db)
    }
}
