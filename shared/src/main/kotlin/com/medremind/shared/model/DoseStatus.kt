package com.medremind.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class DoseStatus {
    UPCOMING,
    DUE,
    TAKEN,
    SKIPPED,
    MISSED
}
