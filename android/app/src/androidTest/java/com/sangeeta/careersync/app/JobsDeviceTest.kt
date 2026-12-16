package com.sangeeta.careersync.app

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sangeeta.careersync.app.data.application.*
import com.sangeeta.careersync.app.data.resume.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JobsDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun v2MigrationPreservesNotesAndExactVersionAndBlocksCrossAccountAndRewrites() = runBlocking {
        val uuid = UUID.randomUUID().toString()
        val dbName = "jobs-$uuid.db"
        val work = context.cacheDir.resolve("jobs-$uuid").apply { mkdir() }
        val owner = "synthetic-a"
        val resume = UUID.randomUUID().toString()
        val version = UUID.randomUUID().toString()
        val ref = VersionRef(resume, version)
        val fixture = File(work, "fixture.pdf").apply { buildPdf(this, 1) }.readBytes()
        val storage = ResumeStorage(work.resolve("private"))
        val relative = storage.path(owner, resume, version)
        storage.file(relative).writeBytes(fixture)
        try {
            val path = context.getDatabasePath(dbName)
            path.parentFile?.mkdirs()
            SQLiteDatabase.openOrCreateDatabase(path, null).use { prior ->
                val schema = instrumentation.context.assets
                    .open("com.sangeeta.careersync.app.data.resume.ResumeDatabase/2.json")
                    .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
                val entities = schema.getJSONArray("entities")
                repeat(entities.length()) { i ->
                    val entity = entities.getJSONObject(i)
                    val table = entity.getString("tableName")
                    prior.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                    val indices = entity.getJSONArray("indices")
                    repeat(indices.length()) { j ->
                        prior.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                    }
                }
                val setup = schema.getJSONArray("setupQueries")
                repeat(setup.length()) { prior.execSQL(setup.getString(it)) }
                prior.execSQL("INSERT INTO resumes VALUES (?, ?, 'Fixture', NULL, 1, 1)", arrayOf(owner, resume))
                prior.execSQL("INSERT INTO resume_versions VALUES (?, ?, ?, 1, ?, 'fixture.pdf', ?, 1, 'V2 notes')",
                    arrayOf<Any>(owner, resume, version, relative, fixture.size))
                prior.version = 2
            }
            val db = Room.databaseBuilder(context, ResumeDatabase::class.java, dbName)
                .addMigrations(ResumeMigration1To2, JobMigration2To3).build()
            try {
                val resumes = LocalResumeRepository(db.resumes(), storage, IsolatedPdfValidator(context))
                val jobs = JobRepository(db.jobs())
                val id = UUID.randomUUID().toString()
                val fields = JobFields("Synthetic company", "Engineer")
                assertEquals("V2 notes", resumes.history(owner, resume).first().single().version.notes)
                jobs.create(owner, id, fields, JobStatus.Saved, ref, null) { true }
                assertEquals(ref, jobs.observe(owner).first().single().job.planned)
                jobs.status(owner, id, JobStatus.Applied, Submission(ref, null)) { true }
                jobs.status(owner, id, JobStatus.Applied, Submission(null, "2026-12-16")) { true }
                jobs.status(owner, id, JobStatus.Saved, null) { true }
                jobs.edit(owner, id, fields.copy(title = "Senior engineer"), null, null) { true }
                val updatedPdf = File(work, "next.pdf").apply { buildPdf(this, 2) }.readBytes()
                resumes.append(owner, resume, pdfSource(updatedPdf), "") { true }
                val row = jobs.observe(owner).first().single()
                assertEquals(ref, row.job.submitted)
                assertNull(row.job.appliedDate)
                assertNull(row.job.planned)
                assertTrue(row.newer)
                assertEquals(listOf(row), listOf(row).matching("SENIOR", JobStatus.Saved, false))
                assertTrue(listOf(row).matching("Synthetic", JobStatus.Applied, false).isEmpty())
                assertEquals(listOf("saved", "applied", "saved"), jobs.history(owner, id).first().map { it.status })
                db.openHelper.writableDatabase.execSQL("""
                    CREATE TRIGGER fail_test_history BEFORE INSERT ON application_status_history
                    WHEN NEW.status='withdrawn' BEGIN SELECT RAISE(ABORT, 'synthetic failure'); END
                """.trimIndent())
                assertTrue(runCatching { jobs.status(owner, id, JobStatus.Withdrawn, null) { true } }.isFailure)
                assertEquals(JobStatus.Saved.code, jobs.observe(owner).first().single().job.status)
                assertEquals(3, jobs.history(owner, id).first().size)
                assertArrayEquals(fixture, resumes.file(owner, resume, row.job.submitted!!.versionId).readBytes())
                assertEquals(JobCounts(1, 0, 1), jobs.observe(owner).first().dashboard())
                jobs.archive(owner, id, true) { true }
                assertEquals(JobCounts(0, 0, 0), jobs.observe(owner).first().dashboard())
                jobs.archive(owner, id, false) { true }
                assertEquals(JobCounts(1, 0, 1), jobs.observe(owner).first().dashboard())
                assertTrue(jobs.observe("synthetic-b").first().isEmpty())
                assertTrue(runCatching {
                    jobs.create("synthetic-b", UUID.randomUUID().toString(), fields, JobStatus.Saved, ref, null) { true }
                }.isFailure)
                assertTrue(runCatching { jobs.archive("synthetic-b", id, true) { true } }.isFailure)
                assertTrue(runCatching { jobs.archive(owner, id, true) { false } }.isFailure)
                assertTrue(runCatching {
                    db.openHelper.writableDatabase.execSQL(
                        "UPDATE job_applications SET submittedResumeId=NULL, submittedVersionId=NULL WHERE applicationId=?", arrayOf(id))
                }.isFailure)
                assertTrue(runCatching {
                    db.openHelper.writableDatabase.execSQL(
                        "UPDATE job_applications SET plannedResumeId=? WHERE applicationId=?", arrayOf(resume, id))
                }.isFailure)
                val unknown = UUID.randomUUID().toString()
                jobs.create(owner, unknown, fields, JobStatus.Applied, null, Submission(null, null)) { true }
                assertTrue(runCatching {
                    jobs.create(owner, unknown, fields, JobStatus.Applied, null, Submission(null, null)) { true }
                }.isFailure)
                assertEquals(1, jobs.history(owner, unknown).first().size)
                assertNull(jobs.observe(owner).first().first { it.job.applicationId == unknown }.job.submitted)
                assertEquals(JobCounts(2, 1, 1), jobs.observe(owner).first().dashboard())
            } finally {
                db.close()
            }
            val reopened = Room.databaseBuilder(context, ResumeDatabase::class.java, dbName)
                .addMigrations(ResumeMigration1To2, JobMigration2To3).build()
            try {
                assertEquals(2, reopened.jobs().observe(owner).first().size)
            } finally {
                reopened.close()
            }
        } finally {
            context.deleteDatabase(dbName)
            work.deleteRecursively()
        }
    }
}
