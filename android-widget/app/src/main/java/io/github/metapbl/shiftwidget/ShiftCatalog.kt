package io.github.metapbl.shiftwidget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

/**
 * 근무 이름과 색. 달력 일정 제목이 "-오전" 처럼 - 로 시작하면 근무로 읽고,
 * 이름에 맞는 색을 쓴다. 글자색은 미니앱(.bsw)과 같은 규칙으로, 어두운 배경에서는 원색에 흰색을
 * 42% 섞어 밝게, 밝은 배경(라이트 모드)에서는 먹색(#111827)을 45% 섞어 어둡게 만든다(v1.1.1).
 */
object ShiftCatalog {

    private val COLORS = linkedMapOf(
        "오전" to "#4DD0E1",
        "오후" to "#448AFF",
        "시프트" to "#4ADE80",
        "연차휴가" to "#FF6D00",
        "단축휴일" to "#FF4D2E",
        "무급휴일" to "#EF4444",
        "유급휴일" to "#DC2626",
        "주휴일" to "#BE185D",
        "결근" to "#A21CAF",
        "파업" to "#7E22CE",
        "휴무" to "#D84315"
    )

    private val ALIASES = mapOf(
        "연차" to "연차휴가",
        "휴가" to "연차휴가"
    )

    /** 라이트 모드에서 글자색을 섞을 먹색. */
    private val INK = Color.parseColor("#111827")

    fun canonical(name: String): String {
        val n = name.trim()
        return ALIASES[n] ?: n
    }

    fun displayName(name: String): String = name.trim()

    fun rawColor(name: String): String? = COLORS[canonical(name)]

    /** 막대 색 — 두 테마 모두 원색을 그대로 쓴다. */
    fun colorInt(name: String?): Int? {
        if (name == null) return null
        val hex = rawColor(name) ?: return null
        return Color.parseColor(hex)
    }

    /** 기기가 다크 모드인지. */
    fun isNight(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    /**
     * 근무명 글자색 — 다크 모드에서는 원색을 흰색과 42% 섞어 밝게,
     * 라이트 모드에서는 먹색과 45% 섞어 어둡게 한다.
     */
    fun textColor(context: Context, name: String?): Int {
        val c = colorInt(name) ?: return context.getColor(R.color.memo)
        return if (isNight(context)) mix(c, 0xFFFFFF, 0.42f) else mix(c, INK, 0.45f)
    }

    private fun mix(from: Int, to: Int, amount: Float): Int {
        fun channel(a: Int, b: Int): Int = Math.round(a + (b - a) * amount)
        return Color.rgb(
            channel(Color.red(from), Color.red(to)),
            channel(Color.green(from), Color.green(to)),
            channel(Color.blue(from), Color.blue(to))
        )
    }
}
