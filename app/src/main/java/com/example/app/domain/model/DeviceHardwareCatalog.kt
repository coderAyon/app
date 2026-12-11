package com.example.app.domain.model

enum class PhoneCameraStyle {
    SAMSUNG_PILL,
    SAMSUNG_STACK,
    SAMSUNG_ULTRA,
    XIAOMI_DUAL,
    REDMI_SQUARE,
    PIXEL_VISOR,
    CIRCLE_HALO,
    REALME_DUAL,
    IPHONE_SINGLE,
    IPHONE_DUAL,
    IPHONE_VERTICAL_DUAL,
    IPHONE_PRO,
    MODERN_DUAL
}

enum class PhoneFrontStyle {
    PUNCH_HOLE,
    WATERDROP,
    BEZEL,
    NOTCH,
    ISLAND
}

enum class PhoneFinishPalette(
    val id: String,
    val label: String,
    val backTopHex: Long,
    val backBottomHex: Long,
    val screenTopHex: Long,
    val screenMidHex: Long,
    val screenBottomHex: Long
) {
    LAVENDER_MINT(
        id = "LAVENDER_MINT",
        label = "Aurora Mint",
        backTopHex = 0xFFEAF3EC,
        backBottomHex = 0xFFD9E6DC,
        screenTopHex = 0xFF8EC5FC,
        screenMidHex = 0xFF9E8CFF,
        screenBottomHex = 0xFF6B7CFF
    ),
    GLACIER_BLUE(
        id = "GLACIER_BLUE",
        label = "Glacier Blue",
        backTopHex = 0xFFE2ECF7,
        backBottomHex = 0xFFC5D8EC,
        screenTopHex = 0xFF38BDF8,
        screenMidHex = 0xFF6366F1,
        screenBottomHex = 0xFF1E3A8A
    ),
    MIDNIGHT(
        id = "MIDNIGHT",
        label = "Obsidian",
        backTopHex = 0xFF3A4152,
        backBottomHex = 0xFF232834,
        screenTopHex = 0xFF4F46E5,
        screenMidHex = 0xFF14B8A6,
        screenBottomHex = 0xFF0F172A
    ),
    SUNSET_ROSE(
        id = "SUNSET_ROSE",
        label = "Soft Rose",
        backTopHex = 0xFFF3E2E8,
        backBottomHex = 0xFFE2C9D4,
        screenTopHex = 0xFFFB7185,
        screenMidHex = 0xFFA855F7,
        screenBottomHex = 0xFF4338CA
    ),
    SAGE_GREEN(
        id = "SAGE_GREEN",
        label = "Sage Emerald",
        backTopHex = 0xFFDDEEE4,
        backBottomHex = 0xFFBDD8C9,
        screenTopHex = 0xFF34D399,
        screenMidHex = 0xFF0EA5E9,
        screenBottomHex = 0xFF065F46
    );

    companion object {
        fun fromIdOrNull(id: String): PhoneFinishPalette? {
            if (id.isBlank()) return null
            return entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }
        }
    }
}

data class ResolvedPhoneProfile(
    val displayTitle: String,
    val productName: String,
    val modelName: String,
    val shortShieldId: String,
    val androidVersionLabel: String,
    val cameraStyle: PhoneCameraStyle,
    val finishPalette: PhoneFinishPalette,
    val frontStyle: PhoneFrontStyle = PhoneFrontStyle.PUNCH_HOLE
)

object DeviceHardwareCatalog {

    private val SAMSUNG_MODEL_MAP = listOf(
        "SM-A505" to "Galaxy A50",
        "SM-A366" to "Galaxy A36 5G",
        "SM-A566" to "Galaxy A56 5G",
        "SM-A556" to "Galaxy A55 5G",
        "SM-A546" to "Galaxy A54 5G",
        "SM-A356" to "Galaxy A35 5G",
        "SM-A346" to "Galaxy A34 5G",
        "SM-A256" to "Galaxy A25 5G",
        "SM-A166" to "Galaxy A16 5G",
        "SM-A165" to "Galaxy A16",
        "SM-A156" to "Galaxy A15 5G",
        "SM-A155" to "Galaxy A15",
        "SM-S938" to "Galaxy S25 Ultra",
        "SM-S936" to "Galaxy S25+",
        "SM-S931" to "Galaxy S25",
        "SM-S928" to "Galaxy S24 Ultra",
        "SM-S926" to "Galaxy S24+",
        "SM-S921" to "Galaxy S24",
        "SM-S918" to "Galaxy S23 Ultra",
        "SM-S916" to "Galaxy S23+",
        "SM-S911" to "Galaxy S23",
        "SM-S721" to "Galaxy S24 FE",
        "SM-S711" to "Galaxy S23 FE",
        "SM-M356" to "Galaxy M35 5G",
        "SM-M346" to "Galaxy M34 5G"
    )

    private val XIAOMI_MODEL_MAP = listOf(
        "MI A2 LITE" to "Mi A2 Lite",
        "MI A2" to "Mi A2",
        "M1804D2SG" to "Mi A2",
        "M1804D2SI" to "Mi A2",
        "MI A3" to "Mi A3",
        "MI A1" to "Mi A1",
        "2312DRA50" to "Redmi Note 13 Pro 5G",
        "23129RAA4" to "Redmi Note 13",
        "23021RAAEG" to "Redmi Note 12",
        "2201117TY" to "Redmi Note 11"
    )

    private val iphoneGeneration = Regex("""\biphone\s*(\d{1,2})([a-z]?)\b(?!,)""")
    private val realme12Pro = Regex("""\brealme\s*12\s*pro\b|\brmx384[0-3]\b""")
    private val samsungExposedLenses = Regex("""\bgalaxy\s*(?:s2[3-6]|a[35][45])\b""")
    private val samsungWaterdrop = Regex("""\bgalaxy\s*(?:a50s?|a1[2356]|a2[2456]|a3[234])\b""")

    fun resolveProfile(
        childDeviceId: String,
        deviceName: String,
        manufacturer: String = "",
        model: String = "",
        explicitProductName: String = "",
        explicitFinish: String = "",
        androidVersion: String = "",
        brand: String = ""
    ): ResolvedPhoneProfile {
        val cleanTitle = deviceName.trim().ifBlank { "Child Phone" }
        val cleanModel = formatDisplayModelName(model, manufacturer)
        val resolvedProduct = explicitProductName.trim().ifBlank {
            resolveProductName(
                manufacturer = manufacturer,
                model = model,
                deviceName = cleanTitle,
                brand = brand
            )
        }
        val effectiveModel = cleanModel.ifBlank {
            inferFallbackModelCode(productName = resolvedProduct, deviceName = cleanTitle)
        }

        val productFromHardware = resolveProductName(manufacturer, model, brand = brand)
        val hardware = "$manufacturer $brand $cleanModel $productFromHardware".lowercase()
        val labels = "$resolvedProduct $cleanTitle".lowercase()
        val signature = if (cleanModel.isNotBlank() && inferCameraStyle(hardware) != null) hardware else "$hardware $labels"
        val cameraStyle = inferCameraStyle(signature) ?: PhoneCameraStyle.MODERN_DUAL
        val finishPalette = PhoneFinishPalette.fromIdOrNull(explicitFinish)
            ?: inferDefaultPalette(signature, childDeviceId, cleanModel)

        return ResolvedPhoneProfile(
            displayTitle = cleanTitle,
            productName = resolvedProduct,
            modelName = effectiveModel,
            shortShieldId = formatShortShieldId(childDeviceId),
            androidVersionLabel = if (androidVersion.isNotBlank()) "Android $androidVersion" else "Android",
            cameraStyle = cameraStyle,
            finishPalette = finishPalette,
            frontStyle = inferFrontStyle(signature, cameraStyle)
        )
    }

    private fun formatDisplayModelName(model: String, manufacturer: String): String {
        val raw = model.trim()
        if (raw.isBlank()) return ""
        if (raw.startsWith("sdk_gphone", ignoreCase = true) ||
            raw.contains("Android SDK", ignoreCase = true)
        ) {
            return "Android Emulator"
        }
        return raw
    }

    fun resolveProductName(
        manufacturer: String,
        model: String,
        deviceName: String = "",
        brand: String = ""
    ): String {
        val upperModel = model.trim().uppercase()
        if (upperModel.isNotEmpty()) {
            if (upperModel.startsWith("SDK_GPHONE") || upperModel.contains("ANDROID SDK")) {
                return "Android Virtual Device"
            }
            for ((prefix, marketing) in SAMSUNG_MODEL_MAP) {
                if (upperModel.startsWith(prefix)) return marketing
            }
            for ((prefix, marketing) in XIAOMI_MODEL_MAP) {
                if (upperModel.startsWith(prefix)) return marketing
            }
            if (upperModel.startsWith("SM-")) {
                val series = extractSamsungSeries(upperModel)
                if (series != null) return series
            }
            if (model.contains("Pixel", ignoreCase = true) ||
                model.contains("Redmi", ignoreCase = true) ||
                model.contains("POCO", ignoreCase = true) ||
                model.contains("Galaxy", ignoreCase = true) ||
                model.contains("OnePlus", ignoreCase = true) ||
                model.contains("Nothing", ignoreCase = true) ||
                model.contains("Moto", ignoreCase = true) ||
                model.contains("Nokia", ignoreCase = true) ||
                model.contains("Infinix", ignoreCase = true) ||
                model.contains("TECNO", ignoreCase = true) ||
                model.contains("realme", ignoreCase = true) ||
                model.contains("Mi ", ignoreCase = true)
            ) {
                return model.trim()
            }
        }

        val inferredFromLabel = inferProductFromNickname(deviceName)
        if (inferredFromLabel != null) return inferredFromLabel

        val cleanBrand = brand.trim().replaceFirstChar { it.uppercase() }
        val cleanMaker = manufacturer.trim().replaceFirstChar { it.uppercase() }
        val displayMaker = if (cleanBrand.isNotBlank() && !cleanBrand.equals("Android", ignoreCase = true)) {
            cleanBrand
        } else {
            cleanMaker
        }
        val cleanModel = model.trim()
        return when {
            cleanModel.isNotBlank() && displayMaker.isNotBlank() &&
                !cleanModel.startsWith(displayMaker, ignoreCase = true) -> "$displayMaker $cleanModel"
            cleanModel.isNotBlank() -> cleanModel
            displayMaker.isNotBlank() -> "$displayMaker Smartphone"
            else -> "Android Smartphone"
        }
    }

    private fun extractSamsungSeries(upperModel: String): String? {
        val match = Regex("""SM-([ASMFE])(\d{2})""").find(upperModel) ?: return null
        val letter = match.groupValues[1]
        val digits = match.groupValues[2]
        return "Galaxy $letter$digits"
    }

    private fun inferProductFromNickname(deviceName: String): String? {
        val lower = deviceName.trim().lowercase()
        if (lower.isBlank()) return null

        val miMatch = Regex("""\bmi\s*a([123])(?:\s*(lite))?\b""").find(lower)
        if (miMatch != null) {
            val num = miMatch.groupValues[1]
            val lite = if (miMatch.groupValues[2].isNotBlank()) " Lite" else ""
            return "Mi A$num$lite"
        }

        val galaxyShort = Regex("""\b(?:galaxy\s*)?(a|s|m|f)(\d{2})\b""").find(lower)
        if (galaxyShort != null) {
            val series = galaxyShort.groupValues[1].uppercase()
            val num = galaxyShort.groupValues[2]
            return "Galaxy $series$num"
        }

        val pixelMatch = Regex("""\bpixel\s*(\d+[a-z]?(?:\s*pro)?)\b""").find(lower)
        if (pixelMatch != null) {
            val gen = pixelMatch.groupValues[1].replaceFirstChar { it.uppercase() }
            return "Pixel $gen"
        }

        val redmiMatch = Regex("""\bredmi(?:\s+note)?\s*(\d+[a-z]?(?:\s*pro)?)\b""").find(lower)
        if (redmiMatch != null) {
            return lower.substring(redmiMatch.range)
                .split(' ')
                .filter { it.isNotBlank() }
                .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
        }
        return null
    }

    private fun inferFallbackModelCode(productName: String, deviceName: String): String {
        val lower = "$productName $deviceName".lowercase()
        return when {
            lower.contains("a36") -> "SM-A366B"
            lower.contains("mi a2") -> "Mi A2"
            lower.contains("galaxy") -> productName
            else -> productName
        }
    }

    private fun inferCameraStyle(signature: String): PhoneCameraStyle? {
        val apple = iphoneGeneration.find(signature)
        val appleNumber = apple?.groupValues?.get(1)?.toIntOrNull()
        return when {
            signature.contains("iphone") -> when {
                signature.contains("iphone se") || (appleNumber ?: 0) in 5..8 ||
                    apple?.groupValues?.get(2) == "e" || signature.contains("iphone air") -> PhoneCameraStyle.IPHONE_SINGLE
                signature.contains("pro") -> PhoneCameraStyle.IPHONE_PRO
                appleNumber != null && appleNumber >= 16 -> PhoneCameraStyle.IPHONE_VERTICAL_DUAL
                else -> PhoneCameraStyle.IPHONE_DUAL
            }
            signature.contains("ultra") && signature.contains("galaxy") -> PhoneCameraStyle.SAMSUNG_ULTRA
            samsungExposedLenses.containsMatchIn(signature) -> PhoneCameraStyle.SAMSUNG_STACK
            signature.contains("samsung") || signature.contains("galaxy") || signature.contains("sm-") ||
                Regex("""\b[asmf]\d{2}\b""").containsMatchIn(signature) -> PhoneCameraStyle.SAMSUNG_PILL
            signature.contains("mi a1") || signature.contains("mi a2") || signature.contains("mi a3") -> PhoneCameraStyle.XIAOMI_DUAL
            signature.contains("xiaomi") || signature.contains("redmi") || signature.contains("poco") ||
                signature.contains("infinix") || signature.contains("tecno") -> PhoneCameraStyle.REDMI_SQUARE
            signature.contains("pixel") || signature.contains("google") -> PhoneCameraStyle.PIXEL_VISOR
            realme12Pro.containsMatchIn(signature) -> PhoneCameraStyle.CIRCLE_HALO
            signature.contains("realme") || signature.contains("rmx") -> PhoneCameraStyle.REALME_DUAL
            signature.contains("oneplus") ||
                signature.contains("oppo") || signature.contains("vivo") ||
                signature.contains("iqoo") ||
                signature.contains("cph") -> PhoneCameraStyle.CIRCLE_HALO
            else -> null
        }
    }

    private fun inferFrontStyle(signature: String, cameraStyle: PhoneCameraStyle): PhoneFrontStyle {
        if (signature.contains("iphone")) {
            val apple = iphoneGeneration.find(signature)
            val generation = apple?.groupValues?.get(1)?.toIntOrNull()
            return when {
                signature.contains("iphone se") || (generation ?: 0) in 5..8 -> PhoneFrontStyle.BEZEL
                apple?.groupValues?.get(2) == "e" -> PhoneFrontStyle.NOTCH
                (generation != null && generation >= 15) ||
                    (generation == 14 && cameraStyle == PhoneCameraStyle.IPHONE_PRO) ||
                    signature.contains("iphone air") -> PhoneFrontStyle.ISLAND
                else -> PhoneFrontStyle.NOTCH
            }
        }
        return when {
            samsungWaterdrop.containsMatchIn(signature) -> PhoneFrontStyle.WATERDROP
            signature.contains("mi a1") || signature.contains("mi a2") -> PhoneFrontStyle.BEZEL
            else -> PhoneFrontStyle.PUNCH_HOLE
        }
    }

    private fun inferDefaultPalette(
        signature: String,
        childDeviceId: String,
        cleanModel: String
    ): PhoneFinishPalette {
        if (signature.contains("a36")) return PhoneFinishPalette.LAVENDER_MINT
        if (signature.contains("mi a2")) return PhoneFinishPalette.GLACIER_BLUE
        if (signature.contains("pixel") || signature.contains("google")) return PhoneFinishPalette.SAGE_GREEN
        if (signature.contains("oneplus") || signature.contains("realme")) return PhoneFinishPalette.MIDNIGHT

        // Deterministic per-device finish across all newly added phones
        val seed = (childDeviceId.ifBlank { cleanModel.ifBlank { signature } }).hashCode()
        val paletteCount = PhoneFinishPalette.entries.size
        val index = ((seed % paletteCount) + paletteCount) % paletteCount
        return PhoneFinishPalette.entries[index]
    }

    fun formatShortShieldId(childDeviceId: String): String {
        val raw = childDeviceId
            .removePrefix("child_")
            .trim()
            .uppercase()
        return if (raw.isBlank()) "SG-UNPAIRED" else "SG-${raw.take(8)}"
    }
}
