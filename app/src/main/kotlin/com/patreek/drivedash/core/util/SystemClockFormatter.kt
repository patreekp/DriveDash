package com.patreek.drivedash.core.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Data/ora: NON sono dati OBD, è l'orologio di sistema. Riusato sia dalla dash OBD (mockup
 * "date"/"time") sia dal widget data/ora della home Android Auto-style.
 */
object SystemClockFormatter {
    private val dateFormat = SimpleDateFormat("dd.MM.yy", Locale.getDefault())
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    fun formatDate(date: Date = Date()): String = dateFormat.format(date)
    fun formatTime(date: Date = Date()): String = timeFormat.format(date)
}
