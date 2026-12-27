package com.vap.scorecounter.ui.history

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun formatHistoryDate(timestamp: Long): String =
    SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(timestamp))
