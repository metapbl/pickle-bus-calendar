package io.github.metapbl.shiftwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.Instant
import java.time.ZoneId

/**
 * 날짜가 바뀌는 순간(자정 00:00, 보조 00:01)에 위젯을 다시 그리도록 알람을 건다.
 *
 * 위젯의 기본 갱신(`updatePeriodMillis` 30분)만으로는 자정을 넘길 때 화면이 최대 30분 늦게
 * 바뀐다. 그래서 자정 직후 두 번(00:00:05, 00:01:15) 알람을 걸어 그날 첫 행이 곧바로
 * '오늘'로 바뀌게 한다. 두 번째 알람은 기기가 잠들어 첫 알람이 늦게 처리된 경우를 덮는다.
 *
 * - `setAndAllowWhileIdle`(RTC)을 써서 정확한 알람 전용 권한(`SCHEDULE_EXACT_ALARM`) 없이
 *   잠들어 있는 기기에서도 동작하게 한다. 대신 초 단위 정밀도는 보장되지 않는다.
 * - 알람이 오면 [ShiftWidgetProvider]가 위젯을 갱신하고 다음 날 자정 알람을 다시 건다.
 * - 재부팅하거나 시각·시간대가 바뀌어도 다시 걸어 두도록 [ShiftWidgetProvider]에서 부른다.
 */
object MidnightScheduler {

    const val ACTION_MIDNIGHT = "io.github.metapbl.shiftwidget.ACTION_MIDNIGHT"

    /** 자정(00:00)으로부터의 오프셋(ms) — 00:00:05, 00:01:15. */
    private val OFFSETS_MS = longArrayOf(5_000L, 75_000L)

    /** 알람마다 다른 PendingIntent 요청 코드. */
    private val REQUEST_CODES = intArrayOf(200, 201)

    /** 자정 알람 두 개를 (다시) 건다. 이미 걸려 있으면 같은 PendingIntent를 덮어쓴다. */
    fun schedule(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val now = System.currentTimeMillis()
        for (i in OFFSETS_MS.indices) {
            val triggerAt = nextTriggerAt(now, OFFSETS_MS[i])
            try {
                // 정확한 알람 권한 없이 잠든 기기에서도 깨우는 알람.
                manager.setAndAllowWhileIdle(AlarmManager.RTC, triggerAt, pendingIntent(context, i))
            } catch (e: Exception) {
                // 알람을 걸지 못해도 위젯 자체는 30분 주기로 계속 갱신된다.
            }
        }
    }

    /** 걸어 둔 자정 알람을 모두 취소한다(마지막 위젯이 사라졌을 때). */
    fun cancel(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        for (i in OFFSETS_MS.indices) {
            manager.cancel(pendingIntent(context, i))
        }
    }

    /** [now] 이후에 오는 가장 가까운 (자정 + [offsetMs]) 시각. */
    internal fun nextTriggerAt(
        now: Long,
        offsetMs: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long {
        var target = Instant.ofEpochMilli(now)
            .atZone(zone)
            .toLocalDate()
            .atStartOfDay(zone)
            .plusNanos(offsetMs * 1_000_000L)
        while (target.toInstant().toEpochMilli() <= now) {
            target = target.plusDays(1)
        }
        return target.toInstant().toEpochMilli()
    }

    private fun pendingIntent(context: Context, index: Int): PendingIntent {
        val intent = Intent(context, ShiftWidgetProvider::class.java).setAction(ACTION_MIDNIGHT)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODES[index],
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
