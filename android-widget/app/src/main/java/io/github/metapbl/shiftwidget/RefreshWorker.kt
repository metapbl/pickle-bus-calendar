package io.github.metapbl.shiftwidget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.provider.CalendarContract
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.time.Duration

/**
 * 위젯 자동 새로고침 작업 (v1.2.5) — MyWeather·MyTicker 와 같은 WorkManager 방식.
 *
 * - **15분마다**([PERIODIC]) 다시 그린다. 예약은 재부팅 뒤에도 남는다.
 *   기기 안의 캘린더만 읽으므로 두 앱과 달리 네트워크 조건은 걸지 않는다(오프라인에서도 돈다).
 * - **캘린더가 바뀌면**([CALENDAR]) 곧바로 다시 그린다. 감시는 한 번 울리면 끝나므로 돌 때마다 다시 건다.
 *
 * 앱이 꺼지며 예약이 사라지는 경우는 `updatePeriodMillis`(30분)가 앱을 깨워 [schedule] 로 되살린다.
 */
class RefreshWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    override fun doWork(): Result {
        val context = applicationContext
        if (!hasWidget(context)) {
            cancel(context)
            return Result.success()
        }
        if (CALENDAR in tags) {
            // 자기 자신이 아직 실행 중이라 KEEP 은 무시되고 REPLACE 는 자신을 취소한다 → 뒤에 이어 붙인다.
            WorkManager.getInstance(context)
                .enqueueUniqueWork(CALENDAR, ExistingWorkPolicy.APPEND_OR_REPLACE, calendarRequest())
                .result.get()
        }
        WidgetUpdater.updateAll(context)
        return Result.success()
    }

    companion object {
        private const val PERIODIC = "refresh"
        private const val CALENDAR = "calendar-changed"

        /** 두 작업을 건다. 이미 걸려 있으면 그대로 두므로 위젯을 그릴 때마다 불러도 된다. */
        fun schedule(context: Context) {
            if (!hasWidget(context)) return
            val manager = WorkManager.getInstance(context)
            manager.enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<RefreshWorker>(Duration.ofMinutes(15)).build()
            )
            manager.enqueueUniqueWork(CALENDAR, ExistingWorkPolicy.KEEP, calendarRequest())
        }

        fun cancel(context: Context) {
            val manager = WorkManager.getInstance(context)
            manager.cancelUniqueWork(PERIODIC)
            manager.cancelUniqueWork(CALENDAR)
        }

        /** 동기화는 일정을 여러 번 나눠 쓰므로, 변경이 3초 잠잠해지면(늦어도 30초 안에) 한 번만 돈다. */
        private fun calendarRequest(): OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<RefreshWorker>()
                .addTag(CALENDAR)
                .setConstraints(
                    Constraints.Builder()
                        .addContentUriTrigger(CalendarContract.CONTENT_URI, true)
                        .setTriggerContentUpdateDelay(Duration.ofSeconds(3))
                        .setTriggerContentMaxDelay(Duration.ofSeconds(30))
                        .build()
                )
                .build()

        private fun hasWidget(context: Context): Boolean =
            AppWidgetManager.getInstance(context)
                .getAppWidgetIds(ComponentName(context, ShiftWidgetProvider::class.java))
                .isNotEmpty()
    }
}
