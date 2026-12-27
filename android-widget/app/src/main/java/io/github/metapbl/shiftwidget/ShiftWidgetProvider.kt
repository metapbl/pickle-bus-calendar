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
        // 목록 데이터를 다시 읽게 하면서 전부 다시 그린다(30분 주기 갱신).
        WidgetUpdater.updateAll(context)
        // 자정 알람은 위젯이 하나라도 있을 때만 의미가 있다.
        MidnightScheduler.schedule(context)
        // 15분·캘린더 변경 작업의 예약이 사라졌으면 여기서 되살린다(v1.2.5).
        RefreshWorker.schedule(context)
    }

    /**
     * 위젯 크기가 바뀌면(2×3 → 2×5 등) 목록 아래 여백을 다시 계산해 그린다(v1.2.1).
     * 카드 높이는 36dp 로 고정이라 어댑터를 새로 만들 필요는 없고, 보이는 행 수만 달라진다.
     */
    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        WidgetUpdater.updateAll(context)
    }

    /** 첫 위젯이 홈 화면에 놓일 때 — 자정 알람을 건다. */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        MidnightScheduler.schedule(context)
    }

    /** 마지막 위젯이 홈 화면에서 사라질 때 — 자정 알람과 자동 새로고침 작업을 걷어 낸다. */
    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        MidnightScheduler.cancel(context)
        RefreshWorker.cancel(context)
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
            Intent.ACTION_PROVIDER_CHANGED,
            // 시스템 라이트/다크 모드가 바뀌면 @color/… (values · values-night) 를 다시 읽어 그린다(v1.1.1).
            Intent.ACTION_CONFIGURATION_CHANGED -> {
                WidgetUpdater.updateAll(context)
                // 시각·날짜·시간대가 바뀌면 다음 자정 알람도 다시 계산해 건다.
                MidnightScheduler.schedule(context)
            }
            Intent.ACTION_BOOT_COMPLETED -> {
                WidgetUpdater.updateAll(context)
                MidnightScheduler.schedule(context)
                RefreshWorker.schedule(context)
            }
            else -> Unit
        }
    }

    /**
     * `↻` 를 누르면 ① 바로 회전 아이콘으로 바꾸고 ② [SPIN_MS] 뒤에 실제 데이터·시각으로 다시 그려
     * 정지 아이콘으로 되돌린다. `goAsync()` 로 브로드캐스트 수명을 늘려 두 번째 그리기를 마저 끝낸다.
     *
     * v1.1.4 — 두 번째 그리기는 `resetScroll = true` 로 부른다. 목록 인텐트의 data URI 에 새 nonce 가 붙어
     * 런처가 기존 어댑터의 스크롤 위치를 물려받지 않고 **0번(오늘)에서 새로** 시작한다.
     * 30분·자정 갱신은 `resetScroll` 없이 그리므로 목록이 다시 만들어지지 않는다(깜빡임 없음).
     */
    private fun refreshWithSpin(context: Context) {
        val pending = goAsync()
        val app = context.applicationContext
        WidgetUpdater.updateAll(app, spinning = true)
        Thread {
            try {
                Thread.sleep(SPIN_MS)
                WidgetUpdater.updateAll(app, spinning = false, resetScroll = true)
                MidnightScheduler.schedule(app)
            } catch (e: Exception) {
                // 회전 그림이 남지 않도록 한 번 더 정지 상태로 그린다.
                try {
                    WidgetUpdater.updateAll(app, spinning = false, resetScroll = true)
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
