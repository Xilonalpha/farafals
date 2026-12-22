package com.synthesis.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.synthesis.data.local.dao.*
import com.synthesis.data.local.entity.*

@Database(
    entities = [
        InvestigationEntity::class,
        ObservationEntity::class,
        AnomalyEntity::class,
        HypothesisEntity::class,
        EvidenceNodeEntity::class,
        XilonDiscoveryEntity::class,
        CachedExoplanetEntity::class,
        SynthesizedResearchEntity::class,
        DiscoveryEntity::class,
        PureTicEntity::class
    ],
    version = 13,
    exportSchema = true
)
abstract class SynthesisDatabase : RoomDatabase() {
    abstract fun investigationDao(): InvestigationDao
    abstract fun observationDao(): ObservationDao
    abstract fun anomalyDao(): AnomalyDao
    abstract fun hypothesisDao(): HypothesisDao
    abstract fun evidenceNodeDao(): EvidenceNodeDao
    abstract fun xilonDiscoveryDao(): XilonDiscoveryDao
    abstract fun cachedExoplanetDao(): CachedExoplanetDao
    abstract fun synthesizedResearchDao(): SynthesizedResearchDao
    abstract fun discoveryDao(): DiscoveryDao
    abstract fun pureTicDao(): PureTicDao

    companion object {
        // Old rows do not carry the original catalog measurements. Never populate
        // new fields from display strings or a derived transit-depth estimate.
        val MIGRATION_12_13 = object : androidx.room.migration.Migration(12, 13) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pure_tic_candidates ADD COLUMN officialToiId TEXT")
                db.execSQL("ALTER TABLE pure_tic_candidates ADD COLUMN toiCatalogRadiusEarth REAL")
                db.execSQL("ALTER TABLE pure_tic_candidates ADD COLUMN toiCatalogTeqK REAL")
                db.execSQL("ALTER TABLE pure_tic_candidates ADD COLUMN toiCatalogInsolation REAL")
                db.execSQL("ALTER TABLE pure_tic_candidates ADD COLUMN toiCatalogRowUpdated TEXT")
            }
        }

        /**
         * SYN-125: Explicit non-destructive Room migration ensuring persisted scientific
         * investigations, observations, and vetted candidates are never silently wiped on upgrade.
         */
        // A legacy timestamp/zero/text label cannot securely specify the source provenance.
        // Leave the new fields NULL and retain the original date, numeric value, and source text.
        val MIGRATION_11_12 = object : androidx.room.migration.Migration(11, 12) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE observations ADD COLUMN timeRole TEXT")
                db.execSQL("ALTER TABLE observations ADD COLUMN coordinateFrame TEXT")
                db.execSQL("ALTER TABLE observations ADD COLUMN reportedUncertainty REAL")
                db.execSQL("ALTER TABLE observations ADD COLUMN retrievedAtMs INTEGER")
            }
        }

        // Old rows lack a provider key. Preserve them without guessing an identifier.
        val MIGRATION_10_11 = object : androidx.room.migration.Migration(10, 11) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE pure_tic_v11 (
                        ticId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        sector TEXT NOT NULL,
                        apparentMag REAL NOT NULL,
                        estimatedPeriodDays REAL,
                        transitDurationHours REAL NOT NULL,
                        transitDepthPpm REAL NOT NULL,
                        stellarTeffK REAL NOT NULL,
                        stellarRadiusSun REAL NOT NULL,
                        stellarMassSun REAL NOT NULL,
                        distancePc REAL NOT NULL,
                        discoveryOrigin TEXT NOT NULL,
                        whyNoToi TEXT NOT NULL,
                        potentialPlanetaryType TEXT NOT NULL,
                        isInHabitableZone INTEGER NOT NULL,
                        scientificPriority TEXT NOT NULL,
                        scientificNotes TEXT NOT NULL,
                        isLiveIngested INTEGER NOT NULL,
                        ingestionTimestamp INTEGER NOT NULL,
                        snrSigma REAL,
                        profileSymmetryDeltaSigma REAL,
                        raDeg REAL,
                        decDeg REAL,
                        sourceKey TEXT NOT NULL,
                        PRIMARY KEY(ticId, sector, name, sourceKey)
                    )""")
                db.execSQL("""INSERT INTO pure_tic_v11 (ticId, name, sector, apparentMag, estimatedPeriodDays, transitDurationHours, transitDepthPpm, stellarTeffK, stellarRadiusSun, stellarMassSun, distancePc, discoveryOrigin, whyNoToi, potentialPlanetaryType, isInHabitableZone, scientificPriority, scientificNotes, isLiveIngested, ingestionTimestamp, snrSigma, profileSymmetryDeltaSigma, raDeg, decDeg, sourceKey)
                    SELECT ticId, name, sector, apparentMag, estimatedPeriodDays, transitDurationHours, transitDepthPpm, stellarTeffK, stellarRadiusSun, stellarMassSun, distancePc, discoveryOrigin, whyNoToi, potentialPlanetaryType, isInHabitableZone, scientificPriority, scientificNotes, isLiveIngested, ingestionTimestamp, snrSigma, profileSymmetryDeltaSigma, raDeg, decDeg, '' FROM pure_tic_candidates""")
                db.execSQL("DROP TABLE pure_tic_candidates")
                db.execSQL("ALTER TABLE pure_tic_v11 RENAME TO pure_tic_candidates")
            }
        }

        val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Schema v8 aligns existing tables without destructive table drops.
                db.execSQL("CREATE INDEX IF NOT EXISTS index_observations_investigationId ON observations(investigationId)")
            }
        }

        /**
         * SYN-511..514, SYN-519..520: Non-destructive migration v8 -> v9:
         * - cached_exoplanets: composite PK (catalogSource, toiId) + cachedAt timestamp for age-based eviction
         * - pure_tic_candidates: composite PK (ticId, sector, name) + nullable snr/symmetry/ra/dec (legacy -999 -> NULL)
         * - anomalies: composite PK (investigationId, id) + ForeignKey(investigationId -> investigations.id ON DELETE CASCADE) + index
         */
        val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE anomalies_v10 (
                    id TEXT NOT NULL, investigationId TEXT NOT NULL, observationId TEXT NOT NULL,
                    expectedValue REAL NOT NULL, observedValue REAL NOT NULL, deviation REAL NOT NULL,
                    deviationPercent REAL, anomalyScore REAL NOT NULL, possibleCauses TEXT NOT NULL,
                    severity TEXT NOT NULL, PRIMARY KEY(investigationId, id),
                    FOREIGN KEY(investigationId) REFERENCES investigations(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )""")
                db.execSQL("""INSERT INTO anomalies_v10 SELECT id, investigationId, observationId,
                    expectedValue, observedValue, deviation,
                    CASE WHEN expectedValue = 0 OR abs(deviationPercent) > 1.7976931348623157e308 THEN NULL ELSE deviationPercent END,
                    anomalyScore, possibleCauses, severity FROM anomalies""")
                db.execSQL("DROP TABLE anomalies")
                db.execSQL("ALTER TABLE anomalies_v10 RENAME TO anomalies")
                db.execSQL("CREATE INDEX index_anomalies_investigationId ON anomalies(investigationId)")
            }
        }

        val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Released v7 installations may lack both coordinates, unlike the v8 fixture.
                fun columns(table: String): Set<String> = db.query("PRAGMA table_info($table)").use { cursor ->
                    val idx = cursor.getColumnIndexOrThrow("name")
                    val result = mutableSetOf<String>()
                    while (cursor.moveToNext()) result.add(cursor.getString(idx))
                    result
                }
                val ticCols = columns("pure_tic_candidates")
                val addRa = "ALTER TABLE pure_tic_candidates ADD COLUMN raDeg REAL"
                val addDec = "ALTER TABLE pure_tic_candidates ADD COLUMN decDeg REAL"
                if ("raDeg" !in ticCols) db.execSQL(addRa)
                if ("decDeg" !in ticCols) db.execSQL(addDec)
                val cacheCols = columns("cached_exoplanets")
                if (cacheCols.containsAll(listOf("discoveryYear","scoreReasoningJoined","cachedAtTimestamp"))) {
                    val preserveCacheMetadata = """CREATE TABLE legacy_cache_metadata_v7 AS
                        SELECT catalogSource, toiId, discoveryYear, scoreReasoningJoined, cachedAtTimestamp
                        FROM cached_exoplanets"""
                    db.execSQL(preserveCacheMetadata)
                }
                // 1. cached_exoplanets
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS cached_exoplanets_new (
                        toiId TEXT NOT NULL,
                        ticId TEXT NOT NULL,
                        disposition TEXT NOT NULL,
                        catalogSource TEXT NOT NULL,
                        orbitalPeriodDays REAL,
                        transitDurationHours REAL,
                        transitDepthPpm REAL,
                        planetRadiusEarth REAL,
                        planetMassEarth REAL,
                        insolationEarthFlux REAL,
                        equilibriumTempK REAL,
                        stellarTessMagnitude REAL,
                        stellarDistancePc REAL,
                        stellarEffTempK REAL,
                        stellarRadiusSun REAL,
                        createdDate TEXT,
                        lastUpdated TEXT,
                        worthInvestigatingScore REAL NOT NULL,
                        earthSimilarityIndex REAL,
                        isInHabitableZone INTEGER NOT NULL,
                        isUnvettedCandidate INTEGER NOT NULL,
                        anomalyType TEXT,
                        discoveryMethod TEXT,
                        cachedAt INTEGER NOT NULL,
                        PRIMARY KEY(catalogSource, toiId)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR REPLACE INTO cached_exoplanets_new (
                        toiId, ticId, disposition, catalogSource, orbitalPeriodDays, transitDurationHours,
                        transitDepthPpm, planetRadiusEarth, planetMassEarth, insolationEarthFlux,
                        equilibriumTempK, stellarTessMagnitude, stellarDistancePc, stellarEffTempK,
                        stellarRadiusSun, createdDate, lastUpdated, worthInvestigatingScore,
                        earthSimilarityIndex, isInHabitableZone, isUnvettedCandidate, anomalyType,
                        discoveryMethod, cachedAt
                    )
                    SELECT
                        toiId, ticId, disposition, catalogSource, orbitalPeriodDays, transitDurationHours,
                        transitDepthPpm, planetRadiusEarth, planetMassEarth, insolationEarthFlux,
                        equilibriumTempK, stellarTessMagnitude, stellarDistancePc, stellarEffTempK,
                        stellarRadiusSun, createdDate, lastUpdated, worthInvestigatingScore,
                        earthSimilarityIndex, isInHabitableZone, isUnvettedCandidate, anomalyType,
                        discoveryMethod, 0
                    FROM cached_exoplanets
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE cached_exoplanets")
                db.execSQL("ALTER TABLE cached_exoplanets_new RENAME TO cached_exoplanets")

                // 2. pure_tic_candidates
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS pure_tic_candidates_new (
                        ticId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        sector TEXT NOT NULL,
                        apparentMag REAL NOT NULL,
                        estimatedPeriodDays REAL,
                        transitDurationHours REAL NOT NULL,
                        transitDepthPpm REAL NOT NULL,
                        stellarTeffK REAL NOT NULL,
                        stellarRadiusSun REAL NOT NULL,
                        stellarMassSun REAL NOT NULL,
                        distancePc REAL NOT NULL,
                        discoveryOrigin TEXT NOT NULL,
                        whyNoToi TEXT NOT NULL,
                        potentialPlanetaryType TEXT NOT NULL,
                        isInHabitableZone INTEGER NOT NULL,
                        scientificPriority TEXT NOT NULL,
                        scientificNotes TEXT NOT NULL,
                        isLiveIngested INTEGER NOT NULL,
                        ingestionTimestamp INTEGER NOT NULL,
                        snrSigma REAL,
                        profileSymmetryDeltaSigma REAL,
                        raDeg REAL,
                        decDeg REAL,
                        PRIMARY KEY(ticId, sector, name)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR REPLACE INTO pure_tic_candidates_new (
                        ticId, name, sector, apparentMag, estimatedPeriodDays, transitDurationHours,
                        transitDepthPpm, stellarTeffK, stellarRadiusSun, stellarMassSun, distancePc,
                        discoveryOrigin, whyNoToi, potentialPlanetaryType, isInHabitableZone,
                        scientificPriority, scientificNotes, isLiveIngested, ingestionTimestamp,
                        snrSigma, profileSymmetryDeltaSigma, raDeg, decDeg
                    )
                    SELECT
                        ticId, name, sector, apparentMag, estimatedPeriodDays, transitDurationHours,
                        transitDepthPpm, stellarTeffK, stellarRadiusSun, stellarMassSun, distancePc,
                        discoveryOrigin, whyNoToi, potentialPlanetaryType, isInHabitableZone,
                        scientificPriority, scientificNotes, isLiveIngested, ingestionTimestamp,
                        CASE WHEN snrSigma <= -900.0 THEN NULL ELSE snrSigma END,
                        CASE WHEN profileSymmetryDeltaSigma <= -900.0 THEN NULL ELSE profileSymmetryDeltaSigma END,
                        CASE WHEN raDeg <= -900.0 THEN NULL ELSE raDeg END,
                        CASE WHEN decDeg <= -900.0 THEN NULL ELSE decDeg END
                    FROM pure_tic_candidates
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE pure_tic_candidates")
                db.execSQL("ALTER TABLE pure_tic_candidates_new RENAME TO pure_tic_candidates")

                // 3. anomalies with composite PK (investigationId, id) and CASCADE FK -> investigations(id)
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS anomalies_new (
                        id TEXT NOT NULL,
                        investigationId TEXT NOT NULL,
                        observationId TEXT NOT NULL,
                        expectedValue REAL NOT NULL,
                        observedValue REAL NOT NULL,
                        deviation REAL NOT NULL,
                        deviationPercent REAL NOT NULL,
                        anomalyScore REAL NOT NULL,
                        possibleCauses TEXT NOT NULL,
                        severity TEXT NOT NULL,
                        PRIMARY KEY(investigationId, id),
                        FOREIGN KEY(investigationId) REFERENCES investigations(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR REPLACE INTO anomalies_new (
                        id, investigationId, observationId, expectedValue, observedValue,
                        deviation, deviationPercent, anomalyScore, possibleCauses, severity
                    )
                    SELECT
                        a.id, a.investigationId, a.observationId, a.expectedValue, a.observedValue,
                        a.deviation, a.deviationPercent, a.anomalyScore, a.possibleCauses, a.severity
                    FROM anomalies a
                    INNER JOIN investigations i ON i.id = a.investigationId
                    """.trimIndent()
                )
                // Preserve legacy orphans outside active scientific results; never invent a parent.
                db.execSQL("""CREATE TABLE IF NOT EXISTS legacy_orphan_anomalies (
                    id TEXT NOT NULL PRIMARY KEY, investigationId TEXT NOT NULL, observationId TEXT NOT NULL,
                    expectedValue REAL NOT NULL, observedValue REAL NOT NULL, deviation REAL NOT NULL,
                    deviationPercent REAL NOT NULL, anomalyScore REAL NOT NULL, possibleCauses TEXT NOT NULL,
                    severity TEXT NOT NULL)""")
                db.execSQL("""INSERT INTO legacy_orphan_anomalies
                    SELECT a.* FROM anomalies a WHERE NOT EXISTS
                    (SELECT 1 FROM investigations i WHERE i.id = a.investigationId)""")
                db.execSQL("DROP TABLE anomalies")
                db.execSQL("ALTER TABLE anomalies_new RENAME TO anomalies")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_anomalies_investigationId ON anomalies(investigationId)")
            }
        }
    }
}
