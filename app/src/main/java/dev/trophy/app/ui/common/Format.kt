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
    private val weightFormat = DecimalFormat("#,##0.##", DecimalFormatSymbols(Locale.getDefault()))
    private val inputFormat = DecimalFormat("0.##", DecimalFormatSymbols(Locale.getDefault()))
    private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    private val dateTimeFormat = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)

    /** 80 → "80", 82.5 → "82.5". */
    fun weight(kg: Double): String = weightFormat.format(kg)

    /** For editable fields: no grouping separators, empty for zero. */
    fun weightInput(kg: Double): String = if (kg <= 0.0) "" else inputFormat.format(kg)

    fun set(weightKg: Double, reps: Int): String = "${weight(weightKg)} kg × $reps"

    fun volume(kg: Double): String = "${weightFormat.format(Math.round(kg))} kg"

    fun date(epochMillis: Long): String = dateFormat.format(localDateTime(epochMillis))

    fun dateTime(epochMillis: Long): String = dateTimeFormat.format(localDateTime(epochMillis))

    fun duration(startMillis: Long, endMillis: Long): String {
        val minutes = ((endMillis - startMillis) / 60_000).coerceAtLeast(0)
        return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
    }

    /** Accepts "82.5" and "82,5". Returns null for anything that isn't a number. */
    fun parseWeight(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()

    private fun localDateTime(epochMillis: Long) =
        Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDateTime()
}
