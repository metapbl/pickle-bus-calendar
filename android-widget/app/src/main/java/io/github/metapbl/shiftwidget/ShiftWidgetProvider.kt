package io.github.metapbl.shiftwidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent

class ShiftWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            try {
                appWidgetManager.updateAppWidget(id, WidgetUpdater.build(context, id))
            } catch (e: Exception) {
                // 한 장이 실패해도 나머지 위젯은 갱신한다.
            }
        }
        // 자정 알람은 위젯이 하나라도 있을 때만 의미가 있다.
        MidnightScheduler.schedule(context)
    }

    /** 첫 위젯이 홈 화면에 놓일 때 — 자정 알람을 건다. */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        MidnightScheduler.schedule(context)
    }

    /** 마지막 위젯이 홈 화면에서 사라질 때 — 자정 알람을 걷어 낸다. */
    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        MidnightScheduler.cancel(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            // `↻` — 아이콘을 회전시킨 뒤 실제 데이터로 다시 그린다.
            ACTION_REFRESH -> refreshWithSpin(context)
            // 자정 00:00:05 / 00:01:15 — 그린 뒤 다음 날 자정 알람을 다시 건다.
            MidnightScheduler.ACTION_MIDNIGHT -> {
                WidgetUpdater.updateAll(context)
                MidnightScheduler.schedule(context)
            }
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_PROVIDER_CHANGED -> {
                WidgetUpdater.updateAll(context)
                // 시각·날짜·시간대가 바뀌면 다음 자정 알람도 다시 계산해 건다.
                MidnightScheduler.schedule(context)
            }
            Intent.ACTION_BOOT_COMPLETED -> {
                WidgetUpdater.updateAll(context)
                MidnightScheduler.schedule(context)
            }
            else -> Unit
        }
    }

    /**
     * `↻` 를 누르면 ① 바로 회전 아이콘으로 바꾸고 ② [SPIN_MS] 뒤에 실제 데이터·시각으로 다시 그려
     * 정지 아이콘으로 되돌린다. `goAsync()` 로 브로드캐스트 수명을 늘려 두 번째 그리기를 마저 끝낸다.
     */
    private fun refreshWithSpin(context: Context) {
        val pending = goAsync()
        val app = context.applicationContext
        WidgetUpdater.updateAll(app, spinning = true)
        Thread {
            try {
                Thread.sleep(SPIN_MS)
                WidgetUpdater.updateAll(app, spinning = false)
                MidnightScheduler.schedule(app)
            } catch (e: Exception) {
                // 회전 그림이 남지 않도록 한 번 더 정지 상태로 그린다.
                try {
                    WidgetUpdater.updateAll(app, spinning = false)
                } catch (ignored: Exception) {
                }
            } finally {
                pending?.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_REFRESH = "io.github.metapbl.shiftwidget.ACTION_REFRESH"

        /** 회전 아이콘을 보여 주는 시간(ms). */
        private const val SPIN_MS = 650L
    }
}
