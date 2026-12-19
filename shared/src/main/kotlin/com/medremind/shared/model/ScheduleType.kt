package com.medremind.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class ScheduleType {
    DAILY,
    WEEKLY,
    INTERVAL_DAYS
}
