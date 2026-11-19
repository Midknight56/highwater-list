package com.midknightltd.highwaterlist.data

import com.midknightltd.hybridkit.queue.CloudJob
import com.midknightltd.hybridkit.queue.JobStatus
import com.midknightltd.hybridkit.queue.JobStore
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

@Serializable
internal data class JobRow(
        val id: String, val kind: String, val status: String, val tries: Int, val modelIndex: Int, val quotaHits: Int,
        val nextTryAt: Long, val lastError: String? = null, val payload: String? = null, val payloadRef: String? = null,
        val deviceId: String? = null, val target: String? = null, val createdAt: Long, val updatedAt: Long,
        val leaseUntil: Long, val result: String? = null,
        /** The person pressed Send for this job (kit 882ee5a); kept so an approved job still runs after a restart. */
        val approved: Boolean = false,
        /** R10: held after a lapsed run; kept so the app still shows it after a restart. */
        val uncertain: Boolean = false,
    )

internal fun JobRow.toJob() = CloudJob(id, kind, JobStatus.fromWord(status), tries, modelIndex, quotaHits, nextTryAt, lastError,
    payload, payloadRef, deviceId, target, createdAt, updatedAt, leaseUntil, result, approved = approved, uncertain = uncertain)

internal fun CloudJob.toRow() = JobRow(id, kind, status.word, tries, modelIndex, quotaHits, nextTryAt, lastError, payload, payloadRef,
    deviceId, target, createdAt, updatedAt, leaseUntil, result, approved, uncertain)

class FileJobStore(private val file: File) : JobStore {
    private val lock = Mutex()
    private val jobs = MutableStateFlow(load())

    private fun load(): Map<String, CloudJob> = runCatching {
        StoreJson.decodeFromString(ListSerializer(JobRow.serializer()), file.readText()).associate { r -> r.id to r.toJob() }
    }.getOrDefault(emptyMap())

    private fun write(next: Map<String, CloudJob>) {
        val rows = next.values.map { it.toRow() }
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(StoreJson.encodeToString(ListSerializer(JobRow.serializer()), rows))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
        jobs.value = next
    }

    override suspend fun all(): List<CloudJob> = jobs.value.values.toList()
    override suspend fun put(job: CloudJob) = lock.withLock { write(jobs.value + (job.id to job)) }
    override suspend fun remove(id: String) = lock.withLock { write(jobs.value - id) }
    override suspend fun claim(id: String, deviceId: String, nowMs: Long, leaseMs: Long): CloudJob? = lock.withLock {
        val job = jobs.value[id] ?: return@withLock null
        if (job.status == JobStatus.DONE || (job.status == JobStatus.RUNNING && job.leaseUntil > nowMs)) return@withLock null
        val taken = job.copy(status = JobStatus.RUNNING, leaseUntil = nowMs + leaseMs, updatedAt = nowMs, deviceId = deviceId)
        write(jobs.value + (id to taken))
        taken
    }
    override fun observe(): Flow<List<CloudJob>> = jobs.map { it.values.toList() }

    /** "Delete my data": local/jobs.json (and a half written copy) goes, and nothing is held in memory. */
    override suspend fun clearLocal() = lock.withLock {
        File(file.path + ".tmp").delete()
        if (file.exists()) check(file.delete()) { "could not delete ${file.name}" }
        jobs.value = emptyMap()
    }
}
