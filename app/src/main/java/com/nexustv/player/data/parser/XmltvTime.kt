package com.nexustv.player.data.parser

import java.time.LocalDateTime
import java.time.ZoneOffset

object XmltvTime {
    /** Parses "20240131183000 +0100" (offset optional, defaults to UTC). Returns epoch millis or null. */
    fun parse(raw: String?): Long? {
        val s = raw?.trim() ?: return null
        if (s.length < 12) return null
        return try {
            val digits = s.takeWhile { it.isDigit() }
            if (digits.length < 12) return null
            val y = digits.substring(0, 4).toInt()
            val mo = digits.substring(4, 6).toInt()
            val d = digits.substring(6, 8).toInt()
            val h = digits.substring(8, 10).toInt()
            val mi = digits.substring(10, 12).toInt()
            val sec = if (digits.length >= 14) digits.substring(12, 14).toInt() else 0
            val rest = s.substring(digits.length).trim()
            var offsetSec = 0
            if (rest.length >= 5 && (rest[0] == '+' || rest[0] == '-')) {
                val sign = if (rest[0] == '-') -1 else 1
                offsetSec = sign * (rest.substring(1, 3).toInt() * 3600 + rest.substring(3, 5).toInt() * 60)
            }
            LocalDateTime.of(y, mo, d, h, mi, sec).toEpochSecond(ZoneOffset.ofTotalSeconds(offsetSec)) * 1000
        } catch (e: Exception) {
            null
        }
    }
}
