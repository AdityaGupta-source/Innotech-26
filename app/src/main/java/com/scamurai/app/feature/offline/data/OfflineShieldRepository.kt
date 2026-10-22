package com.scamurai.app.feature.offline.data

import android.content.Context
import android.content.SharedPreferences
import android.location.Location
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class OfflineShieldRepository(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    private val offlineDir: File by lazy {
        File(context.filesDir, "offline_shield").apply {
            if (!exists()) mkdirs()
        }
    }

    // Comprehensive offline safety database for Indian travel hubs
    val allRegions: List<DestinationRegion> = listOf(
        DestinationRegion(
            id = "maharashtra_mumbai",
            stateName = "Maharashtra",
            regionTitle = "Mumbai & Western Maharashtra",
            description = "Coastal mega-city and historical fort circuit. High transit hub with commuter networks.",
            centerLatitude = 18.9220,
            centerLongitude = 72.8347,
            boundingBox = GeoBoundingBox(minLat = 18.5, maxLat = 20.0, minLon = 72.5, maxLon = 74.0),
            supportedLanguages = listOf(
                RegionalLanguage("mr", "Marathi (मराठी)", "मराठी", isPrimary = true),
                RegionalLanguage("hi", "Hindi (हिन्दी)", "हिन्दी", isPrimary = false),
                RegionalLanguage("en", "English", "English", isPrimary = false),
            ),
            emergencyContacts = listOf(
                "Tourist Police Booth (Gateway of India): +91 22 2282 1218",
                "Mumbai Police Control Room: 100 / 112",
                "Women's Helpline: 1091",
                "Railway Police Helpline (Local Trains): 1512",
            ),
            scamAdvisories = listOf(
                "Taxi/Auto Refusal & Rigged Meters: At CSMT & airport, insist on prepaid booths or ride-hailing apps.",
                "Fake Pearl & Gem Sellers: Colaba Causeway vendors claim cultured pearls; verify with laboratory certificates.",
                "Harbour Boat Touts: Elephanta Caves ferry tickets must be purchased only at official MTDC counters.",
                "Unauthorized Tour Guides: Check for official Ministry of Tourism guide badge before hiring.",
            ),
            markers = listOf(
                SafetyMarker("Gateway Tourist Police Post", "Verified police desk with English & Marathi officers", 18.9220, 72.8347, "police"),
                SafetyMarker("Colaba Police Station", "24/7 emergency response & tourist complaint cell", 18.9150, 72.8270, "police"),
                SafetyMarker("MTDC Tourist Counter CSMT", "Government tourism desk & prepaid taxi assistance", 18.9400, 72.8353, "verified_desk"),
                SafetyMarker("St. George Hospital", "24/7 Government Trauma Center near Fort area", 18.9395, 72.8368, "hospital"),
            ),
            versionHash = "v1.3-mh-20261022"
        ),
        DestinationRegion(
            id = "jammu_kashmir",
            stateName = "Jammu & Kashmir",
            regionTitle = "Kashmir Valley & Srinagar",
            description = "High-altitude craft, lake, and mountain resort destination with regulated artisan standards.",
            centerLatitude = 34.0837,
            centerLongitude = 74.7973,
            boundingBox = GeoBoundingBox(minLat = 33.5, maxLat = 34.8, minLon = 74.2, maxLon = 75.6),
            supportedLanguages = listOf(
                RegionalLanguage("ur", "Urdu (اردو)", "اردو", isPrimary = true),
                RegionalLanguage("hi", "Hindi (हिन्दी)", "हिन्दी", isPrimary = false),
                RegionalLanguage("en", "English", "English", isPrimary = false),
            ),
            emergencyContacts = listOf(
                "Tourist Police Srinagar: +91 194 245 0045",
                "Dal Lake Patrol Desk: +91 194 247 2878",
                "J&K Tourism Helpline: 1800 103 1070",
                "National Emergency: 112",
            ),
            scamAdvisories = listOf(
                "Fake Pashmina Shawls: Synthetic viscose/nylon sold as pure Cashmere. Mandatory: ask for GI micro-QR tag.",
                "Unregistered Shikaras: Verify official government registration number on the boat prow.",
                "Saffron Adulteration: Dyed corn silk sold as Mongra saffron. Look for official FSSAI seal and cold water color test.",
                "Pony Ride Overcharging: Demand government tariff card issued by Gulmarg/Pahalgam Development Authority.",
            ),
            markers = listOf(
                SafetyMarker("Tourist Police Headquarters Srinagar", "TRC Ground, Srinagar. 24/7 helpline & dispute resolution", 34.0725, 74.8210, "police"),
                SafetyMarker("Dal Lake Police Post", "Nehru Park floating police outpost", 34.0850, 74.8390, "police"),
                SafetyMarker("Directorate of Handicrafts Desk", "Official testing laboratory for Pashmina GI certification", 34.0820, 74.8100, "verified_desk"),
                SafetyMarker("SMHS Hospital", "State referral hospital & 24/7 emergency care", 34.0880, 74.7990, "hospital"),
            ),
            versionHash = "v1.2-jk-20261022"
        ),
        DestinationRegion(
            id = "delhi_ncr",
            stateName = "Delhi NCR",
            regionTitle = "National Capital Region",
            description = "Central heritage, market, and transportation nexus. Major railway and airport entry point.",
            centerLatitude = 28.6139,
            centerLongitude = 77.2090,
            boundingBox = GeoBoundingBox(minLat = 28.3, maxLat = 28.9, minLon = 76.8, maxLon = 77.5),
            supportedLanguages = listOf(
                RegionalLanguage("hi", "Hindi (हिन्दी)", "हिन्दी", isPrimary = true),
                RegionalLanguage("ur", "Urdu (اردو)", "اردو", isPrimary = false),
                RegionalLanguage("en", "English", "English", isPrimary = false),
            ),
            emergencyContacts = listOf(
                "Delhi Tourist Police (Paharganj / New Delhi Stn): +91 11 2336 0000",
                "Delhi Police PCR: 112 / 100",
                "Airport Prepaid Taxi Complaint Cell: +91 11 2565 6064",
                "Women's Safety Helpline: 1091",
            ),
            scamAdvisories = listOf(
                "Fake Government Travel Agencies: Touts around New Delhi Station claim hotels are closed due to unrest.",
                "Airport Taxi Detour Scams: Drivers falsely claim your hotel burned down; do not let them take you to substitute agencies.",
                "Rigged Auto Meters: Insist on metered fare or official Delhi Police Prepaid Auto Booth.",
                "Monument Entry Scams: Only purchase monument tickets through the official Archaeological Survey of India (ASI) portal.",
            ),
            markers = listOf(
                SafetyMarker("Connaught Place Tourist Police Post", "Palika Bazaar entry, Connaught Place", 28.6315, 77.2185, "police"),
                SafetyMarker("New Delhi Rly Station Tourist Desk", "Platform 1, Paharganj side. 24/7 official assistance", 28.6425, 77.2200, "verified_desk"),
                SafetyMarker("IGI Airport Police Station", "Terminal 3 Arrival Forecourt", 28.5562, 77.0999, "police"),
                SafetyMarker("Dr. Ram Manohar Lohia Hospital", "Central Delhi 24/7 Emergency", 28.6250, 77.2005, "hospital"),
            ),
            versionHash = "v1.4-dl-20261022"
        ),
        DestinationRegion(
            id = "rajasthan_jaipur",
            stateName = "Rajasthan",
            regionTitle = "Jaipur & Golden Triangle",
            description = "Heritage palaces, forts, and traditional gemstone, textile, and handicrafts bazaars.",
            centerLatitude = 26.9124,
            centerLongitude = 75.7873,
            boundingBox = GeoBoundingBox(minLat = 26.5, maxLat = 27.5, minLon = 75.3, maxLon = 76.5),
            supportedLanguages = listOf(
                RegionalLanguage("hi", "Hindi (हिन्दी)", "हिन्दी", isPrimary = true),
                RegionalLanguage("gu", "Gujarati (ગુજરાતી)", "ગુજરાતી", isPrimary = false),
                RegionalLanguage("en", "English", "English", isPrimary = false),
            ),
            emergencyContacts = listOf(
                "Rajasthan Tourist Police: +91 141 220 3000",
                "Jaipur Police Control: 112",
                "Tourist Assistance Force (Hawa Mahal): +91 141 261 8862",
                "Women's Helpline: 1090",
            ),
            scamAdvisories = listOf(
                "Gemstone Export Scam: Strangers asking tourists to carry duty-free gems abroad with a promise of reimbursement.",
                "Bazaar Commission Touts: Auto drivers steer visitors to high-commission emporiums instead of artisan cooperatives.",
                "Block Print Fabric Imitations: Cheap chemical screen prints sold as natural Sanganeri vegetable dye blocks.",
                "Elephant Village / Camel Ride Touts: Insist on official tickets at Amer Fort ticketing office.",
            ),
            markers = listOf(
                SafetyMarker("Amer Fort Tourist Assistance Booth", "Amer Fort Main Gate, Jaipur", 26.9855, 75.8513, "police"),
                SafetyMarker("Hawa Mahal Tourist Assistance Post", "Badi Chaupar, Old City, Jaipur", 26.9239, 75.8267, "verified_desk"),
                SafetyMarker("Jaipur Junction Railway Police", "Platform 1, Tourist Assistance Cell", 26.9200, 75.7880, "police"),
                SafetyMarker("SMS Hospital Jaipur", "Premier public hospital with trauma center", 26.9030, 75.8160, "hospital"),
            ),
            versionHash = "v1.1-rj-20261022"
        ),
        DestinationRegion(
            id = "karnataka_bengaluru",
            stateName = "Karnataka",
            regionTitle = "Bengaluru & Southern Heritage",
            description = "Southern technology corridor, sandalwood, and silk handloom craft centers.",
            centerLatitude = 12.9716,
            centerLongitude = 77.5946,
            boundingBox = GeoBoundingBox(minLat = 12.5, maxLat = 13.5, minLon = 77.0, maxLon = 78.0),
            supportedLanguages = listOf(
                RegionalLanguage("kn", "Kannada (ಕನ್ನಡ)", "ಕನ್ನಡ", isPrimary = true),
                RegionalLanguage("ta", "Tamil (தமிழ்)", "தமிழ்", isPrimary = false),
                RegionalLanguage("hi", "Hindi (हिन्दी)", "हिन्दी", isPrimary = false),
                RegionalLanguage("en", "English", "English", isPrimary = false),
            ),
            emergencyContacts = listOf(
                "Bengaluru City Police: 112",
                "Tourist Advisory Cell (KSTDC): +91 80 4334 4334",
                "Traffic Police Helpline: 1095",
                "Women Helpline: 1091",
            ),
            scamAdvisories = listOf(
                "Fake Sandalwood Products: Synthetic perfumed sawdust. Look for official KSDL (Karnataka Soaps & Detergents) seals.",
                "Mysore Silk Counterfeits: Polyester blended sarees without Silk Mark hologram. Look for Silk Mark tag.",
                "Tech Support & Travel Booking Touts: Only use registered counters for airport transit.",
            ),
            markers = listOf(
                SafetyMarker("Vidhana Soudha Police Post", "Ambedkar Veedhi, Bengaluru", 12.9790, 77.5910, "police"),
                SafetyMarker("KSTDC Central Tourist Office", "Badami House, NR Square, Bengaluru", 12.9650, 77.5850, "verified_desk"),
                SafetyMarker("Majestic Bus Stand Police Station", "Kempegowda Bus Station transit hub", 12.9770, 77.5710, "police"),
                SafetyMarker("Bowring & Lady Curzon Hospital", "Shivajinagar 24/7 Emergency Care", 12.9830, 77.6030, "hospital"),
            ),
            versionHash = "v1.1-ka-20261022"
        ),
        DestinationRegion(
            id = "goa_coastal",
            stateName = "Goa",
            regionTitle = "Goa Coastal & Heritage",
            description = "Beach tourism, water sports, and Portuguese colonial architectural heritage circuit.",
            centerLatitude = 15.4909,
            centerLongitude = 73.8278,
            boundingBox = GeoBoundingBox(minLat = 15.0, maxLat = 15.8, minLon = 73.7, maxLon = 74.3),
            supportedLanguages = listOf(
                RegionalLanguage("mr", "Marathi (मराठी)", "मराठी", isPrimary = true),
                RegionalLanguage("hi", "Hindi (हिन्दी)", "हिन्दी", isPrimary = false),
                RegionalLanguage("en", "English", "English", isPrimary = false),
            ),
            emergencyContacts = listOf(
                "Goa Tourist Police: +91 832 242 6363",
                "Goa Police Emergency: 112",
                "Drishti Marine Beach Lifesavers: +91 832 241 1111",
                "Women Helpline: 1091",
            ),
            scamAdvisories = listOf(
                "Scooter Rental Deposit Scams: Renters claim pre-existing scratches; photograph every inch before riding.",
                "Uncertified Water Sports: Operators lack mandatory life vests and state safety certification.",
                "Spurious Spice Farm Touts: Insist on government-approved organic spice plantation tours.",
            ),
            markers = listOf(
                SafetyMarker("Calangute Tourist Police Station", "Calangute Beach Road, North Goa", 15.5410, 73.7550, "police"),
                SafetyMarker("Panaji Police Headquarters", "Altinho, Panaji", 15.4950, 73.8220, "police"),
                SafetyMarker("GTDC Tourist Information Counter", "Paryatan Bhavan, Patto, Panaji", 15.4980, 73.8340, "verified_desk"),
                SafetyMarker("Goa Medical College Hospital", "Bambolim 24/7 Emergency & Trauma", 15.4600, 73.8560, "hospital"),
            ),
            versionHash = "v1.2-ga-20261022"
        ),
        DestinationRegion(
            id = "uttar_pradesh_agra",
            stateName = "Uttar Pradesh",
            regionTitle = "Agra & Taj Mahal",
            description = "Mughal architecture, UNESCO World Heritage monuments, and Agra stone-inlay craftsmanship.",
            centerLatitude = 27.1751,
            centerLongitude = 78.0421,
            boundingBox = GeoBoundingBox(minLat = 27.10, maxLat = 27.25, minLon = 77.95, maxLon = 78.15),
            supportedLanguages = listOf(
                RegionalLanguage("hi", "Hindi (हिन्दी)", "हिन्दी", isPrimary = true),
                RegionalLanguage("ur", "Urdu (اردو)", "اردو", isPrimary = false),
                RegionalLanguage("en", "English", "English", isPrimary = false),
            ),
            emergencyContacts = listOf(
                "Taj Mahal Tourist Police Post: +91 562 242 1204",
                "UP Police Control: 112",
                "Agra Cantt Railway Assistance: +91 562 242 1220",
                "Women Safety Helpline: 1090",
            ),
            scamAdvisories = listOf(
                "Marble Replica Scam: Soapstone/alabaster sold as pure Makrana marble with fake semi-precious inlay.",
                "Fake ASI Entry Tickets: Only book tickets on the official Archaeological Survey of India (ASI) website.",
                "High-Commission Emporium Touts: Auto and cab drivers take tourists to shops paying up to 50% commission.",
                "Unauthorized Tour Guides: Always ask for the official Ministry of Tourism guide identity card.",
            ),
            markers = listOf(
                SafetyMarker("Taj Mahal East Gate Police Post", "Taj East Gate entry. 24/7 tourist dispute booth", 27.1730, 78.0450, "police"),
                SafetyMarker("Agra Fort Tourist Assistance Cell", "Main Amar Singh Gate, Agra Fort", 27.1795, 78.0211, "verified_desk"),
                SafetyMarker("Agra Cantt Railway Tourist Desk", "Platform 1, Tourist Facilitation Counter", 27.1580, 77.9890, "police"),
                SafetyMarker("SN Medical College & Hospital", "Emergency & Trauma Centre, Hospital Road", 27.1870, 78.0120, "hospital"),
            ),
            versionHash = "v1.0-ag-20261022"
        ),
        DestinationRegion(
            id = "uttar_pradesh_varanasi",
            stateName = "Uttar Pradesh",
            regionTitle = "Varanasi & Ancient Ghats",
            description = "Sacred ghats, Banarasi handloom weaving clusters, and Ganga Aarti pilgrimage corridor.",
            centerLatitude = 25.3176,
            centerLongitude = 82.9739,
            boundingBox = GeoBoundingBox(minLat = 25.25, maxLat = 25.38, minLon = 82.92, maxLon = 83.05),
            supportedLanguages = listOf(
                RegionalLanguage("hi", "Hindi (हिन्दी)", "हिन्दी", isPrimary = true),
                RegionalLanguage("bn", "Bengali (বাংলা)", "বাংলা", isPrimary = false),
                RegionalLanguage("en", "English", "English", isPrimary = false),
            ),
            emergencyContacts = listOf(
                "Varanasi Tourist Police (Dashashwamedh): +91 542 250 8077",
                "Police Emergency: 112",
                "Kashi Vishwanath Temple Helpdesk: 1800 180 5500",
                "Ganga River Patrol: +91 542 227 5000",
            ),
            scamAdvisories = listOf(
                "Boat Ride Overcharging: Insist on government-approved rate charts displayed at Dashashwamedh Ghat.",
                "Synthetic Banarasi Silk Saree Scam: Synthetic polyester sold as pure Katan silk. Demand Silk Mark tag.",
                "Cremation Ghat Photography 'Donations': Street touts demand fake wood donation fees at Manikarnika Ghat.",
            ),
            markers = listOf(
                SafetyMarker("Dashashwamedh Tourist Police Booth", "Main Ghat entry, Dashashwamedh Road", 25.3080, 83.0105, "police"),
                SafetyMarker("Godowlia Tourist Facilitation Post", "Godowlia Crossing, pedestrian corridor", 25.3100, 83.0060, "verified_desk"),
                SafetyMarker("Varanasi Cantt Railway Tourist Cell", "Platform 1, 24/7 passenger assistance", 25.3280, 82.9860, "police"),
                SafetyMarker("BHU Sir Sunderlal Hospital", "Banaras Hindu University, Trauma Centre", 25.2750, 82.9980, "hospital"),
            ),
            versionHash = "v1.0-vn-20261022"
        ),
        DestinationRegion(
            id = "kerala_kochi",
            stateName = "Kerala",
            regionTitle = "Kochi & Kerala Backwaters",
            description = "Colonial spice trade port, Chinese fishing nets, and backwater boat transit corridors.",
            centerLatitude = 9.9312,
            centerLongitude = 76.2673,
            boundingBox = GeoBoundingBox(minLat = 9.85, maxLat = 10.05, minLon = 76.20, maxLon = 76.35),
            supportedLanguages = listOf(
                RegionalLanguage("ml", "Malayalam (മലയാളം)", "മലയാളം", isPrimary = true),
                RegionalLanguage("en", "English", "English", isPrimary = false),
                RegionalLanguage("hi", "Hindi (हिन्दी)", "हिन्दी", isPrimary = false),
            ),
            emergencyContacts = listOf(
                "Kochi Tourist Police: +91 484 221 5400",
                "Kerala Police Control: 112",
                "Coastal Police Station: +91 484 221 7200",
                "Kerala Tourism DTPC Help: +91 484 236 7334",
            ),
            scamAdvisories = listOf(
                "Spurious Ayurvedic Spices Scam: Adulterated spices and unlicensed massage clinics; look for Olive Leaf accreditation.",
                "Backwater Houseboat Middlemen: Unlicensed touts at jetty; verify official DTPC registration certificate on boat.",
                "Unauthorized Kathakali Ticket Vendors: Purchase tickets directly at certified cultural centres in Fort Kochi.",
            ),
            markers = listOf(
                SafetyMarker("Fort Kochi Tourist Police Post", "Vasco da Gama Square, Fort Kochi", 9.9670, 76.2440, "police"),
                SafetyMarker("DTPC Information Counter", "Marine Drive Walkway, Ernakulam", 9.9800, 76.2750, "verified_desk"),
                SafetyMarker("Ernakulam South Railway Police", "Station Road, Ernakulam Junction", 9.9690, 76.2890, "police"),
                SafetyMarker("Ernakulam General Hospital", "Hospital Road, 24/7 Trauma Care", 9.9750, 76.2810, "hospital"),
            ),
            versionHash = "v1.0-kl-20261022"
        ),
        DestinationRegion(
            id = "punjab_amritsar",
            stateName = "Punjab",
            regionTitle = "Amritsar & Golden Temple",
            description = "Spiritual hub, historic Jallianwala Bagh, and Attari-Wagah border ceremonial corridor.",
            centerLatitude = 31.6200,
            centerLongitude = 74.8765,
            boundingBox = GeoBoundingBox(minLat = 31.55, maxLat = 31.70, minLon = 74.80, maxLon = 74.95),
            supportedLanguages = listOf(
                RegionalLanguage("pa", "Punjabi (ਪੰਜਾਬੀ)", "ਪੰਜਾਬੀ", isPrimary = true),
                RegionalLanguage("hi", "Hindi (हिन्दी)", "हिन्दी", isPrimary = false),
                RegionalLanguage("en", "English", "English", isPrimary = false),
            ),
            emergencyContacts = listOf(
                "Amritsar Tourist Police: +91 183 254 0000",
                "Punjab Police Control: 112",
                "Golden Temple Information Office: +91 183 255 3957",
                "Women Helpline: 1091",
            ),
            scamAdvisories = listOf(
                "Attari-Wagah Border Taxi Scam: Touts claim Wagah ceremony requires paid VIP tickets; seating is strictly free.",
                "Synthetic Phulkari Dupattas: Factory prints sold as handmade Phulkari needlework. Look for artisan GI tag.",
                "Unauthorized Luggage Lockers: Use only official SGPC cloak rooms at Golden Temple complexes.",
            ),
            markers = listOf(
                SafetyMarker("Golden Temple Police Booth", "Heritage Street, Ghanta Ghar entry", 31.6210, 74.8770, "police"),
                SafetyMarker("Jallianwala Bagh Tourist Desk", "Main heritage plaza entry", 31.6205, 74.8800, "verified_desk"),
                SafetyMarker("Amritsar Junction Railway Police", "Platform 1, Tourist Assistance Cell", 31.6340, 74.8650, "police"),
                SafetyMarker("Sri Guru Ram Das Hospital", "Mehta Road, 24/7 Emergency", 31.6420, 74.9020, "hospital"),
            ),
            versionHash = "v1.0-pb-20261022"
        )
    )

    val defaultAllIndiaRegion: DestinationRegion = DestinationRegion(
        id = "india_national",
        stateName = "India National",
        regionTitle = "All-India Safety Essentials",
        description = "Nationwide safety protocols, consumer rights guidelines, and official verification standards.",
        centerLatitude = 20.5937,
        centerLongitude = 78.9629,
        boundingBox = GeoBoundingBox(minLat = 8.0, maxLat = 37.0, minLon = 68.0, maxLon = 97.0),
        supportedLanguages = listOf(
            RegionalLanguage("hi", "Hindi (हिन्दी)", "हिन्दी", isPrimary = true),
            RegionalLanguage("mr", "Marathi (मराठी)", "मराठी", isPrimary = false),
            RegionalLanguage("bn", "Bengali (বাংলা)", "বাংলা", isPrimary = false),
            RegionalLanguage("gu", "Gujarati (ગુજરાતી)", "ગુજરાતી", isPrimary = false),
            RegionalLanguage("kn", "Kannada (ಕನ್ನಡ)", "ಕನ್ನಡ", isPrimary = false),
            RegionalLanguage("ta", "Tamil (தமிழ்)", "தமிழ்", isPrimary = false),
            RegionalLanguage("te", "Telugu (తెలుగు)", "తెలుగు", isPrimary = false),
            RegionalLanguage("ur", "Urdu (اردو)", "اردو", isPrimary = false),
            RegionalLanguage("en", "English", "English", isPrimary = false),
        ),
        emergencyContacts = listOf(
            "National Emergency Number: 112",
            "National Tourist Helpline (24/7 Multi-language): 1363",
            "National Consumer Helpline: 1915",
            "Railway Protection Force (RPF): 139",
            "Cyber Fraud Reporting Portal: 1930",
        ),
        scamAdvisories = listOf(
            "Fake QR Code Payment Trick: Scan-to-receive money scams at markets; QR codes only deduct funds.",
            "Counterfeit Government Hallmarks: Hallmarking is verified exclusively via the official BIS CARE mobile app.",
            "Tourist Taxi Overcharging: Demand use of digital meters or state prepaid counters.",
        ),
        markers = listOf(
            SafetyMarker("National Emergency Support 112", "Nationwide police, fire, ambulance integration", 20.5937, 78.9629, "police"),
            SafetyMarker("Ministry of Tourism Helpline 1363", "24/7 guidance in 12 languages", 28.6139, 77.2090, "verified_desk"),
        ),
        versionHash = "v1.0-all-india-20261022"
    )

    fun resolveRegionFromLocation(location: Location): DestinationRegion {
        for (region in allRegions) {
            if (region.boundingBox.contains(location.latitude, location.longitude)) {
                return region
            }
        }
        // If not in a specific predefined tourist cluster, find closest center
        return allRegions.minByOrNull { region ->
            val dist = FloatArray(1)
            Location.distanceBetween(
                location.latitude, location.longitude,
                region.centerLatitude, region.centerLongitude,
                dist
            )
            dist[0]
        } ?: defaultAllIndiaRegion
    }

    fun isOfflineCapabilityEnabled(): Boolean {
        return prefs.getBoolean(KEY_OFFLINE_ENABLED, true)
    }

    fun setOfflineCapabilityEnabled(enabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_OFFLINE_ENABLED, enabled)
            .putBoolean(KEY_USER_DECIDED, true)
            .apply()
    }

    fun hasUserDecided(): Boolean {
        return prefs.getBoolean(KEY_USER_DECIDED, true)
    }

    fun getStoredRegion(): DestinationRegion? {
        val regionId = prefs.getString(KEY_ACTIVE_REGION_ID, null) ?: return null
        if (regionId == "user_gps_current" || regionId == "user_custom_location") {
            try {
                val file = File(offlineDir, "region_$regionId.json")
                if (file.exists()) {
                    val json = JSONObject(file.readText())
                    val lat = json.optDouble("lat", 28.6139)
                    val lon = json.optDouble("lon", 77.2090)
                    val isCustomLocation = regionId == "user_custom_location"
                    return DestinationRegion(
                        id = regionId,
                        stateName = json.optString("state", if (isCustomLocation) "Custom location" else "My Current Location"),
                        regionTitle = json.optString("title", if (isCustomLocation) "Selected location" else "My Location Area"),
                        description = json.optString(
                            "description",
                            if (isCustomLocation) "Custom location selected manually." else "Live local radius centered on your GPS position."
                        ),
                        centerLatitude = lat,
                        centerLongitude = lon,
                        boundingBox = GeoBoundingBox(
                            minLat = lat - 0.20,
                            maxLat = lat + 0.20,
                            minLon = lon - 0.20,
                            maxLon = lon + 0.20
                        ),
                        supportedLanguages = listOf(
                            RegionalLanguage("hi", "Hindi (हिन्दी)", "हिन्दी", isPrimary = true),
                            RegionalLanguage("en", "English", "English", isPrimary = false)
                        ),
                        emergencyContacts = listOf("Emergency Police / Ambulance: 112", "National Tourist Helpline: 1363"),
                        scamAdvisories = listOf(
                            "Auto/Cab Meter Check: Ensure driver turns on digital meter before starting journey.",
                            "UPI/QR Code Scam: Never enter your UPI PIN to receive money."
                        ),
                        markers = listOf(
                            SafetyMarker(
                                if (isCustomLocation) "Selected location" else "You are here",
                                if (isCustomLocation) "Chosen manually by you" else "Your detected GPS / network location",
                                lat,
                                lon,
                                if (isCustomLocation) "selected_location" else "current_location"
                            )
                        ),
                        versionHash = json.optString("versionHash", if (isCustomLocation) "user-custom" else "user-gps")
                    )
                }
            } catch (_: Exception) {}
        }
        return allRegions.find { it.id == regionId } ?: defaultAllIndiaRegion
    }

    fun saveStoredRegion(region: DestinationRegion) {
        prefs.edit().putString(KEY_ACTIVE_REGION_ID, region.id).apply()
        // Save local JSON backup to internal filesDir
        try {
            val json = JSONObject().apply {
                put("id", region.id)
                put("state", region.stateName)
                put("title", region.regionTitle)
                put("description", region.description)
                put("lat", region.centerLatitude)
                put("lon", region.centerLongitude)
                put("versionHash", region.versionHash)
                put("contacts", JSONArray(region.emergencyContacts))
                put("advisories", JSONArray(region.scamAdvisories))
            }
            File(offlineDir, "region_${region.id}.json").writeText(json.toString())
        } catch (_: Exception) {}
    }

    fun isMapDownloaded(regionId: String? = null): Boolean {
        val targetId = regionId ?: getStoredRegion()?.id ?: "delhi_ncr"
        return prefs.getBoolean(KEY_MAP_DOWNLOADED + "_" + targetId, false)
    }

    fun setMapDownloaded(downloaded: Boolean) {
        val targetId = getStoredRegion()?.id ?: "delhi_ncr"
        setMapDownloaded(targetId, downloaded)
    }

    fun setMapDownloaded(regionId: String, downloaded: Boolean) {
        prefs.edit().putBoolean(KEY_MAP_DOWNLOADED + "_" + regionId, downloaded).apply()
    }

    fun getLastSyncTimestamp(): Long {
        return prefs.getLong(KEY_LAST_SYNC_TS, 0L)
    }

    fun setLastSyncTimestamp(ts: Long) {
        prefs.edit().putLong(KEY_LAST_SYNC_TS, ts).apply()
    }

    fun getLastSyncStatus(): String {
        return prefs.getString(KEY_LAST_SYNC_STATUS, "Never synchronized") ?: "Never synchronized"
    }

    fun setLastSyncStatus(status: String) {
        prefs.edit().putString(KEY_LAST_SYNC_STATUS, status).apply()
    }

    /**
     * Incremental sync comparison:
     * Compares local manifest version hash against remote version hash.
     * Returns true if changed, without touching unchanged models or map files.
     */
    fun performIncrementalSync(region: DestinationRegion): SyncResult {
        val localVersion = prefs.getString("version_${region.id}", "")
        val remoteVersion = region.versionHash

        if (localVersion == remoteVersion) {
            // Already up to date! Do NOT redownload map or language models
            val now = System.currentTimeMillis()
            setLastSyncTimestamp(now)
            setLastSyncStatus("Up to date (no changes)")
            return SyncResult(isUpdated = false, message = "Everything is up to date.")
        }

        // Newer version detected: update metadata and destination advisories incrementally
        prefs.edit().putString("version_${region.id}", remoteVersion).apply()
        saveStoredRegion(region)

        val now = System.currentTimeMillis()
        setLastSyncTimestamp(now)
        setLastSyncStatus("Synchronized successfully")
        return SyncResult(isUpdated = true, message = "Updated to version ${region.versionHash} without redownloading maps or language models.")
    }

    data class SyncResult(val isUpdated: Boolean, val message: String)

    companion object {
        private const val PREFERENCES_NAME = "scamurai_offline_shield_prefs"
        private const val KEY_OFFLINE_ENABLED = "offline_capability_enabled"
        private const val KEY_USER_DECIDED = "offline_user_decided"
        private const val KEY_ACTIVE_REGION_ID = "active_region_id"
        private const val KEY_MAP_DOWNLOADED = "offline_map_downloaded"
        private const val KEY_LAST_SYNC_TS = "last_sync_timestamp"
        private const val KEY_LAST_SYNC_STATUS = "last_sync_status"
    }
}
