package dev.trophy.app.ui.common

import androidx.compose.runtime.staticCompositionLocalOf
import dev.trophy.app.data.WeightUnit
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The unit the user chose for showing and entering weights. Storage is always kg. */
val LocalWeightUnit = staticCompositionLocalOf { WeightUnit.KG }

object Format {
    private val symbols = DecimalFormatSymbols(Locale.getDefault())
    private val kgFormat = DecimalFormat("#,##0.##", symbols)
    private val lbFormat = DecimalFormat("#,##0.#", symbols)
    private val kgInputFormat = DecimalFormat("0.##", symbols)
    private val lbInputFormat = DecimalFormat("0.#", symbols)
    private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    private val dateTimeFormat = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)

    /** The number only, in [unit]: 80 kg → "80" (kg) or "176.4" (lb). */
    fun weight(kg: Double, unit: WeightUnit): String = numberFormat(unit).format(unit.fromKg(kg))

    /** 80 kg → "80 kg" or "176.4 lb". */
    fun weightWithUnit(kg: Double, unit: WeightUnit): String = "${weight(kg, unit)} ${unit.label}"

    /** For editable fields: no grouping separators, empty for zero. */
    fun weightInput(kg: Double, unit: WeightUnit): String =
        if (kg <= 0.0) "" else (if (unit == WeightUnit.LB) lbInputFormat else kgInputFormat).format(unit.fromKg(kg))

    fun set(weightKg: Double, reps: Int, unit: WeightUnit): String = "${weightWithUnit(weightKg, unit)} × $reps"

    /** Volume as a whole number in [unit]: 1234.6 kg → "1,235". */
    fun volumeNumber(kg: Double, unit: WeightUnit): String = kgFormat.format(Math.round(unit.fromKg(kg)))

    /** 1234.6 kg → "1,235 kg". */
    fun volume(kg: Double, unit: WeightUnit): String = "${volumeNumber(kg, unit)} ${unit.label}"

    fun date(epochMillis: Long): String = dateFormat.format(localDateTime(epochMillis))

    fun dateTime(epochMillis: Long): String = dateTimeFormat.format(localDateTime(epochMillis))

    fun duration(startMillis: Long, endMillis: Long): String {
        val minutes = ((endMillis - startMillis) / 60_000).coerceAtLeast(0)
        return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
    }

    /** Accepts "82.5" and "82,5" typed in [unit] and returns kg, or null for anything that isn't a number. */
    fun parseWeight(text: String, unit: WeightUnit): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.let(unit::toKg)

    private fun numberFormat(unit: WeightUnit) = if (unit == WeightUnit.LB) lbFormat else kgFormat

    private fun localDateTime(epochMillis: Long) =
        Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDateTime()
}
