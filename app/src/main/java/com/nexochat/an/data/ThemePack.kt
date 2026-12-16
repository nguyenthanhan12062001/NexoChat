package com.nexochat.an.data

@kotlinx.serialization.Serializable
enum class SparkleLevel {
    OFF,
    SUBTLE,
    FULL;

    companion object {
        fun fromStored(value: String?): SparkleLevel =
            entries.firstOrNull { it.name == value } ?: SUBTLE
    }
}
