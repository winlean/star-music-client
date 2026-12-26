package com.zxhhyj.music.ui.format

/** 毫秒进度统一显示为分钟与两位秒数。 / Formats millisecond progress as minutes and two-digit seconds. */
fun Int.toTimeString(): String = toLong().toTimeString()

/** 未知负时长按零显示，长音频不截断分钟。 / Clamps unknown negative durations to zero without truncating long audio minutes. */
fun Long.toTimeString(): String {
    val seconds = coerceAtLeast(0L) / 1000L
    return "${seconds / 60L}:${(seconds % 60L).toString().padStart(2, '0')}"
}

private fun pad2(value: Int): String = if (value < 10) "0$value" else value.toString()

/**
 * 把 Unix 毫秒时间戳格式化为 `yyyy-MM-dd HH:mm:ss`（UTC）。
 *
 * 迁移说明：原实现用 `java.text.SimpleDateFormat`（仅 JVM 可用，且依赖默认时区）。
 * KMP 下改为纯 Kotlin 公历换算，避免引入平台时间 API；展示为 UTC 时间。
 */
fun timestampToString(timestamp: Long): String {
    val totalSeconds = timestamp / 1000
    val days = floorDiv(totalSeconds, 86_400L)
    var secondsOfDay = floorMod(totalSeconds, 86_400L)
    val hour = (secondsOfDay / 3600).toInt()
    secondsOfDay %= 3600
    val minute = (secondsOfDay / 60).toInt()
    val second = (secondsOfDay % 60).toInt()

    // 公元 1970-01-01 起的天数 → 公历年月日（Howard Hinnant civil_from_days 算法）
    var z = days + 719_468L
    val era = (if (z >= 0) z else z - 146_096L) / 146_097L
    val doe = z - era * 146_097L
    val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
    val y = yoe + era * 400
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = if (mp < 10) mp + 3 else mp - 9
    val year = if (m <= 2) y + 1 else y

    return "${year}-${pad2(m.toInt())}-${pad2(d.toInt())} ${pad2(hour)}:${pad2(minute)}:${pad2(second)}"
}

private fun floorDiv(x: Long, y: Long): Long {
    require(y != 0L)
    var q = x / y
    if (x % y != 0L && (x xor y) < 0) q--
    return q
}

private fun floorMod(x: Long, y: Long): Long {
    require(y != 0L)
    return x - floorDiv(x, y) * y
}
