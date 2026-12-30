package io.github.metapbl.shiftwidget

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DatePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * 위젯 설정 화면 — 읽을 캘린더 선택, 입사일 설정, 연차 요약, 위젯 새로고침.
 *
 * v1.2.2 — 읽을 캘린더가 **하나뿐**이면 체크박스 대신 `✓ 캘린더 연결됨 · 근무·메모를 읽는 중` 상태 줄만 보여 주고
 * 그 캘린더를 자동으로 저장한다(손가락으로 잘못 풀어 근무·메모가 사라지는 일을 없앨다).
 * 둘 이상이면 지금처럼 체크박스로 고른다.
 */
class MainActivity : Activity() {

    private val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy.MM.dd")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 상태바·내비게이션바 색도 라이트/다크 값(@color/bg)을 따른다(v1.1.1).
        window.statusBarColor = getColor(R.color.bg)
        window.navigationBarColor = getColor(R.color.bg)
        setContentView(R.layout.activity_main)

        findViewById<Button>(R.id.btnHire).setOnClickListener { pickHireDate() }
        findViewById<Button>(R.id.btnRefresh).setOnClickListener {
            // 위젯의 `↻` 와 같게, 누르면 회전 아이콘을 650ms 보여 주고 실제 데이터로 다시 그린다.
            // (v1.1.4: 끝나는 그리기에서 resetScroll = true — 목록이 0번(오늘)에서 새로 시작한다.)
            WidgetUpdater.updateAll(this, spinning = true)
            Toast.makeText(this, R.string.refreshed, Toast.LENGTH_SHORT).show()
            render()
            android.os.Handler(mainLooper).postDelayed(
                { WidgetUpdater.updateAll(applicationContext, spinning = false, resetScroll = true) },
                REFRESH_SPIN_MS
            )
        }
        findViewById<Button>(R.id.btnPermission).setOnClickListener {
            requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), REQUEST_CALENDAR)
        }

        findViewById<Button>(R.id.btnBattery).setOnClickListener { askBatteryExemption() }

        findViewById<RadioGroup>(R.id.leaveBasis).setOnCheckedChangeListener { _, id ->
            val basis = if (id == R.id.basisJan1) LeaveBasis.JAN1 else LeaveBasis.HIRE
            if (basis != ShiftConfig.leaveBasis(this)) {
                ShiftConfig.setLeaveBasis(this, basis)
                render()
                WidgetUpdater.updateAll(this)
            }
        }

        findViewById<SeekBar>(R.id.transparencyBar).setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, step: Int, fromUser: Boolean) {
                if (!fromUser) return
                ShiftConfig.setTransparency(this@MainActivity, step * 10)
                renderTransparency()
                WidgetUpdater.updateAll(this@MainActivity)
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })

        // 위젯이 이미 있다면 자정 갱신 알람이 걸려 있도록 앱을 열 때마다 확인한다.
        MidnightScheduler.schedule(this)
        RefreshWorker.schedule(this)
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
        renderTransparency()
        renderBattery()
    }

    /** 위젯 배경 투명도(v1.2.6) — 막대 한 칸이 10% 다. */
    private fun renderTransparency() {
        val percent = ShiftConfig.transparency(this)
        findViewById<TextView>(R.id.transparencyValue).text = getString(R.string.transparency_value, percent)
        findViewById<SeekBar>(R.id.transparencyBar).progress = percent / 10
    }

    /** 절전 예외 상태(v1.2.5) — 허용 창에서 돌아오면 [onResume] 이 다시 읽는다. */
    private fun renderBattery() {
        val exempt = getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(packageName)
        findViewById<TextView>(R.id.batteryState)
            .setText(if (exempt) R.string.battery_ok else R.string.battery_needed)
        findViewById<Button>(R.id.btnBattery).visibility = if (exempt) View.GONE else View.VISIBLE
    }

    @SuppressLint("BatteryLife") // 스토어에 올리지 않고 직접 설치하는 앱이다.
    private fun askBatteryExemption() {
        startActivity(
            Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            )
        )
    }

    private fun renderCalendars(hasPermission: Boolean) {
        val list = findViewById<LinearLayout>(R.id.calendarList)
        list.removeAllViews()
        // v1.2.2 — 고를 것이 없을 때는 "골라 주세요" 안내를 감춘다(연결 상태 줄이 그 자리를 대신한다).
        val hint = findViewById<TextView>(R.id.calendarHint)
        hint.visibility = View.VISIBLE

        if (!hasPermission) {
            list.addView(infoText(getString(R.string.need_permission)))
            return
        }
        val calendars = CalendarRepo.visibleCalendars(this)
        if (calendars.isEmpty()) {
            list.addView(infoText(getString(R.string.no_calendar)))
            return
        }

        // v1.2.2 — 읽을 캘린더가 **하나뿐**이면 체크박스를 두지 않는다.
        // 체크박스를 손가락으로 잘못 풀면 위젯에서 근무·메모가 통째로 사라지므로, 그 하나를 스스로 저장하고
        // 연결 상태만 안내한다. 둘 이상 조회되면 지금처럼 체크박스로 골라 켜고 끌 수 있게 둔다.
        if (calendars.size == 1) {
            renderSingleCalendar(calendars.first(), hint)
            return
        }

        val selected = CalendarRepo.selectedCalendarIds(this).toMutableSet()
        // 목록에 없는 캘린더의 id 가 저장값에 남아 있으면 지금 목록 기준으로 정리한다.
        if (ShiftConfig.calendarIds(this) != selected) {
            ShiftConfig.setCalendarIds(this, selected)
        }

        for (cal in calendars) {
            val box = CheckBox(this)
            // v1.0.6 1안 — 구글 기본 / 삼성 공휴일 계정을 한글 이름으로 보여 준다.
            box.text = CalendarRepo.label(this, cal)
            box.setTextColor(getColor(R.color.text))
            box.textSize = 13f
            box.isChecked = selected.contains(cal.id)
            box.buttonTintList = ColorStateList.valueOf(getColor(R.color.accent))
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

    /**
     * 읽을 캘린더가 **하나뿐**일 때의 설정 화면 (v1.2.2).
     *
     * 체크박스를 두지 않고 그 하나를 [ShiftConfig] 에 **자동으로 저장**한 뒤, 읽고 있다는 사실만 알려 준다.
     * 저장값이 비었거나 다른 캘린더를 가리키고 있으면 이 캘린더 하나로 바로잡고 위젯을 다시 그린다
     * (예전에 체크를 풀어 둔 기기도 이 화면을 열면 그 캘린더로 다시 연결된다).
     */
    private fun renderSingleCalendar(cal: CalendarRepo.CalendarInfo, hint: TextView) {
        val only = setOf(cal.id)
        if (ShiftConfig.calendarIds(this) != only) {
            ShiftConfig.setCalendarIds(this, only)
            WidgetUpdater.updateAll(this)
            renderLeave(CalendarRepo.hasPermission(this))
        }
        hint.visibility = View.GONE
        findViewById<LinearLayout>(R.id.calendarList).addView(
            TextView(this).apply {
                text = getString(R.string.calendar_connected_single)
                setTextColor(getColor(R.color.accent))
                textSize = 13f
                setPadding(0, dp(6f), 0, dp(2f))
            }
        )
        findViewById<LinearLayout>(R.id.calendarList).addView(
            infoText(CalendarRepo.label(this, cal))
        )
    }

    private fun renderHire() {
        val hire = ShiftConfig.hireDate(this)
        findViewById<TextView>(R.id.hireValue).text =
            if (hire == null) getString(R.string.hire_unset) else hire.format(dateFormat)
        findViewById<RadioGroup>(R.id.leaveBasis).check(
            if (ShiftConfig.leaveBasis(this) == LeaveBasis.JAN1) R.id.basisJan1 else R.id.basisHire
        )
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
        // v1.0.6: 입사일 카드와 합치면서 한 줄 요약으로 — `2026.01.01 ~ 2026.12.31 · 총 15일 중 6일 사용 · 잔여 9일`
        view.text = getString(
            R.string.leave_summary_one_line,
            summary.periodStart.format(dateFormat),
            summary.periodEnd.format(dateFormat),
            summary.total,
            summary.used,
            summary.remaining
        )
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
        setTextColor(getColor(R.color.muted))
        textSize = 12f
        setPadding(0, dp(6f), 0, dp(6f))
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_CALENDAR = 1001
        private const val REFRESH_SPIN_MS = 650L
    }
}
