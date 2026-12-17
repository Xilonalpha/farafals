package com.synthesis.domain.model

enum class PatternType {
    TEMPORAL_COINCIDENCE,
    SPATIAL_CLUSTER,
    STATISTICAL_OUTLIER,
    THRESHOLD_VIOLATION,
    PREDICTIVE_SIGNAL,
    /** SYN-223: Renamed semantic representation for sequential multi-domain ordering without claiming causality. */
    TEMPORAL_SEQUENCE
}
