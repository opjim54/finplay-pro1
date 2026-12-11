package com.example.domain

data class StylishFontPreset(
    val id: String,
    val name: String,
    val category: String,
    val transform: (String) -> String
)

data class LineArtTemplate(
    val id: String,
    val name: String,
    val category: String = "Borders",
    val wrap: (String) -> String
)

data class SymbolGroup(
    val name: String,
    val symbols: List<String>
)

data class NameDecorationPair(
    val id: String,
    val label: String,
    val left: String,
    val right: String
)

/**
 * World-class Unicode Stylish Text, Symbol Vault, Decorative Frame, Kaomoji & Name Builder engine.
 * - 64+ global Unicode font styles across 11 categories (Classic, Modern, Calligraphy, Gothic,
 *   Display, Badges, World Scripts, Gaming, Glitch, Tiny, Fun & Encodings).
 * - 24 curated World Symbol Vaults (540+ symbols).
 * - 32 decorative frames/borders & bio headers.
 * - 32 kaomoji, ASCII art & divider templates.
 * - 28 Left/Right wing & crown pairings for the interactive Pro Name Builder.
 * Handles Supplementary Multilingual Plane (SMP) codepoints cleanly via appendCodePoint.
 */
object StylishTextEngine {

    private fun mapAlphaDigits(
        input: String,
        upperStart: Int? = null,
        lowerStart: Int? = null,
        digitStart: Int? = null,
        exceptions: Map<Char, Int> = emptyMap(),
        transformChar: ((Char) -> String)? = null
    ): String {
        val sb = StringBuilder(input.length * 2)
        for (ch in input) {
            val ex = exceptions[ch]
            when {
                ex != null -> sb.appendCodePoint(ex)
                upperStart != null && ch in 'A'..'Z' -> sb.appendCodePoint(upperStart + (ch - 'A'))
                lowerStart != null && ch in 'a'..'z' -> sb.appendCodePoint(lowerStart + (ch - 'a'))
                digitStart != null && ch in '0'..'9' -> sb.appendCodePoint(digitStart + (ch - '0'))
                transformChar != null -> sb.append(transformChar(ch))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun mapFromTable(input: String, upperTable: String, lowerTable: String, digitTable: String? = null): String {
        val sb = StringBuilder(input.length * 2)
        for (ch in input) {
            when {
                ch in 'A'..'Z' -> sb.append(upperTable[ch - 'A'])
                ch in 'a'..'z' -> sb.append(lowerTable[ch - 'a'])
                digitTable != null && ch in '0'..'9' -> sb.append(digitTable[ch - '0'])
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun mapFromArray(
        input: String,
        upperTable: Array<String>,
        lowerTable: Array<String> = upperTable,
        digitTable: Array<String>? = null
    ): String {
        val sb = StringBuilder(input.length * 2)
        for (ch in input) {
            when {
                ch in 'A'..'Z' -> sb.append(upperTable[ch - 'A'])
                ch in 'a'..'z' -> sb.append(lowerTable[ch - 'a'])
                digitTable != null && ch in '0'..'9' -> sb.append(digitTable[ch - '0'])
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private val scriptExceptions = mapOf(
        'B' to 0x212C, 'E' to 0x2130, 'F' to 0x2131, 'H' to 0x210B, 'I' to 0x2110,
        'L' to 0x2112, 'M' to 0x2133, 'R' to 0x211B,
        'e' to 0x212F, 'g' to 0x210A, 'o' to 0x2134
    )

    private val frakturExceptions = mapOf(
        'C' to 0x212D, 'H' to 0x210C, 'I' to 0x2111, 'R' to 0x211C, 'Z' to 0x2128
    )

    private val doubleStruckExceptions = mapOf(
        'C' to 0x2102, 'H' to 0x210D, 'N' to 0x2115, 'P' to 0x2119,
        'Q' to 0x211A, 'R' to 0x211D, 'Z' to 0x2124
    )

    private val smallCapsLower = "ᴀʙᴄᴅᴇғɢʜɪᴊᴋʟᴍɴᴏᴘǫʀsᴛᴜᴠᴡxʏᴢ"
    private val fullWidthUpper = "ＡＢＣＤＥＦＧＨＩＪＫＬＭＮＯＰＱＲＳＴＵＶＷＸＹＺ"
    private val fullWidthLower = "ａｂｃｄｅｆｇｈｉｊｋｌｍｎｏｐｑｒｓｔｕｖｗｘｙｚ"
    private val fullWidthDigits = "０１２３４５６７８９"
    private val superLower = "ᵃᵇᶜᵈᵉᶠᵍʰⁱʲᵏˡᵐⁿᵒᵖqʳˢᵗᵘᵛʷˣʸᶻ"
    private val superUpper = "ᴬᴮᶜᴰᴱᶠᴳᴴᴵᴶᴷᴸᴹᴺᴼᴾQᴿˢᵀᵁⱽᵂˣʸᶻ"
    private val superDigits = "⁰¹²³⁴⁵⁶⁷⁸⁹"
    private val subLower = "ₐbcdₑfgₕᵢⱼₖₗₘₙₒₚqᵣₛₜᵤᵥwₓyz"
    private val subscriptDigits = "₀₁₂₃₄₅₆₇₈₉"
    private val upsideDownLower = "ɐqɔpǝɟƃɥᴉɾʞlɯuodbɹsʇnʌʍxʎz"
    private val upsideDownUpper = "∀qƆpƎℲפHIſʞ˥WNOԀQɹS┴∩ΛMX⅄Z"
    private val upsideDownDigits = "0ƖᄅƐㄣϛ9ㄥ86"
    private val mirrorLower = "ɒdɔbɘᎸǫʜiįʞlmnopqɿƨƚυvwxʏz"

    // World & Aesthetic alphabet tables (26 entries each)
    private val greekMythicUpper = arrayOf("Α","Β","Ϲ","Δ","Ε","Ϝ","Ԍ","Η","Ι","Ј","Κ","Λ","Μ","Ν","Ο","Ρ","Ϙ","Я","Σ","Τ","Υ","Ѵ","Ω","Χ","Ψ","Ζ")
    private val greekMythicLower = arrayOf("α","в","¢","∂","є","ƒ","g","н","ι","נ","к","ℓ","м","η","σ","ρ","q","я","ѕ","т","υ","ν","ω","χ","у","z")

    private val cyrillicSlavicUpper = arrayOf("Д","Б","Ҫ","Ԁ","Є","Ғ","Ԍ","Н","Ї","Ј","К","Л","М","Й","Ѻ","Р","Ҩ","Я","Ѕ","Т","Ц","Ѵ","Ш","Ж","У","Ƶ")
    private val cyrillicSlavicLower = arrayOf("а","ь","с","ԁ","ё","ғ","ԍ","н","ї","ј","к","л","м","п","о","р","ԛ","г","ѕ","т","ц","ѵ","ш","ж","у","ƶ")

    private val runicNordic = arrayOf("ᚨ","ᛒ","ᚲ","ᛞ","ᛖ","ᚠ","ᚷ","ᚺ","ᛁ","ᛃ","ᚴ","ᛚ","ᛗ","ᚾ","ᛟ","ᛈ","ᛩ","ᚱ","ᛊ","ᛏ","ᚢ","ᚡ","ᚹ","ᛪ","ᛦ","ᛉ")
    private val cherokeeTribal = arrayOf("Ꭺ","Ᏼ","Ꮯ","Ꭰ","Ꭼ","Ꮀ","Ꮐ","Ꮋ","Ꮖ","Ꭻ","Ꮶ","Ꮮ","Ꮇ","Ꮑ","Ꮎ","Ꮲ","ℚ","Ꮢ","Ꮪ","Ꭲ","Ꮜ","Ꮩ","Ꮤ","Ꮺ","Ꭹ","Ꮓ")
    private val asianKawaii = arrayOf("卂","乃","匚","刀","モ","下","ム","卄","工","Ｊ","长","乚","爪","几","口","尸","Ɋ","尺","丂","ㄒ","凵","リ","山","乂","ㄚ","乙")
    private val currencyRich = arrayOf("₳","฿","₵","Đ","Ɇ","₣","₲","Ħ","ł","J","₭","Ⱡ","₥","₦","Ø","₱","Q","Ɽ","₴","₮","Ʉ","V","₩","Ӿ","Ɏ","Ⱬ")
    private val wavyCurvy = arrayOf("ค","๒","ς","๔","є","Ŧ","ﻮ","ђ","เ","ן","к","ɭ","๓","ภ","๏","ק","ợ","г","ร","Շ","ย","ש","ฬ","א","ץ","չ")
    private val sharpAngle = arrayOf("Λ","ß","ᄃ","D","Σ","F","G","Ή","I","J","K","ᄂ","M","П","Ө","P","Q","Я","Ƨ","Ƭ","Ц","V","Щ","X","Y","Z")
    private val stylizedThai = arrayOf("ล","๒","ς","๔","є","Ŧ","g","ђ","เ","ן","к","l","๓","ภ","๏","ק","q","г","ร","t","ย","ש","ฬ","א","ץ","z")
    private val outlineRoman = arrayOf("Ａ","Ｂ","Ｃ","Ｄ","Ｅ","Ｆ","Ｇ","Ｈ","Ｉ","Ｊ","Ｋ","Ｌ","Ｍ","Ｎ","Ｏ","Ｐ","Ｑ","Ｒ","Ｓ","Ｔ","Ｕ","Ｖ","Ｗ","Ｘ","Ｙ","Ｚ")
    private val leetSpeak = arrayOf("4","8","(","D","3","F","6","#","1","J","K","1","M","N","0","P","Q","R","5","7","U","V","W","X","Y","2")
    private val morseMap = mapOf(
        'A' to ".-", 'B' to "-...", 'C' to "-.-.", 'D' to "-..", 'E' to ".", 'F' to "..-.",
        'G' to "--.", 'H' to "....", 'I' to "..", 'J' to ".---", 'K' to "-.-", 'L' to ".-..",
        'M' to "--", 'N' to "-.", 'O' to "---", 'P' to ".--.", 'Q' to "--.-", 'R' to ".-.",
        'S' to "...", 'T' to "-", 'U' to "..-", 'V' to "...-", 'W' to ".--", 'X' to "-..-",
        'Y' to "-.--", 'Z' to "--..",
        '0' to "-----", '1' to ".----", '2' to "..---", '3' to "...--", '4' to "....-",
        '5' to ".....", '6' to "-....", '7' to "--...", '8' to "---..", '9' to "----."
    )

    private fun toNegativeCircled(input: String): String {
        val sb = StringBuilder(input.length * 2)
        for (ch in input) {
            when {
                ch in 'A'..'Z' -> sb.appendCodePoint(0x1F150 + (ch - 'A'))
                ch in 'a'..'z' -> sb.appendCodePoint(0x1F150 + (ch - 'a'))
                ch == '0' -> sb.append('\u24FF')
                ch in '1'..'9' -> sb.appendCodePoint(0x2776 + (ch - '1'))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun toSquared(input: String, filled: Boolean): String {
        val base = if (filled) 0x1F170 else 0x1F130
        val sb = StringBuilder(input.length * 2)
        for (ch in input) {
            when {
                ch in 'A'..'Z' -> sb.appendCodePoint(base + (ch - 'A'))
                ch in 'a'..'z' -> sb.appendCodePoint(base + (ch - 'a'))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun toRegionalIndicators(input: String): String {
        val sb = StringBuilder(input.length * 3)
        for (ch in input) {
            when {
                ch in 'A'..'Z' -> {
                    sb.appendCodePoint(0x1F1E6 + (ch - 'A'))
                    sb.append('\u200B')
                }
                ch in 'a'..'z' -> {
                    sb.appendCodePoint(0x1F1E6 + (ch - 'a'))
                    sb.append('\u200B')
                }
                ch == ' ' -> sb.append("  ")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun toParenthesized(input: String): String {
        val sb = StringBuilder(input.length * 2)
        for (ch in input) {
            when {
                ch in 'A'..'Z' -> sb.appendCodePoint(0x249C + (ch - 'A'))
                ch in 'a'..'z' -> sb.appendCodePoint(0x249C + (ch - 'a'))
                ch in '1'..'9' -> sb.appendCodePoint(0x2474 + (ch - '1'))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun toCombining(input: String, vararg marks: Char): String {
        val sb = StringBuilder(input.length * (1 + marks.size))
        for (ch in input) {
            sb.append(ch)
            if (!ch.isWhitespace()) {
                for (m in marks) sb.append(m)
            }
        }
        return sb.toString()
    }

    private fun wrapPerChar(input: String, left: String, right: String): String {
        val sb = StringBuilder(input.length * 4)
        for (ch in input) {
            if (ch.isWhitespace()) sb.append(' ')
            else sb.append(left).append(ch).append(right)
        }
        return sb.toString()
    }

    private fun interleave(input: String, sep: String): String {
        val chars = input.trim().toCharArray()
        if (chars.isEmpty()) return ""
        return chars.joinToString(sep)
    }

    private fun toZalgo(input: String, heavy: Boolean): String {
        val upMarks = charArrayOf('\u030D', '\u030E', '\u0304', '\u0305', '\u033F', '\u0311', '\u0306', '\u0310')
        val midMarks = charArrayOf('\u0334', '\u0335', '\u0336', '\u0337', '\u0338')
        val downMarks = charArrayOf('\u0316', '\u0317', '\u0318', '\u0319', '\u0324', '\u0325', '\u0326', '\u032A')
        val sb = StringBuilder(input.length * if (heavy) 6 else 4)
        input.forEachIndexed { idx, ch ->
            sb.append(ch)
            if (!ch.isWhitespace()) {
                sb.append(upMarks[idx % upMarks.size])
                if (heavy) sb.append(upMarks[(idx + 3) % upMarks.size])
                if (heavy || idx % 2 == 0) sb.append(midMarks[idx % midMarks.size])
                sb.append(downMarks[idx % downMarks.size])
                if (heavy) sb.append(downMarks[(idx + 2) % downMarks.size])
            }
        }
        return sb.toString()
    }

    private fun toAlternatingCase(input: String): String {
        val sb = StringBuilder(input.length)
        var upper = true
        for (ch in input) {
            if (ch.isLetter()) {
                sb.append(if (upper) ch.uppercaseChar() else ch.lowercaseChar())
                upper = !upper
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun toMorse(input: String): String =
        input.uppercase().mapNotNull { ch ->
            when {
                ch == ' ' -> "/"
                morseMap.containsKey(ch) -> morseMap[ch]
                else -> null
            }
        }.joinToString(" ")

    private fun toBinary(input: String): String =
        input.take(18).map { ch ->
            ch.code.toString(2).padStart(8, '0')
        }.joinToString(" ")

    private fun boldSerif(it: String) =
        mapAlphaDigits(it, upperStart = 0x1D400, lowerStart = 0x1D41A, digitStart = 0x1D7CE)

    private fun boldScript(it: String) =
        mapAlphaDigits(it, upperStart = 0x1D4D0, lowerStart = 0x1D4EA)

    private fun boldFraktur(it: String) =
        mapAlphaDigits(it, upperStart = 0x1D56C, lowerStart = 0x1D586)

    private fun boldSans(it: String) =
        mapAlphaDigits(it, upperStart = 0x1D5D4, lowerStart = 0x1D5EE, digitStart = 0x1D7EC)

    val fontPresets: List<StylishFontPreset> = listOf(
        // --- CLASSIC ---
        StylishFontPreset("bold_serif", "𝐁𝐨𝐥𝐝 𝐒𝐞𝐫𝐢𝐟", "Classic") { boldSerif(it) },
        StylishFontPreset("italic_serif", "𝐼𝑡𝑎𝑙𝑖𝑐 𝑆𝑒𝑟𝑖𝑓", "Classic") {
            mapAlphaDigits(it, upperStart = 0x1D434, lowerStart = 0x1D44E, exceptions = mapOf('h' to 0x210E))
        },
        StylishFontPreset("bold_italic_serif", "𝑩𝒐𝒍𝒅 𝑰𝒕𝒂𝒍𝒊𝒄", "Classic") {
            mapAlphaDigits(it, upperStart = 0x1D468, lowerStart = 0x1D482)
        },
        StylishFontPreset("small_caps", "ꜱᴍᴀʟʟ ᴄᴀᴘꜱ", "Classic") {
            mapFromTable(it, "ABCDEFGHIJKLMNOPQRSTUVWXYZ", smallCapsLower, "0123456789")
        },
        StylishFontPreset("small_caps_spaced", "ꜱ ᴍ ᴀ ʟ ʟ  ᴄ ᴀ ᴘ ꜱ", "Classic") {
            interleave(mapFromTable(it, "ABCDEFGHIJKLMNOPQRSTUVWXYZ", smallCapsLower, "0123456789"), " ")
        },
        StylishFontPreset("sans_regular", "𝖲𝖺𝗇𝗌 𝖢𝗅𝖾𝖺𝗇", "Classic") {
            mapAlphaDigits(it, upperStart = 0x1D5A0, lowerStart = 0x1D5BA, digitStart = 0x1D7E2)
        },

        // --- MODERN ---
        StylishFontPreset("bold_sans", "𝗦𝗮𝗻𝘀 𝗕𝗼𝗹𝗱", "Modern") { boldSans(it) },
        StylishFontPreset("italic_sans", "𝘚𝘢𝘯𝘴 𝘐𝘵𝘢𝘭𝘪𝘤", "Modern") {
            mapAlphaDigits(it, upperStart = 0x1D608, lowerStart = 0x1D622)
        },
        StylishFontPreset("bold_italic_sans", "𝙎𝙖𝙣𝙨 𝘽𝙤𝙡𝙙 𝙄𝙩𝙖𝙡𝙞𝙘", "Modern") {
            mapAlphaDigits(it, upperStart = 0x1D63C, lowerStart = 0x1D656)
        },
        StylishFontPreset("monospace", "𝙼𝚘𝚗𝚘𝚜𝚙𝚊𝚌𝚎", "Modern") {
            mapAlphaDigits(it, upperStart = 0x1D670, lowerStart = 0x1D68A, digitStart = 0x1D7F6)
        },
        StylishFontPreset("fullwidth", "Ｗｉｄｅ Ａｅｓｔｈｅｔｉｃ", "Modern") {
            mapFromTable(it, fullWidthUpper, fullWidthLower, fullWidthDigits)
        },
        StylishFontPreset("wide_caps", "ＷＩＤＥ ＣＡＰＳ", "Modern") {
            mapFromArray(it.uppercase(), outlineRoman, outlineRoman)
        },

        // --- CALLIGRAPHY ---
        StylishFontPreset("script", "𝒮𝒸𝓇𝒾𝓅𝓉", "Calligraphy") {
            mapAlphaDigits(it, upperStart = 0x1D49C, lowerStart = 0x1D4B6, exceptions = scriptExceptions)
        },
        StylishFontPreset("bold_script", "𝓑𝓸𝓵𝓭 𝓢𝓬𝓻𝓲𝓹𝓽", "Calligraphy") { boldScript(it) },
        StylishFontPreset("royal_script", "♛ 𝓑𝓸𝓵𝓭 𝓡𝓸𝔂𝓪𝓵 ♛", "Calligraphy") { "♛ ${boldScript(it)} ♛" },
        StylishFontPreset("sparkle_script", "✦ 𝒮𝓅𝒶𝓇𝓀𝓁𝑒 ✦", "Calligraphy") {
            "✧ ${mapAlphaDigits(it, upperStart = 0x1D49C, lowerStart = 0x1D4B6, exceptions = scriptExceptions)} ✧"
        },
        StylishFontPreset("butterfly_script", "Ƹ̵̡Ӝ̵̨̄Ʒ 𝓑𝓾𝓽𝓽𝓮𝓻𝓯𝓵𝔂", "Calligraphy") { "Ƹ̵̡Ӝ̵̨̄Ʒ ${boldScript(it)} Ƹ̵̡Ӝ̵̨̄Ʒ" },

        // --- GOTHIC ---
        StylishFontPreset("fraktur", "𝔉𝔯𝔞𝔨𝔱𝔲𝔯", "Gothic") {
            mapAlphaDigits(it, upperStart = 0x1D504, lowerStart = 0x1D51E, exceptions = frakturExceptions)
        },
        StylishFontPreset("bold_fraktur", "𝕲𝖔𝖙𝖍𝖎𝖈 𝕭𝖔𝖑𝖉", "Gothic") { boldFraktur(it) },
        StylishFontPreset("dark_gothic_crown", "꧁ 𝕯𝖆𝖗𝖐 𝕽𝖔𝖞𝖆𝖑 ꧂", "Gothic") { "꧁༒ ${boldFraktur(it)} ༒꧂" },
        StylishFontPreset("gothic_dagger", "† 𝔊𝔬𝔱𝔥𝔦𝔠 †", "Gothic") {
            "† ${mapAlphaDigits(it, upperStart = 0x1D504, lowerStart = 0x1D51E, exceptions = frakturExceptions)} †"
        },

        // --- DISPLAY & AESTHETIC ---
        StylishFontPreset("double_struck", "𝔻𝕠𝕦𝕓𝕝𝕖 𝕊𝕥𝕣𝕦𝕔𝕜", "Display") {
            mapAlphaDigits(it, upperStart = 0x1D538, lowerStart = 0x1D552, digitStart = 0x1D7D8, exceptions = doubleStruckExceptions)
        },
        StylishFontPreset("spaced", "S P A C E D", "Display") { interleave(it, " ") },
        StylishFontPreset("dot_spaced", "S•P•A•C•E•D", "Display") { interleave(it, "•") },
        StylishFontPreset("star_spaced", "S★T★A★R", "Display") { interleave(it, "★") },
        StylishFontPreset("heart_spaced", "L♥O♥V♥E", "Display") { interleave(it, "♥") },
        StylishFontPreset("diamond_spaced", "V◈I◈P", "Display") { interleave(it, "◈") },
        StylishFontPreset("arrow_chain", "F➜L➜O➜W", "Display") { interleave(it, "➜") },
        StylishFontPreset("overline", "O̅v̅e̅r̅l̅i̅n̅e̅", "Display") { toCombining(it, '\u0305') },
        StylishFontPreset("double_overline", "D̿o̿u̿b̿l̿e̿ T̿o̿p̿", "Display") { toCombining(it, '\u033F') },
        StylishFontPreset("box_top_bottom", "B̲̿o̲̿x̲̿e̲̿d̲̿", "Display") { toCombining(it, '\u0305', '\u0332') },

        // --- BADGES & BOXED ---
        StylishFontPreset("bubble", "Ⓑⓤⓑⓑⓛⓔ", "Badges") {
            mapAlphaDigits(
                it,
                upperStart = 0x24B6,
                lowerStart = 0x24D0,
                exceptions = mapOf('0' to 0x24EA),
                transformChar = { ch ->
                    if (ch in '1'..'9') String(Character.toChars(0x2460 + (ch - '1'))) else ch.toString()
                }
            )
        },
        StylishFontPreset("dark_bubble", "🅑🅛🅐🅒🅚 🅑🅤🅑🅑🅛🅔", "Badges") { toNegativeCircled(it) },
        StylishFontPreset("squared", "🅂🅀🅄🄰🅁🄴🄳", "Badges") { toSquared(it, filled = false) },
        StylishFontPreset("dark_squared", "🆂🆀🆄🅰🆁🅴🅳", "Badges") { toSquared(it, filled = true) },
        StylishFontPreset("parenthesized", "⒫⒜⒭⒠⒩⒯⒣⒠⒮⒤⒵⒠⒟", "Badges") { toParenthesized(it) },
        StylishFontPreset("regional_blocks", "🇷🇪🇬🇮🇴🇳🇦🇱", "Badges") { toRegionalIndicators(it) },
        StylishFontPreset("letter_brackets", "[B][o][x][e][d]", "Badges") { wrapPerChar(it, "[", "]") },
        StylishFontPreset("corner_brackets", "『J』『a』『p』『a』『n』", "Badges") { wrapPerChar(it, "『", "』") },
        StylishFontPreset("thick_brackets", "【B】【o】【l】【d】", "Badges") { wrapPerChar(it, "【", "】") },
        StylishFontPreset("angle_brackets", "《S》《t》《y》《l》《e》", "Badges") { wrapPerChar(it, "《", "》") },

        // --- WORLD SCRIPTS & ALPHABETS ---
        StylishFontPreset("greek_mythic", "αℓρнα gяєєк", "World") {
            mapFromArray(it, greekMythicUpper, greekMythicLower)
        },
        StylishFontPreset("cyrillic_slavic", "Ҫугілліс", "World") {
            mapFromArray(it, cyrillicSlavicUpper, cyrillicSlavicLower)
        },
        StylishFontPreset("runic_nordic", "ᚱᚢᚾᛁᚲ ᚾᛟᚱᛞᛁᚲ", "World") {
            mapFromArray(it.uppercase(), runicNordic)
        },
        StylishFontPreset("cherokee_tribal", "ᏣᏂᎬᏒᎾᏦᎬᎬ", "World") {
            mapFromArray(it.uppercase(), cherokeeTribal)
        },
        StylishFontPreset("asian_kawaii", "卂丂工卂几", "World") {
            mapFromArray(it.uppercase(), asianKawaii)
        },
        StylishFontPreset("currency_rich", "₵ɄⱤⱤɆ₦₵Ɏ", "World") {
            mapFromArray(it.uppercase(), currencyRich)
        },
        StylishFontPreset("wavy_curvy", "ฬคשץ ςยгשץ", "World") {
            mapFromArray(it.uppercase(), wavyCurvy)
        },
        StylishFontPreset("sharp_cyber", "ᄃYBΣЯ ƧΉΛЯP", "World") {
            mapFromArray(it.uppercase(), sharpAngle)
        },
        StylishFontPreset("thai_aesthetic", "ลєรtђєtเς", "World") {
            mapFromArray(it.uppercase(), stylizedThai)
        },

        // --- GAMING & CLAN PRO ---
        StylishFontPreset("gaming_wings", "꧁༒☬ 𝐏𝐑𝐎 ☬༒꧂", "Gaming") { "꧁༒☬ ${boldSerif(it)} ☬༒꧂" },
        StylishFontPreset("gaming_sniper", "▄︻デ 𝗦𝗡𝗜𝗣𝗘𝗥 ══━一", "Gaming") { "▄︻デ ${boldSans(it)} ══━一" },
        StylishFontPreset("gaming_katana", "⚔️ 𝕶𝖎𝖓𝖌 ⚔️", "Gaming") { "⚔️ ${boldFraktur(it)} ⚔️" },
        StylishFontPreset("gaming_fire", "🔥『 𝗟𝗘𝗚𝗘𝗡𝗗 』🔥", "Gaming") { "🔥『 ${boldSans(it)} 』🔥" },
        StylishFontPreset("gaming_lightning", "⚡亗 𝗔𝗣𝗘𝗫 亗⚡", "Gaming") { "⚡亗 ${boldSans(it)} 亗⚡" },
        StylishFontPreset("gaming_crown_vip", "👑 ꧁ 𝐕𝐈𝐏 ꧂ 👑", "Gaming") { "👑 ꧁ ${boldSerif(it)} ꧂ 👑" },

        // --- TINY ---
        StylishFontPreset("superscript", "ˢᵘᵖᵉʳˢᶜʳⁱᵖᵗ", "Tiny") {
            mapFromTable(it, superUpper, superLower, superDigits)
        },
        StylishFontPreset("subscript", "ₛᵤbₛcᵣᵢₚₜ", "Tiny") {
            mapFromTable(it.lowercase(), subLower, subLower, subscriptDigits)
        },

        // --- GLITCH & DECORATIVE ---
        StylishFontPreset("slash_strike", "S̷l̷a̷s̷h̷", "Glitch") { toCombining(it, '\u0337') },
        StylishFontPreset("strikethrough", "S̶t̶r̶i̶k̶e̶", "Glitch") { toCombining(it, '\u0336') },
        StylishFontPreset("underline", "U̲n̲d̲e̲r̲l̲i̲n̲e̲", "Glitch") { toCombining(it, '\u0332') },
        StylishFontPreset("double_underline", "D̳o̳u̳b̳l̳e̳", "Glitch") { toCombining(it, '\u0333') },
        StylishFontPreset("wavy_tilde", "W̴a̴v̴y̴", "Glitch") { toCombining(it, '\u0334') },
        StylishFontPreset("cross_x", "C͓̽r͓̽o͓̽s͓̽s͓̽", "Glitch") { toCombining(it, '\u033D', '\u0353') },
        StylishFontPreset("seagull_wave", "S̼e̼a̼g̼u̼l̼l̼", "Glitch") { toCombining(it, '\u033C') },
        StylishFontPreset("lightning_top", "L͛i͛g͛h͛t͛n͛i͛n͛g͛", "Glitch") { toCombining(it, '\u035B') },
        StylishFontPreset("zalgo", "Z̷̡a̧̢l̶̨g̡̢o̶̡", "Glitch") { toZalgo(it, heavy = false) },
        StylishFontPreset("zalgo_heavy", "C̷̴̃u̶̵̐r̶̶̆s̷̸͝e̴̷͋d̵̴̂", "Glitch") { toZalgo(it, heavy = true) },

        // --- FUN & ENCODINGS ---
        StylishFontPreset("upside_down", "uʍop ǝpᴉsd∩", "Fun") {
            mapFromTable(it, upsideDownUpper, upsideDownLower, upsideDownDigits).reversed()
        },
        StylishFontPreset("mirror", "ɿoɿɿiM", "Fun") {
            mapFromTable(it, "ABCDEFGHIJKLMNOPQRSTUVWXYZ", mirrorLower, subscriptDigits).reversed()
        },
        StylishFontPreset("alternating_case", "AlTeRnAtInG", "Fun") { toAlternatingCase(it) },
        StylishFontPreset("leet_hacker", "1337 H4CK3R", "Fun") {
            mapFromArray(it.uppercase(), leetSpeak)
        },
        StylishFontPreset("morse_code", "-- --- .-. ... .", "Fun") { toMorse(it) },
        StylishFontPreset("binary_code", "01000010 Binary", "Fun") { toBinary(it) }
    )

    val symbolGroups: List<SymbolGroup> = listOf(
        SymbolGroup(
            "Stars & Sparkles",
            listOf("★", "☆", "✦", "✧", "✩", "✪", "✫", "✬", "✭", "✮", "✯", "✰", "✵", "✶", "✷", "✸", "✹", "✺", "✻", "✼", "✽", "✾", "✿", "❀", "❁", "❃", "❇", "❈", "✨", "⚡", "☀", "☽", "☾", "☄", "🌟", "💫")
        ),
        SymbolGroup(
            "Crowns & Royalty",
            listOf("👑", "♛", "♕", "♚", "♔", "⚜", "🔱", "🏆", "💎", "💍", "🎖", "🏅", "🜲", "◈", "❖", "۩", "۞", "✠", "✟", "☩", "☧", "☨", "✧", "✵")
        ),
        SymbolGroup(
            "Gaming & Clan Weapons",
            listOf("亗", "么", "〆", "乡", "ッ", "ツ", "シ", "父", "×", "⚔", "🗡", "🛡", "🔫", "🎯", "☠", "💀", "👻", "🔥", "⚡", "💥", "💣", "🎮", "🕹", "🏆", "🥇", "🐉", "🦅", "🐺", "🦁", "😈", "👹", "👺")
        ),
        SymbolGroup(
            "Clan & Stylish Letters",
            listOf("꧁", "꧂", "༒", "☬", "༺", "༻", "༄", "༆", "༇", "༈", "༉", "༊", "࿐", "࿑", "࿒", "࿓", "࿔", "卍", "௵", "௸", "ঔ", "꧄", "ꪜ", "ꪹ", "ꪻ", "ꪳ", "ꪰ", "ꔷ", "ꔮ", "ꔪ")
        ),
        SymbolGroup(
            "Hearts & Romance",
            listOf("❤", "❥", "❣", "ღ", "♡", "♥", "💖", "💗", "💓", "💞", "💕", "💘", "💝", "🖤", "🤍", "💚", "💛", "💜", "💙", "🧡", "🩷", "🩵", "🫶", "💏", "💋", "🌹", "🥀", "💐")
        ),
        SymbolGroup(
            "Arrows & Pointers",
            listOf("→", "←", "↑", "↓", "↔", "↕", "↗", "↘", "↙", "↖", "➜", "➤", "➣", "➢", "➥", "➦", "➧", "➨", "➩", "➪", "➫", "➬", "➭", "➮", "➯", "➱", "»", "«", "❯", "❮", "▶", "◀", "⟶", "⟵", "⟹", "⟸")
        ),
        SymbolGroup(
            "Brackets & Wings",
            listOf("『", "』", "「", "」", "【", "】", "〔", "〕", "《", "》", "〈", "〉", "〖", "〗", "〘", "〙", "〚", "〛", "꧁", "꧂", "༺", "༻", "╰", "╯", "╭", "╮", "⎛", "⎞", "⎝", "⎠", "︵", "︶")
        ),
        SymbolGroup(
            "Borders & Box Drawing",
            listOf("─", "━", "│", "┃", "┌", "┐", "└", "┘", "╔", "╗", "╚", "╝", "═", "║", "╠", "╣", "╦", "╩", "╬", "┼", "╋", "▀", "▄", "█", "▌", "▐", "░", "▒", "▓", "▔", "▕")
        ),
        SymbolGroup(
            "Aesthetic Dividers",
            listOf("•", "·", "∙", "∘", "○", "●", "◉", "◎", "◌", "◊", "◇", "◆", "◈", "❖", "❧", "❦", "☙", "〰", "〜", "～", "≈", "≋", "⋮", "⋯", "⋰", "⋱", "※", "⁂", "⁑", "⁎")
        ),
        SymbolGroup(
            "Flowers & Nature",
            listOf("🌸", "🌺", "🌻", "🌼", "🌷", "🌹", "🥀", "🪷", "🍀", "☘", "🌿", "🍃", "🍂", "🍁", "🌱", "🌲", "🌳", "🌴", "🌵", "🦋", "🐝", "🕊", "🦢", "🦚")
        ),
        SymbolGroup(
            "Weather & Cosmos",
            listOf("☀", "🌤", "⛅", "☁", "🌧", "⛈", "🌩", "❄", "☃", "☄", "🌙", "🌛", "🌜", "🌕", "🌖", "🌗", "🌘", "🌑", "🌒", "🌓", "🌔", "🌍", "🌎", "🌏", "🪐", "🌌", "🌈", "🌊")
        ),
        SymbolGroup(
            "Zodiac & Mystical",
            listOf("♈", "♉", "♊", "♋", "♌", "♍", "♎", "♏", "♐", "♑", "♒", "♓", "⛎", "☯", "☮", "☪", "✝", "☦", "✡", "☸", "🕉", "🪯", "☥", "⚚", "⚛", "🔮", "🧿", "🪬")
        ),
        SymbolGroup(
            "Music & Audio",
            listOf("♩", "♪", "♫", "♬", "♭", "♮", "♯", "𝄞", "𝄢", "🎧", "🎵", "🎶", "🎼", "🎤", "🎸", "🎹", "🥁", "🎺", "🎻", "🔊", "🔇", "🔔", "🔕", "📻")
        ),
        SymbolGroup(
            "Chess, Dice & Cards",
            listOf("♔", "♕", "♖", "♗", "♘", "♙", "♚", "♛", "♜", "♝", "♞", "♟", "♠", "♣", "♥", "♦", "♤", "♧", "♡", "♢", "⚀", "⚁", "⚂", "⚃", "⚄", "⚅", "🎲", "🎯", "🃏", "🀄")
        ),
        SymbolGroup(
            "Currency & Finance",
            listOf("৳", "$", "€", "£", "¥", "₹", "₿", "¢", "₩", "₽", "₫", "₱", "₦", "₴", "₺", "₼", "₾", "₪", "฿", "₡", "₲", "₵", "₸", "₮", "﷼", "💰", "💳", "📈")
        ),
        SymbolGroup(
            "Math & Science",
            listOf("∞", "∑", "∏", "√", "∛", "∜", "∫", "∬", "∮", "≈", "≠", "≡", "≤", "≥", "±", "∓", "×", "÷", "∂", "∇", "∈", "∉", "⊂", "⊃", "∪", "∩", "∀", "∃", "∴", "∵", "°", "‰", "‱")
        ),
        SymbolGroup(
            "Greek & Runic Alphabet",
            listOf("Α", "Β", "Γ", "Δ", "Ε", "Ζ", "Η", "Θ", "Ι", "Κ", "Λ", "Μ", "Ν", "Ξ", "Ο", "Π", "Ρ", "Σ", "Τ", "Υ", "Φ", "Χ", "Ψ", "Ω", "α", "β", "γ", "δ", "π", "σ", "φ", "ψ", "ω", "ᚠ", "ᚢ", "ᚦ", "ᚨ", "ᚱ", "ᚲ", "ᚷ", "ᚹ")
        ),
        SymbolGroup(
            "Roman & Styled Numbers",
            listOf("Ⅰ", "Ⅱ", "Ⅲ", "Ⅳ", "Ⅴ", "Ⅵ", "Ⅶ", "Ⅷ", "Ⅸ", "Ⅹ", "Ⅺ", "Ⅻ", "①", "②", "③", "④", "⑤", "⑥", "⑦", "⑧", "⑨", "⑩", "❶", "❷", "❸", "❹", "❺", "❻", "❼", "❽", "❾", "❿", "⁰", "¹", "²", "³", "₀", "₁", "₂", "₃")
        ),
        SymbolGroup(
            "Fractions & Units",
            listOf("½", "⅓", "⅔", "¼", "¾", "⅕", "⅖", "⅗", "⅘", "⅙", "⅚", "⅛", "⅜", "⅝", "⅞", "℃", "℉", "№", "™", "®", "©", "℠", "℗", "§", "¶", "†", "‡", "µ", "Å", "Ω")
        ),
        SymbolGroup(
            "Geometric Shapes",
            listOf("■", "□", "▪", "▫", "▬", "▭", "▮", "▯", "▲", "△", "▴", "▵", "▶", "▷", "▼", "▽", "◀", "◁", "◆", "◇", "◈", "●", "○", "◐", "◑", "◒", "◓", "⬢", "⬡", "⬟", "⬠")
        ),
        SymbolGroup(
            "Checks, Badges & Status",
            listOf("✓", "✔", "✅", "✕", "✖", "✗", "✘", "❎", "☑", "⚠", "⛔", "🚫", "💯", "🔥", "⭐", "💎", "🆕", "🆘", "🔴", "🟢", "🟡", "🔵", "🟣", "🟠", "⚫", "⚪", "📌", "📍", "🚩", "🏁")
        ),
        SymbolGroup(
            "Tech, Keys & Office",
            listOf("⌘", "⌥", "⇧", "⌃", "⏎", "⌫", "⌦", "⎋", "⇥", "⇪", "⚙", "🔧", "🔨", "💻", "📱", "⌨", "🖱", "📡", "🔋", "🔌", "💡", "🔒", "🔓", "🔑", "📎", "✂", "✉", "📅")
        ),
        SymbolGroup(
            "Hands & Gestures",
            listOf("👍", "👎", "👏", "🙌", "🤝", "🙏", "✌", "🤞", "🤟", "🤘", "👌", "🤌", "🤏", "👈", "👉", "👆", "👇", "☝", "✋", "🖐", "🖖", "👋", "💪", "🫡", "✍")
        ),
        SymbolGroup(
            "Cute Faces & Moods",
            listOf("☺", "☻", "☹", "ツ", "シ", "ッ", "ヅ", "Ü", "ت", "ن", "ღ", "♡", "😎", "🤩", "🥳", "😇", "🥰", "🤯", "🥶", "🥵", "🤑", "🤠", "👑", "🚀")
        )
    )

    val lineTemplates: List<LineArtTemplate> = listOf(
        LineArtTemplate("royal_wings", "꧁ Royal Wings ꧂", "Gaming") { "꧁༒☬ $it ☬༒꧂" },
        LineArtTemplate("crown_banner", "👑 Crown Banner", "Royal") { "♛┈⛧┈•༶ $it ༶•┈⛧┈♛" },
        LineArtTemplate("double_box", "╔═ Double Box ═╗", "Borders") { t ->
            val clean = t.ifBlank { "Smart Finance Life" }
            val bar = "═".repeat((clean.length + 2).coerceAtMost(32))
            "╔$bar╗\n║ $clean ║\n╚$bar╝"
        },
        LineArtTemplate("rounded_box", "╭─ Clean Card ─╮", "Borders") { t ->
            val clean = t.ifBlank { "Smart Finance Life" }
            val bar = "─".repeat((clean.length + 2).coerceAtMost(32))
            "╭$bar╮\n│ $clean │\n╰$bar╯"
        },
        LineArtTemplate("bold_box", "┏━ Heavy Box ━┓", "Borders") { t ->
            val clean = t.ifBlank { "Smart Finance Life" }
            val bar = "━".repeat((clean.length + 2).coerceAtMost(32))
            "┏$bar┓\n┃ $clean ┃\n┗$bar┛"
        },
        LineArtTemplate("star_box", "✦ Star Frame ✦", "Aesthetic") { t ->
            val clean = t.ifBlank { "Smart Finance Life" }
            "✦═══════✦\n  $clean\n✦═══════✦"
        },
        LineArtTemplate("sparkle_ribbon", "✦ Sparkle Ribbon ✦", "Aesthetic") { "✧･ﾟ: *✧･ﾟ:* $it *:･ﾟ✧*:･ﾟ✧" },
        LineArtTemplate("japanese_frame", "『 Japanese Frame 』", "Borders") { "『★ $it ★』" },
        LineArtTemplate("bracket_gold", "【 Bold Bracket 】", "Borders") { "【✦ $it ✦】" },
        LineArtTemplate("emerald_divider", "━━━ Divider ━━━", "Borders") { "━━━ ✦ $it ✦ ━━━" },
        LineArtTemplate("double_divider", "═══ Imperial ═══", "Royal") { "═══❖═══ $it ═══❖═══" },
        LineArtTemplate("arrow_stream", "➤ Arrow Focus", "Gaming") { "»»—— $it ——««" },
        LineArtTemplate("wave_border", "〰 Wave Flow 〰", "Aesthetic") { "〰〰✦ $it ✦〰〰" },
        LineArtTemplate("sword_crest", "⚔ Sniper Tag ⚔", "Gaming") { "▄︻デ $it ══━一" },
        LineArtTemplate("star_orbit", "★ Starry Sky ★", "Aesthetic") { "★·.·´¯`·.·★ $it ★·.·´¯`·.·★" },
        LineArtTemplate("floral_vine", "✿ Floral Vine ✿", "Aesthetic") { "✿.｡.:* ☆ $it ☆ *.:｡.✿" },
        LineArtTemplate("dotted_grid", "░▒▓ Gradient ▓▒░", "Borders") { "░▒▓█ $it █▓▒░" },
        LineArtTemplate("check_stamp", "✔ Verified Stamp", "Pro") { "【✔】 $it 【✔】" },
        LineArtTemplate("butterfly_aura", "🦋 Butterfly Aura", "Aesthetic") { "Ƹ̵̡Ӝ̵̨̄Ʒ $it Ƹ̵̡Ӝ̵̨̄Ʒ" },
        LineArtTemplate("angel_wings", "༺ Angel Wings ༻", "Royal") { "༺☆ $it ☆༻" },
        LineArtTemplate("esports_crest", "亗 Esports Crest 亗", "Gaming") { "亗『 $it 』亗" },
        LineArtTemplate("katana_slash", "⚔ Katana Slash ⚔", "Gaming") { "乂❤ $it ❤乂" },
        LineArtTemplate("heart_ribbon", "♥ Heart Ribbon ♥", "Aesthetic") { "♡━━━━━━━━ $it ━━━━━━━━♡" },
        LineArtTemplate("moon_night", "☾ Midnight Moon ☽", "Aesthetic") { "☾⋆｡𖦹°‧★ $it ★‧°𖦹｡⋆☽" },
        LineArtTemplate("music_vibe", "♪ Music Vibe ♫", "Aesthetic") { "ılı.lıllılı.ıllı $it ılı.lıllılı.ıllı" },
        LineArtTemplate("vip_diamond", "💎 VIP Diamond 💎", "Royal") { "◈❖💎 $it 💎❖◈" },
        LineArtTemplate("lightning_bolt", "⚡ Thunder Tag ⚡", "Gaming") { "⚡━━━ $it ━━━⚡" },
        LineArtTemplate("fire_badge", "🔥 Flame Crest 🔥", "Gaming") { "🔥❖ $it ❖🔥" },
        LineArtTemplate("scroll_header", "📜 Royal Scroll 📜", "Royal") { "╔══❖•ೋ° $it °ೋ•❖══╗" },
        LineArtTemplate("cyber_bracket", "⟨ Cyber HUD ⟩", "Pro") { "⟪⚡ $it ⚡⟫" },
        LineArtTemplate("sakura_bloom", "🌸 Sakura Bloom 🌸", "Aesthetic") { "｡･:*:･ﾟ★ $it ★ﾟ･:*:･｡" },
        LineArtTemplate("pro_bio_card", "📋 Pro Bio Card", "Pro") { t ->
            val clean = t.ifBlank { "Smart Finance Life" }
            "╭─── ❖ ───╮\n  👑 $clean\n  ✦ Verified Pro\n╰─── ❖ ───╯"
        }
    )

    val kaomojiAndArt: List<Pair<String, String>> = listOf(
        "Happy Sparkle" to "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧",
        "Cool Shades" to "(⌐■_■)",
        "Victory Cheer" to "٩(ˊᗜˋ*)و",
        "In Love" to "(｡♥‿♥｡)",
        "Classic Shrug" to "¯\\_(ツ)_/¯",
        "Kawaii UwU" to "✧･ﾟ: *✧･ﾟ♡*(ᵘʷᵘ)*♡･ﾟ✧*:･ﾟ✧",
        "Facepalm / Thinking" to "(－‸ლ) ...hmm",
        "Rich / Cash" to "[̲̅$̲̅(̲̅ιοο̲̅)̲̅$̲̅]",
        "Champion" to "🏆 ╰(°▽°)╯ 🏆",
        "Flex Strong" to "ᕙ(⇀‸↼‶)ᕗ",
        "Table Flip" to "(╯°□°)╯︵ ┻━┻",
        "Put Table Back" to "┬─┬ノ( º _ ºノ)",
        "Magic Wizard" to "(∩^o^)⊃━☆ﾟ.*･｡ﾟ",
        "Blushing Cute" to "(⁄ ⁄•⁄ω⁄•⁄ ⁄)",
        "Wink Star" to "(ゝω・)★",
        "Salute Pro" to "(￣^￣)ゞ",
        "Bear Hug" to "ʕっ•ᴥ•ʔっ",
        "Cat Kitty" to "(=^･ω･^=)",
        "Dog Puppy" to "∪･ω･∪",
        "Music Vibe" to "♪┏(・o･)┛♪┗( ･o･)┓♪",
        "Gaming Focus" to "🎮 (ง •̀_•́)ง",
        "Fire Hype" to "🔥 (ﾉ≧∀≦)ﾉ 🔥",
        "Sleepy Goodnight" to "(∪｡∪)｡｡｡zzZ",
        "Crown VIP Banner" to "═════ ◈ ═════\n   👑 VIP 👑\n═════ ◈ ═════",
        "Royal Divider" to "━━━━━━━ ❖ ━━━━━━━",
        "Dotted Separator" to "•·················•·················•",
        "Wave Separator" to "˜”*°•.˜”*°• •°*”˜.•°*”˜",
        "Starry Divider" to "★━━━━━━━━━━━━━━━━★",
        "Heart Divider" to "♡━━━━━━━━━━━━━━━━♡",
        "Floral Divider" to "✿•──────────•✿",
        "Arrow Divider" to "»»————-　★　————-««",
        "Music Equalizer" to "ılı.lıllılı.ıllı.ılı.lıllılı.ıllı"
    )

    val leftRightDecorations: List<NameDecorationPair> = listOf(
        NameDecorationPair("none", "Plain", "", ""),
        NameDecorationPair("royal_wings", "꧁ Royal ꧂", "꧁༒☬ ", " ☬༒꧂"),
        NameDecorationPair("angel_wings", "༺ Angel ༻", "༺ ", " ༻"),
        NameDecorationPair("crown_vip", "👑 Crown", "👑 ", " 👑"),
        NameDecorationPair("queen_crown", "♛ Queen", "♛ ", " ♛"),
        NameDecorationPair("esports_clan", "亗 Clan", "亗 ", " 亗"),
        NameDecorationPair("sniper", "▄︻デ Sniper", "▄︻デ ", " ══━一"),
        NameDecorationPair("katana", "⚔ Blade", "⚔ ", " ⚔"),
        NameDecorationPair("fire", "🔥 Flame", "🔥 ", " 🔥"),
        NameDecorationPair("lightning", "⚡ Volt", "⚡ ", " ⚡"),
        NameDecorationPair("jp_frame", "『 Japan 』", "『 ", " 』"),
        NameDecorationPair("thick_bracket", "【 Bold 】", "【 ", " 】"),
        NameDecorationPair("angle", "《 Angle 》", "《 ", " 》"),
        NameDecorationPair("sparkle", "✦ Sparkle", "✧･ﾟ ", " ﾟ･✧"),
        NameDecorationPair("star_orbit", "★ Star", "★彡 ", " 彡★"),
        NameDecorationPair("heart", "♥ Heart", "ღ ", " ღ"),
        NameDecorationPair("butterfly", "🦋 Wings", "Ƹ̵̡Ӝ̵̨̄Ʒ ", " Ƹ̵̡Ӝ̵̨̄Ʒ"),
        NameDecorationPair("diamond", "💎 VIP", "◈💎 ", " 💎◈"),
        NameDecorationPair("sakura", "🌸 Blossom", "✿ ", " ✿"),
        NameDecorationPair("moon", "☾ Moon", "☾⋆ ", " ⋆☽"),
        NameDecorationPair("arrows", "» Focus «", "»»— ", " —««"),
        NameDecorationPair("music", "♪ Audio", "♪ ", " ♫"),
        NameDecorationPair("gradient", "░▒▓ Glow", "░▒▓ ", " ▓▒░"),
        NameDecorationPair("verified", "✔ Verified", "【✔】 ", " 【✔】"),
        NameDecorationPair("skull", "☠ Toxic", "☠ ", " ☠"),
        NameDecorationPair("dragon", "🐉 Dragon", "🐉 ", " 🐉"),
        NameDecorationPair("eagle", "🦅 Apex", "🦅 ", " 🦅"),
        NameDecorationPair("shield", "🛡 Guard", "🛡 ", " 🛡")
    )

    fun buildDecoratedName(
        rawText: String,
        fontPreset: StylishFontPreset,
        decoration: NameDecorationPair,
        extraSparkles: Boolean = false
    ): String {
        val core = fontPreset.transform(rawText.ifBlank { "PRO GAMER" })
        val wrapped = "${decoration.left}$core${decoration.right}".trim()
        return if (extraSparkles) "✨ $wrapped ✨" else wrapped
    }
}
