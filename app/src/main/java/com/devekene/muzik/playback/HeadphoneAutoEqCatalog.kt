package com.devekene.muzik.playback

import com.devekene.muzik.data.model.HeadphoneAutoEqProfile

object HeadphoneAutoEqCatalog {

    val profiles: List<HeadphoneAutoEqProfile> = listOf(
        HeadphoneAutoEqProfile(
            id = "sony_wh1000xm5",
            name = "Sony WH-1000XM5",
            brand = "Sony",
            subtitle = "Tightens warm mid-bass & opens airy vocals",
            matchKeywords = listOf("wh-1000xm5", "wh1000xm5", "xm5", "sony wh"),
            tenBandGainsDb = listOf(-1.5f, -3.0f, -3.5f, -2.0f, 0.5f, 1.5f, 2.5f, 3.0f, 1.5f, 2.0f),
            bassBoostStrength = 100,
            virtualizerStrength = 220
        ),
        HeadphoneAutoEqProfile(
            id = "sony_wf1000xm5",
            name = "Sony WF-1000XM5",
            brand = "Sony",
            subtitle = "Balances punchy buds & lifts upper treble detail",
            matchKeywords = listOf("wf-1000xm5", "wf1000xm5", "sony wf", "linkbuds"),
            tenBandGainsDb = listOf(0.5f, -1.5f, -2.0f, -1.0f, 0.5f, 1.0f, 2.0f, 3.5f, 2.5f, 2.0f),
            bassBoostStrength = 140,
            virtualizerStrength = 200
        ),
        HeadphoneAutoEqProfile(
            id = "airpods_pro_2",
            name = "AirPods Pro 2",
            brand = "Apple",
            subtitle = "Adds deep sub-bass weight & crisp studio shimmer",
            matchKeywords = listOf("airpods pro", "airpods", "earpods"),
            tenBandGainsDb = listOf(2.5f, 1.5f, 0.0f, -0.5f, 0.0f, 0.5f, 1.0f, 2.0f, 2.5f, 1.5f),
            bassBoostStrength = 180,
            virtualizerStrength = 260
        ),
        HeadphoneAutoEqProfile(
            id = "galaxy_buds3_pro",
            name = "Galaxy Buds3 Pro",
            brand = "Samsung",
            subtitle = "Harman target refinement for planar tweeter clarity",
            matchKeywords = listOf("galaxy buds", "buds3", "buds2", "buds pro", "samsung"),
            tenBandGainsDb = listOf(1.5f, 0.5f, -1.0f, -0.5f, 0.5f, 1.0f, 0.5f, -1.0f, 1.5f, 1.0f),
            bassBoostStrength = 160,
            virtualizerStrength = 220
        ),
        HeadphoneAutoEqProfile(
            id = "bose_qc_ultra",
            name = "Bose QC Ultra",
            brand = "Bose",
            subtitle = "Cleans upper-bass warmth & sharpens acoustic guitars",
            matchKeywords = listOf("bose", "qc ultra", "quietcomfort", "qc45", "qc35"),
            tenBandGainsDb = listOf(0.5f, -1.5f, -2.5f, -1.5f, 0.5f, 1.5f, 2.5f, 1.5f, 2.0f, 1.5f),
            bassBoostStrength = 120,
            virtualizerStrength = 280
        ),
        HeadphoneAutoEqProfile(
            id = "sennheiser_hd650",
            name = "Sennheiser HD 650 / 6XX",
            brand = "Sennheiser",
            subtitle = "Restores deep sub-bass extension & airy treble",
            matchKeywords = listOf("sennheiser", "hd650", "hd 650", "momentum", "hd600"),
            tenBandGainsDb = listOf(4.5f, 3.0f, 0.5f, -1.5f, -0.5f, 0.5f, 1.0f, 1.5f, 2.0f, 2.5f),
            bassBoostStrength = 220,
            virtualizerStrength = 180
        ),
        HeadphoneAutoEqProfile(
            id = "ath_m50x",
            name = "Audio-Technica ATH-M50x",
            brand = "Audio-Technica",
            subtitle = "Tames V-shape peaks for flat studio monitoring",
            matchKeywords = listOf("m50x", "ath-", "audio-technica"),
            tenBandGainsDb = listOf(1.0f, -1.0f, -2.0f, 0.0f, 1.5f, 1.5f, 0.5f, -1.5f, -2.0f, 1.0f),
            bassBoostStrength = 100,
            virtualizerStrength = 150
        ),
        HeadphoneAutoEqProfile(
            id = "beats_studio_pro",
            name = "Beats Studio Pro",
            brand = "Beats",
            subtitle = "Sculpts booming low-end for punchy transparent mids",
            matchKeywords = listOf("beats", "studio pro", "solo", "powerbeats", "fit pro"),
            tenBandGainsDb = listOf(-2.0f, -3.5f, -3.0f, -1.0f, 1.0f, 2.0f, 2.5f, 2.0f, 1.5f, 1.5f),
            bassBoostStrength = 80,
            virtualizerStrength = 200
        ),
        HeadphoneAutoEqProfile(
            id = "jbl_tour_pro",
            name = "JBL Tour / Tune Series",
            brand = "JBL",
            subtitle = "Smooths treble sparkle & reinforces tight kick drums",
            matchKeywords = listOf("jbl", "tour", "tune", "live", "flip", "charge"),
            tenBandGainsDb = listOf(1.5f, 0.5f, -1.5f, -1.0f, 1.0f, 1.5f, 1.0f, -0.5f, 1.0f, 0.5f),
            bassBoostStrength = 200,
            virtualizerStrength = 240
        ),
        HeadphoneAutoEqProfile(
            id = "nothing_ear",
            name = "Nothing Ear",
            brand = "Nothing",
            subtitle = "Balances ceramic driver detail with lush vocal body",
            matchKeywords = listOf("nothing", "ear (2)", "ear (a)", "cmf buds"),
            tenBandGainsDb = listOf(0.5f, -1.0f, -1.5f, 0.0f, 1.0f, 1.5f, 1.0f, -1.5f, 0.5f, 1.5f),
            bassBoostStrength = 150,
            virtualizerStrength = 220
        ),
        HeadphoneAutoEqProfile(
            id = "car_cabin_clear",
            name = "Car Cabin Clear",
            brand = "Automotive",
            subtitle = "Cuts road-noise mud & keeps vocals intelligible driving",
            matchKeywords = listOf("car", "auto", "toyota", "honda", "bmw", "mercedes", "ford", "kia", "hyundai", "tesla", "sync"),
            tenBandGainsDb = listOf(2.0f, 1.0f, -2.5f, -3.0f, 0.5f, 2.0f, 2.5f, 2.0f, 1.5f, 1.0f),
            bassBoostStrength = 180,
            virtualizerStrength = 140
        ),
        HeadphoneAutoEqProfile(
            id = "studio_flat_ref",
            name = "Studio Flat Reference",
            brand = "Reference",
            subtitle = "Zero-coloration 0.0 dB mastering curve",
            matchKeywords = listOf("dac", "studio", "monitor", "reference"),
            tenBandGainsDb = List(10) { 0f },
            bassBoostStrength = 0,
            virtualizerStrength = 0
        )
    )

    fun findById(id: String?): HeadphoneAutoEqProfile? =
        if (id.isNullOrBlank()) null else profiles.firstOrNull { it.id == id }

    fun findBestMatchForDeviceName(deviceName: String?): HeadphoneAutoEqProfile? {
        if (deviceName.isNullOrBlank()) return null
        val lower = deviceName.lowercase()
        return profiles.firstOrNull { profile ->
            profile.matchKeywords.any { kw -> kw in lower }
        }
    }
}
