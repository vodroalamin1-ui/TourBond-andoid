package com.example.domain

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object MoneyFormatter {

    private val bengaliDigits = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')

    fun toBengaliDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '0'..'9') {
                sb.append(bengaliDigits[ch - '0'])
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun formatBengaliInt(value: Int): String = toBengaliDigits(value.toString())

    /**
     * Formats integer paisa into Bangladeshi Taka (৳) using Indian/Bangladeshi comma grouping
     * (e.g., 1,25,000) and Bengali numerals. Shows 2 decimal digits whenever fractional paisa exist.
     */
    fun formatTaka(paisa: Long, showPlusSign: Boolean = false): String {
        val isNegative = paisa < 0
        val absPaisa = abs(paisa)
        val taka = absPaisa / 100
        val remPaisa = (absPaisa % 100).toInt()

        val groupedTaka = formatSouthAsianGrouping(taka)
        val amountStr = if (remPaisa == 0) {
            groupedTaka
        } else {
            val paisaStr = remPaisa.toString().padStart(2, '0')
            "$groupedTaka.$paisaStr"
        }

        val prefix = when {
            isNegative -> "- ৳ "
            showPlusSign && paisa > 0 -> "+ ৳ "
            else -> "৳ "
        }
        return prefix + toBengaliDigits(amountStr)
    }

    private fun formatSouthAsianGrouping(value: Long): String {
        val raw = value.toString()
        if (raw.length <= 3) return raw
        val lastThree = raw.takeLast(3)
        var rest = raw.dropLast(3)
        val groups = mutableListOf<String>()
        while (rest.length > 2) {
            groups.add(rest.takeLast(2))
            rest = rest.dropLast(2)
        }
        if (rest.isNotEmpty()) {
            groups.add(rest)
        }
        return groups.reversed().joinToString(",") + "," + lastThree
    }

    fun parseTakaInputToPaisa(input: String): Long? {
        val normalized = normalizeBengaliDigitsToAscii(input)
            .replace(",", "")
            .replace("৳", "")
            .trim()
        if (normalized.isEmpty()) return null
        val parts = normalized.split(".")
        if (parts.size > 2) return null
        val takaPart = if (parts[0].isEmpty()) 0L else parts[0].toLongOrNull() ?: return null
        val paisaPart = if (parts.size == 2) {
            val p = parts[1]
            when (p.length) {
                0 -> 0L
                1 -> (p.toLongOrNull() ?: return null) * 10L
                2 -> p.toLongOrNull() ?: return null
                else -> return null
            }
        } else {
            0L
        }
        if (takaPart < 0 || paisaPart < 0) return null
        return takaPart * 100L + paisaPart
    }

    fun normalizeBengaliDigitsToAscii(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val idx = bengaliDigits.indexOf(ch)
            if (idx >= 0) {
                sb.append(('0'.code + idx).toChar())
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun formatDateTime(epochMillis: Long): String {
        val fmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH)
        return toBengaliDigits(fmt.format(Date(epochMillis)))
    }

    fun formatShortDate(epochMillis: Long): String {
        val fmt = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
        return toBengaliDigits(fmt.format(Date(epochMillis)))
    }
}
