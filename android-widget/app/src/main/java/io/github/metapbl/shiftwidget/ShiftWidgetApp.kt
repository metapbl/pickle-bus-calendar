package io.github.metapbl.shiftwidget

import android.app.Application

/**
 * 앱이 새로 켜질 때마다 위젯을 한 번 그린다 (v1.3.3).
 *
 * 앱이 꺼져 있을 때 캘린더가 바뀌면 [RefreshWorker] 가 앱을 깨우지만, WorkManager 가 켜지면서
 * 예약을 다시 걸다가 그 작업을 취소한다. 그러면 다음 15분 주기까지 옛 일정이 남으므로 여기서 그린다.
 */
class ShiftWidgetApp : Application() {
    override fun onCreate() {
        super.onCreate()
        WidgetUpdater.updateAll(this)
    }
}
