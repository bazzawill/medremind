package com.medremind.app.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.medremind.shared.model.ScheduleType
import com.medremind.shared.schedule.DayOfWeekMask
import com.medremind.shared.schedule.ScheduleRule
import java.time.LocalDate

@Entity(
    tableName = "medication_schedules",
    foreignKeys = [
        ForeignKey(
            entity = MedicationEntity::class,
            parentColumns = ["id"],
            childColumns = ["medicationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("medicationId")]
)
data class MedicationScheduleEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val medicationId: Long,
    val hour: Int,
    val minute: Int,
    val scheduleType: String = ScheduleType.DAILY.name,
    val daysOfWeekMask: Int = DayOfWeekMask.ALL_DAYS,
    val intervalDays: Int = 1,
    val startEpochDay: Long = LocalDate.now().toEpochDay(),
    val isEnabled: Boolean = true
) {
    fun toScheduleRule(): ScheduleRule = ScheduleRule(
        scheduleId = id,
        medicationId = medicationId,
        hour = hour,
        minute = minute,
        scheduleType = runCatching { ScheduleType.valueOf(scheduleType) }
            .getOrDefault(ScheduleType.DAILY),
        daysOfWeekMask = daysOfWeekMask,
        intervalDays = intervalDays,
        startEpochDay = startEpochDay,
        isEnabled = isEnabled
    )
}
