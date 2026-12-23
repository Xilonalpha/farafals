package com.synthesis.di

import android.content.Context
import androidx.room.Room
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.synthesis.data.local.SynthesisDatabase
import com.synthesis.data.local.dao.*
import com.synthesis.data.remote.api.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideSynthesisDatabase(@ApplicationContext context: Context): SynthesisDatabase {
        return Room.databaseBuilder(
            context,
            SynthesisDatabase::class.java,
            "synthesis_database"
        )
            .addMigrations(SynthesisDatabase.MIGRATION_7_8, SynthesisDatabase.MIGRATION_8_9, SynthesisDatabase.MIGRATION_9_10, SynthesisDatabase.MIGRATION_10_11, SynthesisDatabase.MIGRATION_11_12, SynthesisDatabase.MIGRATION_12_13)
            .build()
    }

    @Provides
    fun provideInvestigationDao(db: SynthesisDatabase): InvestigationDao = db.investigationDao()

    @Provides
    fun provideObservationDao(db: SynthesisDatabase): ObservationDao = db.observationDao()

    @Provides
    fun provideAnomalyDao(db: SynthesisDatabase): AnomalyDao = db.anomalyDao()

    @Provides
    fun provideHypothesisDao(db: SynthesisDatabase): HypothesisDao = db.hypothesisDao()

    @Provides
    fun provideEvidenceNodeDao(db: SynthesisDatabase): EvidenceNodeDao = db.evidenceNodeDao()

    @Provides
    fun provideXilonDiscoveryDao(db: SynthesisDatabase): XilonDiscoveryDao = db.xilonDiscoveryDao()

    @Provides
    fun provideCachedExoplanetDao(db: SynthesisDatabase): CachedExoplanetDao = db.cachedExoplanetDao()

    @Provides
    fun provideSynthesizedResearchDao(db: SynthesisDatabase): SynthesizedResearchDao = db.synthesizedResearchDao()

    @Provides
    fun provideDiscoveryDao(db: SynthesisDatabase): DiscoveryDao = db.discoveryDao()

    @Provides
    fun providePureTicDao(db: SynthesisDatabase): PureTicDao = db.pureTicDao()

    @Provides
    @Singleton
    fun provideGson(): Gson = GsonBuilder().setLenient().create()

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("User-Agent", "SynthesisScienceApp/7.0 (contact@synthesis-science.org)")
                    .build()
                chain.proceed(request)
            }
            .build()
    }

    @Provides
    @Singleton
    fun provideExoplanetArchiveApi(okHttpClient: OkHttpClient, gson: Gson): ExoplanetArchiveApi {
        return Retrofit.Builder()
            .baseUrl("https://exoplanetarchive.ipac.caltech.edu/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(ExoplanetArchiveApi::class.java)
    }

    @Provides
    @Singleton
    fun provideNasaArchivePopulationApi(okHttpClient: OkHttpClient, gson: Gson): NasaArchivePopulationApi =
        Retrofit.Builder()
            .baseUrl("https://exoplanetarchive.ipac.caltech.edu/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build().create(NasaArchivePopulationApi::class.java)

    @Provides
    @Singleton
    fun provideOpenMeteoApi(okHttpClient: OkHttpClient, gson: Gson): OpenMeteoApi {
        return Retrofit.Builder()
            .baseUrl("https://api.open-meteo.com/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(OpenMeteoApi::class.java)
    }

    @Provides
    @Singleton
    fun provideCernApi(okHttpClient: OkHttpClient, gson: Gson): CernApi {
        return Retrofit.Builder()
            .baseUrl("https://opendata.cern.ch/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(CernApi::class.java)
    }

    @Provides
    @Singleton
    fun providePubMedApi(okHttpClient: OkHttpClient, gson: Gson): PubMedApi {
        return Retrofit.Builder()
            .baseUrl("https://eutils.ncbi.nlm.nih.gov/entrez/eutils/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(PubMedApi::class.java)
    }

    @Provides
    @Singleton
    fun provideArxivApi(okHttpClient: OkHttpClient): ArxivApi {
        return Retrofit.Builder()
            .baseUrl("https://export.arxiv.org/")
            .client(okHttpClient)
            .build()
            .create(ArxivApi::class.java)
    }

    @Provides
    @Singleton
    fun provideMastExoApi(okHttpClient: OkHttpClient, gson: Gson): MastExoApi {
        return Retrofit.Builder()
            .baseUrl("https://exo.mast.stsci.edu/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(MastExoApi::class.java)
    }

    @Provides
    @Singleton
    fun provideMastPortalApi(okHttpClient: OkHttpClient, gson: Gson): MastPortalApi {
        return Retrofit.Builder()
            .baseUrl("https://mast.stsci.edu/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(MastPortalApi::class.java)
    }

    @Provides
    @Singleton
    fun provideGaiaApi(okHttpClient: OkHttpClient, gson: Gson): GaiaApi {
        return RetryingGaiaApi(Retrofit.Builder()
            .baseUrl("https://gea.esac.esa.int/tap-server/")
            .client(okHttpClient.newBuilder()
                // Ordered ESA cone pages measured over 30 s; retain a bounded wire deadline.
                .readTimeout(60, TimeUnit.SECONDS)
                .callTimeout(75, TimeUnit.SECONDS)
                .build())
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(GaiaApi::class.java))
    }

    @Provides
    @Singleton
    fun provideSimbadTapApi(okHttpClient: OkHttpClient, gson: Gson): SimbadTapApi {
        return Retrofit.Builder()
            .baseUrl("https://simbad.cds.unistra.fr/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(SimbadTapApi::class.java)
    }

    @Provides
    @Singleton
    fun provideVizieRTapApi(okHttpClient: OkHttpClient, gson: Gson): VizieRTapApi {
        return Retrofit.Builder()
            .baseUrl("https://tapvizier.cds.unistra.fr/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(VizieRTapApi::class.java)
    }

    @Provides
    @Singleton
    fun provideNasaApi(okHttpClient: OkHttpClient, gson: Gson): NasaApi =
        Retrofit.Builder().baseUrl("https://api.nasa.gov/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(NasaApi::class.java)

    @Provides
    @Singleton
    fun provideNasaPowerApi(okHttpClient: OkHttpClient, gson: Gson): NasaPowerApi =
        Retrofit.Builder().baseUrl("https://power.larc.nasa.gov/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(NasaPowerApi::class.java)

    @Provides
    @Singleton
    fun provideUsgsApi(okHttpClient: OkHttpClient, gson: Gson): UsgsApi =
        Retrofit.Builder().baseUrl("https://earthquake.usgs.gov/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(UsgsApi::class.java)

    @Provides
    @Singleton
    fun provideNoaaApi(okHttpClient: OkHttpClient, gson: Gson): NoaaApi =
        Retrofit.Builder().baseUrl("https://api.weather.gov/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(NoaaApi::class.java)

    @Provides
    @Singleton
    fun provideCopernicusApi(okHttpClient: OkHttpClient, gson: Gson): CopernicusApi =
        Retrofit.Builder().baseUrl("https://stac.dataspace.copernicus.eu/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(CopernicusApi::class.java)

    @Provides
    @Singleton
    fun provideGbifApi(okHttpClient: OkHttpClient, gson: Gson): GbifApi =
        Retrofit.Builder().baseUrl("https://api.gbif.org/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(GbifApi::class.java)

    @Provides
    @Singleton
    fun provideSentinelApi(okHttpClient: OkHttpClient, gson: Gson): SentinelApi =
        Retrofit.Builder().baseUrl("https://catalogue.dataspace.copernicus.eu/odata/v1/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(SentinelApi::class.java)

    @Provides
    @Singleton
    fun provideNcbiVirusApi(okHttpClient: OkHttpClient, gson: Gson): NcbiVirusApi =
        Retrofit.Builder().baseUrl("https://eutils.ncbi.nlm.nih.gov/entrez/eutils/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(NcbiVirusApi::class.java)

    @Provides
    @Singleton
    fun provideWorldBankApi(okHttpClient: OkHttpClient, gson: Gson): WorldBankApi =
        Retrofit.Builder().baseUrl("https://api.worldbank.org/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(WorldBankApi::class.java)

    @Provides
    @Singleton
    fun provideSkyHorizons(client: OkHttpClient, gson: Gson): com.synthesis.service.SkyHorizonsApi =
        Retrofit.Builder().baseUrl("https://ssd.jpl.nasa.gov/api/").client(client)
            .addConverterFactory(GsonConverterFactory.create(gson)).build()
            .create(com.synthesis.service.SkyHorizonsApi::class.java)

    @Provides
    @Singleton
    fun provideJplHorizonsApi(okHttpClient: OkHttpClient, gson: Gson): JplHorizonsApi =
        Retrofit.Builder().baseUrl("https://ssd.jpl.nasa.gov/api/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(JplHorizonsApi::class.java)

    @Provides
    @Singleton
    fun provideNoaaSwpcApi(okHttpClient: OkHttpClient, gson: Gson): NoaaSwpcApi =
        Retrofit.Builder().baseUrl("https://services.swpc.noaa.gov/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(NoaaSwpcApi::class.java)

    @Provides
    @Singleton
    fun provideNasaEonetApi(okHttpClient: OkHttpClient, gson: Gson): NasaEonetApi =
        Retrofit.Builder().baseUrl("https://eonet.gsfc.nasa.gov/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(NasaEonetApi::class.java)

    @Provides
    @Singleton
    fun provideOpenMeteoMarineApi(okHttpClient: OkHttpClient, gson: Gson): OpenMeteoMarineApi =
        Retrofit.Builder().baseUrl("https://marine-api.open-meteo.com/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(OpenMeteoMarineApi::class.java)

    @Provides
    @Singleton
    fun provideJplCadApi(okHttpClient: OkHttpClient, gson: Gson): JplCadApi =
        Retrofit.Builder().baseUrl("https://ssd-api.jpl.nasa.gov/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(JplCadApi::class.java)

    @Provides
    @Singleton
    fun provideCrossRefApi(okHttpClient: OkHttpClient, gson: Gson): CrossRefApi =
        Retrofit.Builder().baseUrl("https://api.crossref.org/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(CrossRefApi::class.java)

    @Provides
    @Singleton
    fun provideOpenAlexApi(okHttpClient: OkHttpClient, gson: Gson): OpenAlexApi =
        Retrofit.Builder().baseUrl("https://api.openalex.org/").client(okHttpClient).addConverterFactory(GsonConverterFactory.create(gson)).build().create(OpenAlexApi::class.java)
}
