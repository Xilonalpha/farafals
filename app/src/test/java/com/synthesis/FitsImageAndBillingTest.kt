package com.synthesis

import com.synthesis.data.billing.BillingConnectionState
import com.synthesis.data.billing.PlayBillingService
import com.synthesis.data.billing.PlayProductDetails
import com.synthesis.data.billing.PurchaseVerificationResult
import com.synthesis.engine.exoplanet.MultiSectorHarmonicStitcherEngine
import com.synthesis.service.FitsImageData
import com.synthesis.service.FitsImageParser
import org.junit.Assert.*
import org.junit.Test

class FitsImageAndBillingTest {

    private val fitsParser = FitsImageParser()
    private val stitcherEngine = MultiSectorHarmonicStitcherEngine()

    @Test
    fun testFitsHeaderAndPhotometry() {
        val headerBlock = StringBuilder()
        headerBlock.append("SIMPLE  =                    T / Standard FITS format                           ")
        headerBlock.append("BITPIX  =                   16 / 16-bit signed integer                          ")
        headerBlock.append("NAXIS   =                    2 / 2-dimensional image                            ")
        headerBlock.append("NAXIS1  =                   20 / Image width in pixels                          ")
        headerBlock.append("NAXIS2  =                   20 / Image height in pixels                         ")
        headerBlock.append("BZERO   =              32768.0 / Physical value = raw + BZERO                   ")
        headerBlock.append("BSCALE  =                  1.0 / Physical scale                                 ")
        headerBlock.append("OBJECT  = 'WASP-12 b'          / Target designation                             ")
        headerBlock.append("TELESCOP= 'Planewave CDK24'    / Observatory telescope                          ")
        headerBlock.append("FILTER  = 'Sloan r-prime'      / Photometric band                               ")
        headerBlock.append("END                                                                             ")

        while (headerBlock.length < 2880) {
            headerBlock.append(" ")
        }

        val headerBytes = headerBlock.toString().toByteArray(Charsets.US_ASCII)
        assertEquals("FITS header block must be 2880 bytes", 2880, headerBytes.size)

        val meta = fitsParser.parseFitsHeader(headerBytes)
        assertEquals(16, meta.bitPix)
        assertEquals(2, meta.nAxis)
        assertEquals(20, meta.width)
        assertEquals(20, meta.height)
        assertEquals("WASP-12 b", meta.targetObject)
        assertEquals("Planewave CDK24", meta.telescope)
        assertEquals("Sloan r-prime", meta.filter)

        val pixels = FloatArray(400) { 100f }
        pixels[10 * 20 + 10] = 5000f
        pixels[10 * 20 + 9] = 2500f
        pixels[10 * 20 + 11] = 2500f
        pixels[9 * 20 + 10] = 2500f
        pixels[11 * 20 + 10] = 2500f

        val imageData = FitsImageData(metadata = meta, pixels = pixels)
        val photResult = fitsParser.computeAperturePhotometry(
            imageData = imageData,
            targetX = 10f,
            targetY = 10f,
            apRadius = 3f,
            skyInRadius = 5f,
            skyOutRadius = 8f
        )

        assertNotNull(photResult)
        assertTrue("Net source flux must be positive after background subtraction", photResult.netSourceFlux > 5000.0)
        assertTrue("Sky background must match median 100 ADU", photResult.skyBackgroundPerPix in 99.0..101.0)
        // SYN-079 / SYN-087: Without GAIN/RDNOISE headers, SNR must NOT be fabricated using assumed defaults
        assertFalse("Uncalibrated FITS without GAIN/RDNOISE must set isSnrCalibrated=false", photResult.isSnrCalibrated)
        assertTrue("Uncalibrated SNR must be NaN rather than fabricated", photResult.signalToNoiseRatio.isNaN())

        // Calibrated FITS with explicit GAIN and RDNOISE headers must yield calibrated high SNR
        val calibratedMeta = meta.copy(brightnessUnit = "ADU", headerGainElectronsPerAdu = 1.5, headerReadNoiseElectrons = 5.0)
        val calibratedPhot = fitsParser.computeAperturePhotometry(
            imageData = FitsImageData(metadata = calibratedMeta, pixels = pixels),
            targetX = 10f,
            targetY = 10f,
            apRadius = 3f,
            skyInRadius = 5f,
            skyOutRadius = 8f
        )
        assertTrue("Calibrated FITS with GAIN & RDNOISE must set isSnrCalibrated=true", calibratedPhot.isSnrCalibrated)
        assertTrue("Calibrated SNR must be high for bright star (got ${calibratedPhot.signalToNoiseRatio})", calibratedPhot.signalToNoiseRatio > 10.0)
    }

    @Test
    fun testTessCoverageWindowsAndDownlinkGaps() {
        // SYN-021 / SYN-022 / SYN-283: Model schedule windows remain available for nominal reference,
        // but without verified FITS cadence windows, stitchHarmonics MUST NOT mark any harmonic as
        // observationally ruled out (no fabricated FITS uptime).
        val nominalWindows = stitcherEngine.getSectorCoverageWindows("Sector 1")
        assertEquals("Nominal sector model has 2 orbital windows separated by perigee", 2, nominalWindows.size)

        val unverifiedStitched = stitcherEngine.stitchHarmonics(
            candidateName = "TOI-2076.03",
            ticId = "TIC 27491137",
            epoch1Btjd = 1330.0,
            sector1 = "Sector 1",
            epoch2Btjd = 1890.0,
            sector2 = "Sector 21",
            stellarMassSun = 0.85,
            stellarRadiusSun = 0.78,
            stellarTeffK = 5100.0
        )
        assertNotNull(unverifiedStitched)
        assertTrue("Candidate must list candidate harmonics", unverifiedStitched.candidateHarmonics.isNotEmpty())
        assertTrue(
            "Without verified FITS cadence coverage, NO harmonic may be observationally ruled out (SYN-022/283)",
            unverifiedStitched.candidateHarmonics.none { it.isRuledOutBySurveyCoverage }
        )

        // With explicit real FITS cadence coverage spanning a predicted intermediate transit epoch (k=2 => P=280d => epoch 1610 BTJD):
        val verifiedCoverage = listOf(1605.0 to 1615.0)
        val verifiedStitched = stitcherEngine.stitchHarmonics(
            candidateName = "TOI-2076.03",
            ticId = "TIC 27491137",
            epoch1Btjd = 1330.0,
            sector1 = "Sector 1",
            epoch2Btjd = 1890.0,
            sector2 = "Sector 21",
            stellarMassSun = 0.85,
            stellarRadiusSun = 0.78,
            stellarTeffK = 5100.0,
            monitoredGaps = verifiedCoverage
        )
        val k2 = verifiedStitched.candidateHarmonics.first { it.harmonicIndexK == 2 }
        assertTrue(
            "Harmonic k=2 with predicted transit at 1610 BTJD inside verified FITS coverage [1605, 1615] must be ruled out",
            k2.isRuledOutBySurveyCoverage
        )
    }

    @Test
    fun testPlayBillingSkuDefinitionsAndResultModels() {
        assertEquals("synthesis_pro_monthly_499", PlayBillingService.SKU_MONTHLY)
        assertEquals("synthesis_pro_yearly_3999", PlayBillingService.SKU_YEARLY)

        val monthly = PlayProductDetails(
            productId = PlayBillingService.SKU_MONTHLY,
            title = "Synthesis Pro Lunar",
            description = "Abonament lunar",
            formattedPrice = "4.99 €",
            billingPeriod = "1 Lună",
            hasFreeTrial = true
        )
        assertTrue(monthly.hasFreeTrial)
        assertEquals("4.99 €", monthly.formattedPrice)

        val failed: PurchaseVerificationResult = PurchaseVerificationResult.Failed("Verification required")
        assertTrue(failed is PurchaseVerificationResult.Failed)
        assertEquals(4, BillingConnectionState.entries.size)
    }

    @Test
    fun testPlayBillingDynamicPricingAndTrialParsing() {
        assertEquals("7 zile", PlayBillingService.formatIsoTrialPeriod("P7D"))
        assertEquals("7 zile", PlayBillingService.formatIsoTrialPeriod("P1W"))
        assertEquals("14 zile", PlayBillingService.formatIsoTrialPeriod("P14D"))
        assertEquals("1 lună", PlayBillingService.formatIsoTrialPeriod("P1M"))
        assertNull(PlayBillingService.formatIsoTrialPeriod(null))
        assertNull(PlayBillingService.formatIsoTrialPeriod(""))
        assertNull(PlayBillingService.formatIsoTrialPeriod("P0D"))

        val fallbackYearly = PlayProductDetails(
            productId = PlayBillingService.SKU_YEARLY,
            title = "Synthesis Pro Anual",
            description = "Fallback",
            formattedPrice = "39.99 €",
            billingPeriod = "1 An",
            hasFreeTrial = false,
            isLoadedFromPlay = false
        )
        assertNull("Fallback product must not fabricate localized monthly math", fallbackYearly.formattedMonthlyEquivalent())

        val liveRonYearly = PlayProductDetails(
            productId = PlayBillingService.SKU_YEARLY,
            title = "Synthesis Pro Anual",
            description = "Live Play",
            formattedPrice = "199,99 RON",
            billingPeriod = "1 An",
            hasFreeTrial = true,
            isLoadedFromPlay = true,
            freeTrialDurationLabel = "7 zile",
            priceAmountMicros = 199_990_000L,
            priceCurrencyCode = "RON"
        )
        val monthlyEq = liveRonYearly.formattedMonthlyEquivalent()
        assertNotNull("Live Play product must compute localized monthly equivalent", monthlyEq)
        assertTrue("Monthly equivalent must use Play currency (RON) and ~16.67 (got $monthlyEq)", monthlyEq!!.contains("16"))
    }

    @Test
    fun testAdvancedTabFreeVsProGatingSingleSourceOfTruth() {
        val freeTabs = com.synthesis.viewmodel.exoplanet.AdvancedTab.entries.filter { it.isFreeTier }.toSet()
        assertEquals(
            setOf(
                com.synthesis.viewmodel.exoplanet.AdvancedTab.BLACK_HOLES,
                com.synthesis.viewmodel.exoplanet.AdvancedTab.BIG_BANG_COSMOLOGY,
                com.synthesis.viewmodel.exoplanet.AdvancedTab.SPACE_WEATHER
            ),
            freeTabs
        )
        assertFalse(com.synthesis.viewmodel.exoplanet.AdvancedTab.TELESCOPE_CONTROL.isFreeTier)
        assertFalse(com.synthesis.viewmodel.exoplanet.AdvancedTab.SMART_SCOPE.isFreeTier)
        assertFalse(com.synthesis.viewmodel.exoplanet.AdvancedTab.LIVE_PHOTOMETRY.isFreeTier)
        assertFalse(com.synthesis.viewmodel.exoplanet.AdvancedTab.AR_SKY_CAMERA.isFreeTier)
        assertFalse(com.synthesis.viewmodel.exoplanet.AdvancedTab.PLATO_ASTEROSEISMOLOGY.isFreeTier)
    }
}
