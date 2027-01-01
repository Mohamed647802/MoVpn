package com.movpn.app.core

data class CountryInfo(
    val code: String,
    val flag: String,
    val nameAr: String,
    val nameEn: String
)

object CountryHelper {
    val KUWAIT = CountryInfo("KW", "🇰🇼", "الكويت", "Kuwait")

    private val entries = listOf(
        CountryInfo("KW", "🇰🇼", "الكويت", "Kuwait"),
        CountryInfo("AE", "🇦🇪", "الإمارات", "UAE"),
        CountryInfo("SA", "🇸🇦", "السعودية", "Saudi Arabia"),
        CountryInfo("QA", "🇶🇦", "قطر", "Qatar"),
        CountryInfo("BH", "🇧🇭", "البحرين", "Bahrain"),
        CountryInfo("OM", "🇴🇲", "عُمان", "Oman"),
        CountryInfo("EG", "🇪🇬", "مصر", "Egypt"),
        CountryInfo("DE", "🇩🇪", "ألمانيا", "Germany"),
        CountryInfo("NL", "🇳🇱", "هولندا", "Netherlands"),
        CountryInfo("GB", "🇬🇧", "بريطانيا", "United Kingdom"),
        CountryInfo("US", "🇺🇸", "أمريكا", "United States"),
        CountryInfo("FR", "🇫🇷", "فرنسا", "France"),
        CountryInfo("TR", "🇹🇷", "تركيا", "Turkey"),
        CountryInfo("SG", "🇸🇬", "سنغافورة", "Singapore"),
        CountryInfo("JP", "🇯🇵", "اليابان", "Japan"),
        CountryInfo("CH", "🇨🇭", "سويسرا", "Switzerland"),
        CountryInfo("CA", "🇨🇦", "كندا", "Canada"),
        CountryInfo("SE", "🇸🇪", "السويد", "Sweden")
    )

    private val keywords: List<Pair<List<String>, String>> = listOf(
        listOf("kuwait", "كويت", "الكويت", "q8", "kw-", "-kw", "_kw", "🇰🇼", "kuw") to "KW",
        listOf("uae", "dubai", "abudhabi", "الإمارات", "دبي", "🇦🇪") to "AE",
        listOf("saudi", "riyadh", "jeddah", "السعودية", "الرياض", "🇸🇦") to "SA",
        listOf("qatar", "doha", "قطر", "🇶🇦") to "QA",
        listOf("bahrain", "manama", "البحرين", "🇧🇭") to "BH",
        listOf("oman", "muscat", "عمان", "🇴🇲") to "OM",
        listOf("egypt", "cairo", "مصر", "🇪🇬") to "EG",
        listOf("germany", "frankfurt", "berlin", "ألمانيا", "🇩🇪", "de-") to "DE",
        listOf("netherlands", "amsterdam", "هولندا", "🇳🇱", "nl-") to "NL",
        listOf("uk", "london", "britain", "بريطانيا", "🇬🇧", "gb-") to "GB",
        listOf("usa", "united states", "new york", "miami", "dallas", "أمريكا", "🇺🇸", "us-") to "US",
        listOf("france", "paris", "فرنسا", "🇫🇷", "fr-") to "FR",
        listOf("turkey", "istanbul", "تركيا", "🇹🇷", "tr-") to "TR",
        listOf("singapore", "سنغافورة", "🇸🇬", "sg-") to "SG",
        listOf("japan", "tokyo", "اليابان", "🇯🇵", "jp-") to "JP",
        listOf("switzerland", "zurich", "سويسرا", "🇨🇭", "ch-") to "CH",
        listOf("canada", "toronto", "كندا", "🇨🇦", "ca-") to "CA",
        listOf("sweden", "stockholm", "السويد", "🇸🇪", "se-") to "SE"
    )

    fun byCode(code: String): CountryInfo {
        val up = code.uppercase()
        return entries.firstOrNull { it.code == up } ?: CountryInfo(up.ifBlank { "GL" }, "🌐", "خاص", "Private")
    }

    fun detect(text: String, defaultKuwait: Boolean = false): CountryInfo {
        val lower = text.lowercase()
        for ((keys, code) in keywords) {
            if (keys.any { lower.contains(it) }) {
                return byCode(code)
            }
        }
        return if (defaultKuwait) KUWAIT else CountryInfo("GL", "🌐", "سيرفر خاص", "Private Server")
    }

    fun flagForCode(code: String): String {
        val up = code.uppercase()
        if (up.length != 2 || !up[0].isLetter() || !up[1].isLetter()) return "🌐"
        val first = Character.codePointAt(up, 0) - 0x41 + 0x1F1E6
        val second = Character.codePointAt(up, 1) - 0x41 + 0x1F1E6
        return String(Character.toChars(first)) + String(Character.toChars(second))
    }

    fun sortCountriesKuwaitFirst(codes: List<String>): List<String> {
        return codes.distinct().sortedWith(
            compareBy<String> { if (it.equals("KW", ignoreCase = true)) 0 else 1 }
                .thenBy { it }
        )
    }
}
