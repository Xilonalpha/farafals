package com.synthesis.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "anomalies",
    primaryKeys = ["investigationId", "id"],
    foreignKeys = [
        ForeignKey(
            entity = InvestigationEntity::class,
            parentColumns = ["id"],
            childColumns = ["investigationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["investigationId"])]
)
data class AnomalyEntity(
    val id: String,
    val investigationId: String,
    val observationId: String,
    val expectedValue: Double,
    val observedValue: Double,
    val deviation: Double,
    val deviationPercent: Double?,
    val anomalyScore: Float,
    val possibleCauses: String,
    val severity: String
)
