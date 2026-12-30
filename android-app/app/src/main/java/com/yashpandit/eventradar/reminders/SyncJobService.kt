package com.yashpandit.eventradar.reminders

import com.yashpandit.eventradar.data.PlannerStore
import java.time.DayOfWeek
import java.time.Duration
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.yashpandit.eventradar.data.RadarRepository
import com.yashpandit.eventradar.widget.DeadlineWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * JobScheduler background sync.
 * - One-shot network-constrained job to flush offline queue even after app close.
 * - Network-constrained refresh for the cache, reminders and widget.
 */
object SyncJobScheduler {
    private const val JOB_FLUSH_QUEUE = 4101
    private const val JOB_REFRESH = 4102
    const val JOB_SUNDAY = 4103
    private const val REFRESH_INTERVAL_MS = 4L * 60 * 60 * 1000

    fun scheduleQueueFlush(context: Context) {
        val js = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        val info = JobInfo.Builder(JOB_FLUSH_QUEUE, ComponentName(context, SyncJobService::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .setBackoffCriteria(60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .build()
        js.schedule(info)
    }

    /** Extra network opportunity after the 9 AM Sunday scout, even if the periodic window drifts. */
    fun scheduleSunday(context: Context, afterRun: Boolean = false) {
        val js = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        if (!afterRun && js.getPendingJob(JOB_SUNDAY) != null) return
        val now = ZonedDateTime.now(ReminderPlan.IST)
        val morning = now.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
            .atTime(10, 0).atZone(ReminderPlan.IST)
        val next = if (morning.isAfter(now)) morning else morning.plusWeeks(1)
        js.schedule(JobInfo.Builder(JOB_SUNDAY, ComponentName(context, SyncJobService::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(Duration.between(now, next).toMillis())
            .setPersisted(true)
            .build())
    }

    fun schedulePeriodicRefresh(context: Context) {
        scheduleSunday(context)
        val js = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        // Replace the old daily job in place without resetting the interval on each launch.
        if (js.getPendingJob(JOB_REFRESH)?.intervalMillis == REFRESH_INTERVAL_MS) return
        val info = JobInfo.Builder(JOB_REFRESH, ComponentName(context, SyncJobService::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .setPeriodic(REFRESH_INTERVAL_MS)
            .build()
        js.schedule(info)
    }
}

class SyncJobService : JobService() {
    private val activeJobs = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val appCtx = applicationContext
        activeJobs[params.jobId] = CoroutineScope(Dispatchers.Main).launch {
            val retry = try {
                withContext(Dispatchers.IO) {
                    val repo = RadarRepository(appCtx)
                    if (!repo.rememberDevice || !repo.hasSession()) return@withContext false
                    val report = repo.flushPendingQueue().getOrNull()
                    val events = repo.fetchEvents()
                    val internships = repo.fetchInternships()
                    val connections = repo.fetchConnections()
                    val run = if (events.isSuccess && internships.isSuccess) repo.fetchLatestScoutRun() else null
                    if (run != null && repo.hasSession()) PlannerStore(appCtx).synced(run.getOrNull())
                    ReminderScheduler.refresh(appCtx, repo)
                    DeadlineWidgetProvider.updateAll(appCtx)
                    repo.hasSession() && (report == null || report.remaining > 0 ||
                        events.isFailure || internships.isFailure || connections.isFailure || run?.isFailure == true)
                }
            } catch (_: Exception) {
                true
            }
            if (isActive) {
                activeJobs.remove(params.jobId)
                jobFinished(params, retry)
                if (!retry && params.jobId == SyncJobScheduler.JOB_SUNDAY && RadarRepository(appCtx).hasSession()) {
                    SyncJobScheduler.scheduleSunday(appCtx, afterRun = true)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        activeJobs.remove(params.jobId)?.cancel()
        return true
    }
}
