package dev.bunko.core.util

import me.tatarka.inject.annotations.Inject
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.time.Instant
import kotlin.time.toJavaInstant

class DateHandler @Inject constructor() {
    val formatOptions by lazy {
        listOf(
            "",
            "MM/dd/yy",
            "dd/MM/yy",
            "yyyy-MM-dd",
        )
    }

    fun getDateFormat(format: String): (Instant) -> String =
        when (format) {
            "" -> DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
                .withLocale(Locale.getDefault())
                .withZone(ZoneId.systemDefault())

            else -> DateTimeFormatter.ofPattern(format)
                .withZone(ZoneId.systemDefault())
        }.let { formatter ->
            {
                formatter.format(it.toJavaInstant())
            }
        }

    fun dateTimeFormat(instant: Instant): String =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
            .withLocale(Locale.getDefault())
            .withZone(ZoneId.systemDefault())
            .format(instant.toJavaInstant())
}
