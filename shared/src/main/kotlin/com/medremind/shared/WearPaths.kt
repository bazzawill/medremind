package com.medremind.shared

object WearPaths {
    const val PATH_TODAY_DOSES = "/medremind/today_doses"
    const val KEY_PAYLOAD_JSON = "payload_json"
    const val KEY_UPDATED_AT = "updated_at"

    const val PATH_MARK_TAKEN = "/medremind/mark_taken"
    const val PATH_REQUEST_SYNC = "/medremind/request_sync"
    const val PATH_DOSE_ALERT = "/medremind/dose_alert"
    const val PATH_CANCEL_ALERT = "/medremind/cancel_alert"

    const val CAPABILITY_WEAR_APP = "medremind_wear_app"

    const val ACTION_TAKE = "TAKE"
    const val ACTION_SKIP = "SKIP"
    const val ACTION_UNDO = "UNDO"

    const val DEFAULT_REPEAT_INTERVAL_MINUTES = 10
    const val DEFAULT_MAX_REMINDER_HOURS = 12
}
