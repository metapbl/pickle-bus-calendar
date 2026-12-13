package io.github.metapbl.shiftwidget

import android.Manifest
import android.app.Activity
import android.app.DatePickerDialog
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * 위젯 설정 화면 — 읽을 캘린더 선택, 입사일 설정, 연차 요약, 위젯 새로고침.
 */
class MainActivity : Activity() {

    private val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy.MM.dd")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#0E1012")
        window.navigationBarColor = Color.parseColor("#0E1012")
        setContentView(R.layout.activity_main)

        findViewById<Button>(R.id.btnHire).setOnClickListener { pickHireDate() }
        findViewById<Button>(R.id.btnRefresh).setOnClickListener {
            // 위젯의 `↻` 와 같게, 누르면 회전 아이콘을 650ms 보여 주고 실제 데이터로 다시 그린다.
            WidgetUpdater.updateAll(this, spinning = true)
            Toast.makeText(this, R.string.refreshed, Toast.LENGTH_SHORT).show()
            render()
            android.os.Handler(mainLooper).postDelayed(
                { WidgetUpdater.updateAll(applicationContext, spinning = false) },
                REFRESH_SPIN_MS
            )
        }
        findViewById<Button>(R.id.btnPermission).setOnClickListener {
            requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), REQUEST_CALENDAR)
        }

        // 위젯이 이미 있다면 자정 갱신 알람이 걸려 있도록 앱을 열 때마다 확인한다.
        MidnightScheduler.schedule(this)
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CALENDAR) {
            render()
            WidgetUpdater.updateAll(this)
        }
    }

    private fun render() {
        val hasPermission =
            checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        findViewById<Button>(R.id.btnPermission).visibility =
            if (hasPermission) View.GONE else View.VISIBLE
        renderCalendars(hasPermission)
        renderHire()
        renderLeave(hasPermission)
    }

    private fun renderCalendars(hasPermission: Boolean) {
        val list = findViewById<LinearLayout>(R.id.calendarList)
        list.removeAllViews()

        if (!hasPermission) {
            list.addView(infoText(getString(R.string.need_permission)))
            return
        }
        val calendars = CalendarRepo.visibleCalendars(this)
        if (calendars.isEmpty()) {
            list.addView(infoText(getString(R.string.no_calendar)))
            return
        }

        val selected = CalendarRepo.selectedCalendarIds(this).toMutableSet()
        // 목록에 없는 캘린더의 id 가 저장값에 남아 있으면 지금 목록 기준으로 정리한다.
        if (ShiftConfig.calendarIds(this) != selected) {
            ShiftConfig.setCalendarIds(this, selected)
        }

        for (cal in calendars) {
            val box = CheckBox(this)
            box.text = if (cal.accountName.isEmpty() || cal.accountName == cal.displayName) {
                cal.displayName
            } else {
                "${cal.displayName} · ${cal.accountName}"
            }
            box.setTextColor(Color.parseColor("#E9EEF4"))
            box.textSize = 13f
            box.isChecked = selected.contains(cal.id)
            box.buttonTintList = ColorStateList.valueOf(Color.parseColor("#448AFF"))
            box.setPadding(0, dp(5f), 0, dp(5f))
            box.setOnCheckedChangeListener { _, checked ->
                if (checked) {
                    selected.add(cal.id)
                } else {
                    selected.remove(cal.id)
                }
                ShiftConfig.setCalendarIds(this, selected)
                WidgetUpdater.updateAll(this)
                renderLeave(CalendarRepo.hasPermission(this))
            }
            list.addView(box)
        }

        if (CalendarRepo.isListFiltered(this)) {
            list.addView(infoText(getString(R.string.calendar_filter_hint)))
        }
    }

    private fun renderHire() {
        val hire = ShiftConfig.hireDate(this)
        findViewById<TextView>(R.id.hireValue).text =
            if (hire == null) getString(R.string.hire_unset) else hire.format(dateFormat)
    }

    private fun renderLeave(hasPermission: Boolean) {
        val view = findViewById<TextView>(R.id.leaveSummary)
        val hire = ShiftConfig.hireDate(this)
        if (hire == null) {
            view.text = getString(R.string.leave_no_hire)
            return
        }
        if (!hasPermission) {
            view.text = getString(R.string.leave_no_permission)
            return
        }
        val summary = WidgetUpdater.leaveSummary(this)
        if (summary == null) {
            view.text = getString(R.string.leave_no_hire)
            return
        }
        view.text = buildString {
            append(summary.periodStart.format(dateFormat))
            append(" ~ ")
            append(summary.periodEnd.format(dateFormat))
            append("\n")
            append(getString(R.string.leave_total))
            append(" ")
            append(summary.total)
            append("일 · ")
            append(getString(R.string.leave_used))
            append(" ")
            append(summary.used)
            append("일 · ")
            append(getString(R.string.leave_remaining))
            append(" ")
            append(summary.remaining)
            append("일")
        }
    }

    private fun pickHireDate() {
        val current = ShiftConfig.hireDate(this) ?: LocalDate.now()
        val dialog = DatePickerDialog(
            this,
            { _, year, month, day ->
                ShiftConfig.setHireDate(this, LocalDate.of(year, month + 1, day))
                render()
                WidgetUpdater.updateAll(this)
            },
            current.year,
            current.monthValue - 1,
            current.dayOfMonth
        )
        dialog.setTitle(getString(R.string.hire_date_pick))
        dialog.show()
    }

    private fun infoText(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#8B98A8"))
        textSize = 12f
        setPadding(0, dp(6f), 0, dp(6f))
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_CALENDAR = 1001
        private const val REFRESH_SPIN_MS = 650L
    }
}
