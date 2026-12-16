package com.sangeeta.careersync.app.data.application

import java.net.URI
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

internal data class JobCounts(val total: Int, val inProgress: Int, val newer: Int)
private val inProgressStatuses = setOf(JobStatus.Applied.code, JobStatus.Assessment.code,
    JobStatus.Interviewing.code, JobStatus.Offer.code)
internal fun List<JobRow>.dashboard() = JobCounts(
    count { it.job.archivedAt == null },
    count { it.job.archivedAt == null && it.job.status in inProgressStatuses },
    count { it.job.archivedAt == null && it.job.submissionRecordedAt != null && it.newer },
)

internal data class Submission(val version: VersionRef?, val date: String?)

internal fun List<JobRow>.matching(search: String, status: JobStatus?, archived: Boolean): List<JobRow> =
    filter { (app) ->
        val query = search.trim()
        (app.archivedAt != null) == archived && (status == null || status.code == app.status) &&
            (app.fields.company.contains(query, ignoreCase = true) || app.fields.title.contains(query, ignoreCase = true))
    }

internal class JobRepository @Inject constructor(private val dao: JobDao) {
    fun observe(owner: String) = dao.observe(owner)
    fun history(owner: String, id: String) = dao.history(owner, id)
    fun options(owner: String) = dao.options(owner)

    suspend fun create(owner: String, id: String, fields: JobFields, status: JobStatus, planned: VersionRef?,
        submission: Submission?, active: () -> Boolean) {
        require(UUID.fromString(id).toString() == id)
        require((status == JobStatus.Saved) == (submission == null))
        require(submission == null || planned == null)
        val time = System.currentTimeMillis()
        if (!active()) throw CancellationException()
        dao.create(JobApplication(owner, id, validate(fields), status.code, date(submission?.date),
            planned?.resumeId, planned?.versionId, submission?.version?.resumeId, submission?.version?.versionId,
            time.takeIf { submission != null }, time, time), active)
    }

    suspend fun edit(owner: String, id: String, fields: JobFields, planned: VersionRef?, appliedDate: String?,
        active: () -> Boolean) {
        dao.change(owner, id, active) { app ->
            app.copy(fields = validate(fields), modifiedAt = now(app),
                appliedDate = if (app.submissionRecordedAt != null) date(appliedDate) else null,
                plannedResumeId = planned?.resumeId.takeIf { app.submissionRecordedAt == null },
                plannedVersionId = planned?.versionId.takeIf { app.submissionRecordedAt == null })
        }
    }

    suspend fun status(owner: String, id: String, status: JobStatus, submission: Submission?, active: () -> Boolean) {
        dao.change(owner, id, active) { app ->
            if (app.submissionRecordedAt == null && status != JobStatus.Saved) {
                val confirmed = requireNotNull(submission)
                app.copy(status = status.code, appliedDate = date(confirmed.date), modifiedAt = now(app),
                    plannedResumeId = null, plannedVersionId = null, submittedResumeId = confirmed.version?.resumeId,
                    submittedVersionId = confirmed.version?.versionId, submissionRecordedAt = System.currentTimeMillis())
            } else app.copy(status = status.code, modifiedAt = now(app))
        }
    }

    suspend fun archive(owner: String, id: String, archived: Boolean, active: () -> Boolean) {
        dao.change(owner, id, active) { app ->
            app.copy(archivedAt = now(app).takeIf { archived }, modifiedAt = now(app))
        }
    }

    private fun now(app: JobApplication) = maxOf(app.modifiedAt, System.currentTimeMillis())

    private fun validate(fields: JobFields): JobFields {
        fun required(value: String) = value.trim().also { require(it.isNotBlank() && it.length <= 120) }
        fun optional(value: String?, limit: Int) = value?.trim()?.takeIf(String::isNotBlank)
            ?.also { require(it.length <= limit) }
        val url = optional(fields.postingUrl, 2048)
        require(url == null || validPostingUrl(url))
        return JobFields(required(fields.company), required(fields.title), optional(fields.location, 120), url,
            optional(fields.description, 20_000), optional(fields.notes, 10_000))
    }

    private fun date(value: String?): String? {
        val date = value?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { isLenient = false }
        require(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(date))
        require(runCatching { parser.parse(date) }.getOrNull() != null)
        return date
    }
}

internal fun validPostingUrl(url: String): Boolean = runCatching {
    URI(url).let { it.scheme?.lowercase(Locale.ROOT) in setOf("http", "https") && it.host != null && it.userInfo == null }
}.getOrDefault(false)
