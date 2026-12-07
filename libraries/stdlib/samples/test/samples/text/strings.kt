package samples.text

import samples.*
import kotlin.test.*

class Strings {

    @Suppress("DEPRECATION")
    @Sample
    fun capitalize() {
        assertPrints("abcd".capitalize(), "Abcd")
        assertPrints("Abcd".capitalize(), "Abcd")
    }

    @Suppress("DEPRECATION")
    @Sample
    fun decapitalize() {
        assertPrints("abcd".decapitalize(), "abcd")
        assertPrints("Abcd".decapitalize(), "abcd")
    }

    @Sample
    fun replaceFirstChar() {
        assertPrints("kotlin".replaceFirstChar { it.uppercase() }, "Kotlin")

        val sentence = "Welcome to Kotlin!"
        val words = sentence.split(' ');
        assertPrints(words.joinToString(separator = "_") { word -> word.replaceFirstChar { it.lowercase() } }, "welcome_to_kotlin!")
    }

    @Sample
    fun repeat() {
        assertPrints("Word".repeat(4), "WordWordWordWord")
        assertPrints("Word".repeat(0), "")
    }

    @Sample
    fun trimIndent() {
        val withoutIndent =
                """
                    ABC
                    123
                    456
                """.trimIndent()
        assertPrints(withoutIndent, "ABC\n123\n456")
    }

    @Sample
    fun trimMargin() {
        val withoutMargin1 = """ABC
                        |123
                        |456""".trimMargin()
        assertPrints(withoutMargin1, "ABC\n123\n456")

        val withoutMargin2 = """
            #XYZ
            #foo
            #bar
        """.trimMargin("#")
        assertPrints(withoutMargin2, "XYZ\nfoo\nbar")
    }

    @Sample
    fun chunked() {
        val dnaFragment = "ATTCGCGGCCGCCAA"

        val codons = dnaFragment.chunked(3)

        assertPrints(codons, "[ATT, CGC, GGC, CGC, CAA]")
    }

    @Sample
    fun chunkedSequence() {
        val dnaFragment = "ATTCGCCAAXXX"
        val knownAcids = setOf("ATT", "CGC", "CAA") // XXX would cause error if processed
        val codons = dnaFragment.chunkedSequence(3).onEach { check(it in knownAcids) }
        val firstTwo = codons.take(2).toList()

        assertPrints(firstTwo, "[ATT, CGC]")
    }

    @Sample
    fun chunkedTransform() {
        val codonTable = mapOf("ATT" to "Isoleucine", "CAA" to "Glutamine", "CGC" to "Arginine", "GGC" to "Glycine")
        val dnaFragment = "ATTCGCGGCCGCCAA"

        val proteins = dnaFragment.chunked(3) { codon: CharSequence -> codonTable[codon.toString()] ?: error("Unknown codon") }

        assertPrints(proteins, "[Isoleucine, Arginine, Glycine, Arginine, Glutamine]")
    }

    @Sample
    fun chunkedTransformToSequence() {
        val codonTable = mapOf("ATT" to "Isoleucine", "CAA" to "Glutamine", "CGC" to "Arginine", "GGC" to "Glycine")
        val dnaFragment = "ATTCGCGGCCGCCAACGG"

        val proteins = dnaFragment.chunkedSequence(3) { codon: CharSequence -> codonTable[codon.toString()] ?: error("Unknown codon") }

        // sequence is evaluated lazily, so that unknown codon is not reached
        assertPrints(proteins.take(5).toList(), "[Isoleucine, Arginine, Glycine, Arginine, Glutamine]")
    }

    @Sample
    fun groupBy() {
        val text = "a1B2c3"
        val byCategory = text.groupBy { if (it.isDigit()) "digits" else "letters" }

        assertPrints(byCategory, "{letters=[a, B, c], digits=[1, 2, 3]}")
    }

    @Sample
    fun groupByTo() {
        val text = "a1B2c3"
        val destination = mutableMapOf("letters" to mutableListOf('x'))
        val result = text.groupByTo(destination) { if (it.isDigit()) "digits" else "letters" }

        // Characters are appended to existing groups, and new groups are added as needed.
        assertPrints(destination, "{letters=[x, a, B, c], digits=[1, 2, 3]}")
        assertSame(destination, result)
    }

    @Sample
    fun groupByKeysAndValues() {
        val text = "a1B2c3"
        val uppercaseByCategory = text.groupBy(
            keySelector = { if (it.isDigit()) "digits" else "letters" },
            valueTransform = { it.uppercase() }
        )

        assertPrints(uppercaseByCategory, "{letters=[A, B, C], digits=[1, 2, 3]}")
    }

    @Sample
    fun groupByToWithValueTransform() {
        val text = "a1B2c3"
        val destination = mutableMapOf("letters" to mutableListOf("X"))
        val result = text.groupByTo(
            destination,
            keySelector = { if (it.isDigit()) "digits" else "letters" },
            valueTransform = { it.uppercase() }
        )

        // The destination contains the transformed strings rather than the original characters.
        assertPrints(destination, "{letters=[X, A, B, C], digits=[1, 2, 3]}")
        assertSame(destination, result)
    }

    @Sample
    fun elementAt() {
        val string = "kotlin"
        assertPrints(string.elementAt(0), "k")
        assertPrints(string.elementAt(5), "n")
        assertFailsWith<IndexOutOfBoundsException> { string.elementAt(-1) }
        assertFailsWith<IndexOutOfBoundsException> { string.elementAt(6) }

        val empty = ""
        assertFailsWith<IndexOutOfBoundsException> { empty.elementAt(0) }
    }

    @Sample
    fun elementAtOrElse() {
        val phone = "+263783"

        // in-bounds indices return the character at that position
        assertPrints(phone.elementAtOrElse(0) { 'X' }, "+")
        assertPrints(phone.elementAtOrElse(phone.lastIndex) { 'X' }, "3")

        // an out-of-bounds index evaluates the fallback lambda
        assertPrints(phone.elementAtOrElse(-1) { if (it < 0) '<' else '>' }, "<")
        assertPrints(phone.elementAtOrElse(8) { if (it < 0) '<' else '>' }, ">")

        // empty string always evaluates the fallback lambda
        assertPrints("".elementAtOrElse(0) { 'X' }, "X")
    }

    @Sample
    fun elementAtOrNull() {
        val lion = "Lion"

        // safe access returns char at the given index
        assertPrints(lion.elementAtOrNull(0), "L")
        assertPrints(lion.elementAtOrNull(lion.lastIndex), "n")

        // index out of bounds returns null
        assertPrints(lion.elementAtOrNull(-1), "null")
        assertPrints(lion.elementAtOrNull(20), "null")

        // empty string always returns null
        assertPrints("".elementAtOrNull(0), "null")
    }

    @Sample
    fun filter() {
        val text = "a1b2c3d4e5"

        val textWithOnlyDigits = text.filter { it.isDigit() }

        assertPrints(textWithOnlyDigits, "12345")
    }

    @Sample
    fun filterTo() {
        val text = "a1b2c3"
        val destination = StringBuilder()

        text.filterTo(destination) { it.isDigit() }

        assertPrints(destination, "123")
    }

    @Sample
    fun filterNot() {
        val text = "a1b2c3d4e5"

        val textWithoutDigits = text.filterNot { it.isDigit() }

        assertPrints(textWithoutDigits, "abcde")
    }

    @Sample
    fun filterNotTo() {
        val text = "a1b2c3"
        val destination = StringBuilder()

        text.filterNotTo(destination) { it.isDigit() }

        assertPrints(destination, "abc")
    }

    @Sample
    fun find() {
        val text = "a1b2c3d4e5"

        assertPrints(text.find { it.isLetter() }, "a")
        assertPrints(text.find { it.isDigit() }, "1")
        assertPrints(text.find { it.isUpperCase() }, "null")
        assertPrints("".find { it.isLowerCase() }, "null")
    }

    @Sample
    fun findLast() {
        val text = "a1b2c3d4e5"

        assertPrints(text.findLast { it.isLetter() }, "e")
        assertPrints(text.findLast { it.isUpperCase() }, "null")
        assertPrints("".findLast { it.isLowerCase() }, "null")
    }

    @Sample
    fun zip() {
        val stringA = "abcd"
        val stringB = "zyx"
        assertPrints(stringA zip stringB, "[(a, z), (b, y), (c, x)]")
    }

    @Sample
    fun zipWithTransform() {
        val stringA = "abcd"
        val stringB = "zyx"
        val result = stringA.zip(stringB) { a, b -> "$a$b" }
        assertPrints(result, "[az, by, cx]")
    }

    @Sample
    fun associate() {
        val string = "bonne journée"
        // associate each character with its code
        val result = string.associate { char -> char to char.code }
        // notice each letter occurs only once
        assertPrints(result, "{b=98, o=111, n=110, e=101,  =32, j=106, u=117, r=114, é=233}")
    }

    @Sample
    fun associateBy() {
        val string = "bonne journée"
        // associate each character by its code
        val result = string.associateBy { char -> char.code }
        // notice each char code occurs only once
        assertPrints(result, "{98=b, 111=o, 110=n, 101=e, 32= , 106=j, 117=u, 114=r, 233=é}")
    }

    @Sample
    fun associateByWithValueTransform() {
        val string = "bonne journée"
        // associate each character by the code of its upper case equivalent and transform the character to upper case
        val result = string.associateBy({ char -> char.uppercaseChar().code }, { char -> char.uppercaseChar() })
        // notice each char code occurs only once
        assertPrints(result, "{66=B, 79=O, 78=N, 69=E, 32= , 74=J, 85=U, 82=R, 201=É}")
    }

    @Sample
    fun associateByTo() {
        val string = "bonne journée"
        // associate each character by its code
        val result = mutableMapOf<Int, Char>()
        string.associateByTo(result) { char -> char.code }
        // notice each char code occurs only once
        assertPrints(result, "{98=b, 111=o, 110=n, 101=e, 32= , 106=j, 117=u, 114=r, 233=é}")
    }

    @Sample
    fun associateByToWithValueTransform() {
        val string = "bonne journée"
        // associate each character by the code of its upper case equivalent and transform the character to upper case
        val result = mutableMapOf<Int, Char>()
        string.associateByTo(result, { char -> char.uppercaseChar().code }, { char -> char.uppercaseChar() })
        // notice each char code occurs only once
        assertPrints(result, "{66=B, 79=O, 78=N, 69=E, 32= , 74=J, 85=U, 82=R, 201=É}")
    }

    @Sample
    fun associateTo() {
        val string = "bonne journée"
        // associate each character with its code
        val result = mutableMapOf<Char, Int>()
        string.associateTo(result) { char -> char to char.code }
        // notice each letter occurs only once
        assertPrints(result, "{b=98, o=111, n=110, e=101,  =32, j=106, u=117, r=114, é=233}")
    }

    @Sample
    fun associateWith() {
        val string = "bonne journée"
        // associate each character with its code
        val result = string.associateWith { char -> char.code }
        // notice each letter occurs only once
        assertPrints(result, "{b=98, o=111, n=110, e=101,  =32, j=106, u=117, r=114, é=233}")
    }

    @Sample
    fun associateWithTo() {
        val string = "bonne journée"
        // associate each character with its code
        val result = mutableMapOf<Char, Int>()
        string.associateWithTo(result) { char -> char.code }
        // notice each letter occurs only once
        assertPrints(result, "{b=98, o=111, n=110, e=101,  =32, j=106, u=117, r=114, é=233}")
    }

    @Sample
    fun partition() {
        fun isVowel(c: Char) = "aeuio".contains(c, ignoreCase = true)
        val string = "Discussion"
        val result = string.partition(::isVowel)
        assertPrints(result, "(iuio, Dscssn)")
    }

    @Sample
    fun stringToByteArray() {
        val charset = Charsets.UTF_8
        val byteArray = "Hello".toByteArray(charset)
        assertPrints(byteArray.contentToString(), "[72, 101, 108, 108, 111]")
        assertPrints(byteArray.toString(charset), "Hello")
    }

    @Sample
    fun lowercase() {
        assertPrints("Iced frappé!".lowercase(), "iced frappé!")
    }

    @Sample
    fun uppercase() {
        assertPrints("Iced frappé!".uppercase(), "ICED FRAPPÉ!")
    }

    @Sample
    fun padStart() {
        val padWithSpace = "125".padStart(5)
        assertPrints("'$padWithSpace'", "'  125'")

        val padWithChar = "a".padStart(5, '.')
        assertPrints("'$padWithChar'", "'....a'")

        // string is returned as is, when its length is greater than the specified
        val noPadding = "abcde".padStart(3)
        assertPrints("'$noPadding'", "'abcde'")
    }

    @Sample
    fun padEnd() {
        val padWithSpace = "125".padEnd(5)
        assertPrints("'$padWithSpace'", "'125  '")

        val padWithChar = "a".padEnd(5, '.')
        assertPrints("'$padWithChar'", "'a....'")

        // string is returned as is, when its length is greater than the specified
        val noPadding = "abcde".padEnd(3)
        assertPrints("'$noPadding'", "'abcde'")
    }

    @Sample
    fun clearStringBuilder() {
        val builder = StringBuilder()
        builder.append("content").append(1)
        assertPrints(builder, "content1")

        builder.clear()
        assertPrints(builder, "")
    }

    @Sample
    fun stringIfEmpty() {
        val empty = ""

        val emptyOrNull: String? = empty.ifEmpty { null }
        assertPrints(emptyOrNull, "null")

        val emptyOrDefault = empty.ifEmpty { "default" }
        assertPrints(emptyOrDefault, "default")

        val nonEmpty = "abc"
        val sameString = nonEmpty.ifEmpty { "def" }
        assertTrue(nonEmpty === sameString)
    }

    @Sample
    fun stringIfBlank() {
        val blank = "    "

        val blankOrNull: String? = blank.ifBlank { null }
        assertPrints(blankOrNull, "null")

        val blankOrDefault = blank.ifBlank { "default" }
        assertPrints(blankOrDefault, "default")

        val nonBlank = "abc"
        val sameString = nonBlank.ifBlank { "def" }
        assertTrue(nonBlank === sameString)
    }

    @Sample
    fun stringIsBlank() {
        fun validateName(name: String): String {
            if (name.isBlank()) throw IllegalArgumentException("Name cannot be blank")
            return name
        }

        assertPrints(validateName("Adam"), "Adam")
        assertFails { validateName("") }
        assertFails { validateName("  \t\n") }
    }

    @Sample
    fun stringIsNotBlank() {
        fun validateName(name: String): String {
            require(name.isNotBlank()) { "Name cannot be blank" }
            return name
        }

        assertPrints(validateName("Adam"), "Adam")
        assertFails { validateName("") }
        assertFails { validateName("  \t\n") }
    }

    @Sample
    fun stringIsNullOrBlank() {
        fun validateName(name: String?): String {
            if (name.isNullOrBlank()) throw IllegalArgumentException("Name cannot be blank")
            // name is not nullable here anymore due to a smart cast after calling isNullOrBlank
            return name
        }

        assertPrints(validateName("Adam"), "Adam")
        assertFails { validateName(null) }
        assertFails { validateName("") }
        assertFails { validateName("  \t\n") }
    }

    @Sample
    fun stringIsEmpty() {
        fun markdownLink(title: String, url: String) =
            if (title.isEmpty()) url else "[$title]($url)"

        // plain link
        assertPrints(markdownLink(title = "", url = "https://kotlinlang.org"), "https://kotlinlang.org")

        // link with custom title
        assertPrints(markdownLink(title = "Kotlin Language", url = "https://kotlinlang.org"), "[Kotlin Language](https://kotlinlang.org)")
    }

    @Sample
    fun stringIsNotEmpty() {
        fun markdownLink(title: String, url: String) =
            if (title.isNotEmpty()) "[$title]($url)" else url

        // plain link
        assertPrints(markdownLink(title = "", url = "https://kotlinlang.org"), "https://kotlinlang.org")

        // link with custom title
        assertPrints(markdownLink(title = "Kotlin Language", url = "https://kotlinlang.org"), "[Kotlin Language](https://kotlinlang.org)")
    }


    @Sample
    fun stringIsNullOrEmpty() {
        fun markdownLink(title: String?, url: String) =
            if (title.isNullOrEmpty()) url else "[$title]($url)"

        // plain link
        assertPrints(markdownLink(title = null, url = "https://kotlinlang.org"), "https://kotlinlang.org")

        // link with custom title
        assertPrints(markdownLink(title = "Kotlin Language", url = "https://kotlinlang.org"), "[Kotlin Language](https://kotlinlang.org)")
    }

    @Sample
    fun commonPrefixWith() {
        assertPrints("Hot_Coffee".commonPrefixWith("Hot_cocoa"), "Hot_")
        assertPrints("Hot_Coffee".commonPrefixWith("Hot_cocoa", true), "Hot_Co")
        assertPrints("Hot_Coffee".commonPrefixWith("Iced_Coffee"), "")
    }

    @Sample
    fun commonSuffixWith() {
        assertPrints("Hot_Tea".commonSuffixWith("iced_tea"), "ea")
        assertPrints("Hot_Tea".commonSuffixWith("iced_tea", true), "_Tea")
        assertPrints("Hot_Tea".commonSuffixWith("Hot_Coffee"), "")
    }

    @Sample
    fun take() {
        val string = "<<<First Grade>>>"
        assertPrints(string.take(8), "<<<First")
        assertPrints(string.takeLast(8), "Grade>>>")
        assertPrints(string.takeWhile { !it.isLetter() }, "<<<")
        assertPrints(string.takeLastWhile { !it.isLetter() }, ">>>")
    }

    @Sample
    fun drop() {
        val string = "<<<First Grade>>>"
        assertPrints(string.drop(6), "st Grade>>>")
        assertPrints(string.dropLast(6), "<<<First Gr")
        assertPrints(string.dropWhile { !it.isLetter() }, "First Grade>>>")
        assertPrints(string.dropLastWhile { !it.isLetter() }, "<<<First Grade")
    }

    @Sample
    fun map() {
        val string = "kotlin"
        assertPrints(string.map { it.uppercaseChar() }, "[K, O, T, L, I, N]")
    }

    @Sample
    fun flatMap() {
        val text = "ab"

        val fragments = text.flatMap { char -> listOf("$char", "$char$char") }

        assertPrints(fragments, "[a, aa, b, bb]")
    }

    @Sample
    fun flatMapTo() {
        val text = "ab"
        val destination = mutableListOf<String>()

        text.flatMapTo(destination) { char -> listOf("$char", "$char$char") }

        assertPrints(destination, "[a, aa, b, bb]")
    }

    @Sample
    fun allWithPredicate() {
        val string = "Kotlin"
        // All characters are letters
        assertTrue(string.all { it.isLetter() })
        // Not all of them are lowercase, though
        assertFalse(string.all { it.isLowerCase() })
        // And there are definitely no digits
        assertFalse(string.all { it.isDigit() })

        // For an empty string `all` always return `true`
        assertTrue("".all { true })
        assertTrue("".all { false })
    }

    @Sample
    fun anyWithPredicate() {
        val string = "Kotlin"
        // All characters are letters
        assertTrue(string.any { it.isLetter() })
        // Some of them are lowercase letters
        assertTrue(string.any { it.isLowerCase() })
        // But there are no digits among them
        assertFalse(string.any { it.isDigit() })

        // For an empty string `any` always return `false`
        assertFalse("".any { true })
        assertFalse("".any { false })
    }

    @Sample
    fun noneWithPredicate() {
        val string = "Kotlin"
        // All characters are letters
        assertFalse(string.none { it.isLetter() })
        // Some of them are lowercase letters
        assertFalse(string.none { it.isLowerCase() })
        // But there are no digits among them, thus none returns true only for this predicate
        assertTrue(string.none { it.isDigit() })

        // For an empty string `none` always return `true`
        assertTrue("".none { true })
        assertTrue("".none { false })
    }

    @Sample
    fun any() {
        // any is synonymous to !isEmpty()
        assertTrue("str".any())
        assertFalse("".any())
    }

    @Sample
    fun none() {
        // none is synonymous to isEmpty()
        assertFalse("str".none())
        assertTrue("".none())
    }

    @Sample
    fun indexOf() {
        fun matchDetails(inputString: String, whatToFind: String, startIndex: Int = 0): String {
            val matchIndex = inputString.indexOf(whatToFind, startIndex)
            return "Searching for '$whatToFind' in '$inputString' starting at position $startIndex: " +
                    if (matchIndex >= 0) "Found at $matchIndex" else "Not found"
        }

        val inputString = "Never ever give up"
        val toFind = "ever"

        assertPrints(matchDetails(inputString, toFind), "Searching for 'ever' in 'Never ever give up' starting at position 0: Found at 1")
        assertPrints(matchDetails(inputString, toFind, 2), "Searching for 'ever' in 'Never ever give up' starting at position 2: Found at 6")
        assertPrints(matchDetails(inputString, toFind, 10), "Searching for 'ever' in 'Never ever give up' starting at position 10: Not found")
    }

    @Sample
    fun lastIndexOf() {
        fun matchDetails(inputString: String, whatToFind: String, startIndex: Int = inputString.length - 1): String {
            val matchIndex = inputString.lastIndexOf(whatToFind, startIndex)
            return "Searching for the last '$whatToFind' in '$inputString' starting at position $startIndex: " +
                    if (matchIndex >= 0) "Found at $matchIndex" else "Not found"
        }

        val inputString = "Never ever give up"
        val toFind = "ever"

        assertPrints(matchDetails(inputString, toFind), "Searching for the last 'ever' in 'Never ever give up' starting at position 17: Found at 6")
        assertPrints(matchDetails(inputString, toFind, 0), "Searching for the last 'ever' in 'Never ever give up' starting at position 0: Not found")
        assertPrints(matchDetails(inputString, toFind, 5), "Searching for the last 'ever' in 'Never ever give up' starting at position 5: Found at 1")
    }

    @Sample
    fun contains() {
        val string = "Kotlin 2.2.0"
        assertTrue("K" in string)

        // The string only contains capital K
        assertFalse("k" in string)
        // However, it will be located if the case is ignored
        assertTrue(string.contains("k", ignoreCase = true))

        // Every string contains an empty string
        assertTrue("" in string)
        // The string contains itself ...
        assertTrue(string in string)
        // ... even if it is empty
        assertTrue("" in "")

        // String's prefix is shorter than a string, so it can't contain it
        assertFalse(string in "Kotlin")
    }

    @Sample
    fun containsChar() {
        val text = "kotlin"

        // The string contains lowercase 'k'
        assertTrue('k' in text)

        // The string does not contain uppercase 'K' (case-sensitive check)
        assertFalse('K' in text)

        // However, it will be located if the case is ignored
        assertTrue(text.contains('K', ignoreCase = true))

        // The string does not contain 'z'
        assertFalse('z' in text)
    }

    @Sample
    fun first() {
        val string = "Kotlin 1.4.0"
        assertPrints(string.first(), "K")
        assertPrints(string.first { it.isDigit() }, "1")
        assertPrints(string.firstOrNull { it > 'z' }, "null")
        assertFailsWith<NoSuchElementException> { string.first { it > 'z' } }

        val emptyString = ""
        assertPrints(emptyString.firstOrNull(), "null")
        assertFailsWith<NoSuchElementException> { emptyString.first() }
    }
    
    @Sample
    fun last() {
        val string = "Kotlin 1.4.0"
        assertPrints(string.last(), "0")
        assertPrints(string.last { it.isLetter() }, "n")
        assertPrints(string.lastOrNull { it > 'z' }, "null")
        assertFails { string.last { it > 'z' } }

        val emptyString = ""
        assertPrints(emptyString.lastOrNull(), "null")
        assertFails { emptyString.last() }
    }

    @Sample
    fun replace() {
        val inputString0 = "Mississippi"
        val inputString1 = "Insufficient data for meaningful answer."

        assertPrints(inputString0.replace('s', 'z'), "Mizzizzippi")
        assertPrints(inputString1.replace("data", "information"), "Insufficient information for meaningful answer.")
    }

    @Sample
    fun contentEquals() {
        val stringBuilder = StringBuilder()
        stringBuilder.append("Kot").append("lin")
        assertPrints(stringBuilder, "Kotlin")
        assertTrue(stringBuilder contentEquals "Kotlin")

        stringBuilder.setCharAt(0, 'k')
        assertPrints(stringBuilder, "kotlin")
        assertFalse("Kotlin".contentEquals(stringBuilder))
        assertTrue("Kotlin".contentEquals(stringBuilder, ignoreCase = true))
    }

    @Sample
    fun toBooleanStrict() {
        assertPrints("true".toBooleanStrict(), "true")
        assertFails { "True".toBooleanStrict() }
        assertFails { "TRUE".toBooleanStrict() }

        assertPrints("false".toBooleanStrict(), "false")
        assertFails { "False".toBooleanStrict() }
        assertFails { "FALSE".toBooleanStrict() }

        assertFails { "abc".toBooleanStrict() }
    }

    @Sample
    fun toBooleanStrictOrNull() {
        assertPrints("true".toBooleanStrictOrNull(), "true")
        assertPrints("True".toBooleanStrictOrNull(), "null")
        assertPrints("TRUE".toBooleanStrictOrNull(), "null")

        assertPrints("false".toBooleanStrictOrNull(), "false")
        assertPrints("False".toBooleanStrictOrNull(), "null")
        assertPrints("FALSE".toBooleanStrictOrNull(), "null")

        assertPrints("abc".toBooleanStrictOrNull(), "null")
    }

    @Sample
    fun splitToSequence() {
        val colors = "green, red , brown&blue, orange, pink&green"
        val regex = "[,\\s]+".toRegex()

        val mixedColor = colors.splitToSequence(regex)
            .onEach { println(it) }
            .firstOrNull { it.contains('&') }

        assertPrints(mixedColor, "brown&blue")
    }

    @Sample
    fun splitWithStringDelimiters() {
        val multiCharDelimiter = "apple--banana--cherry".split("--")
        assertPrints(multiCharDelimiter, "[apple, banana, cherry]")

        val multipleSplit = "apple->banana;;cherry:::orange".split("->", ";;", ":::")
        assertPrints(multipleSplit, "[apple, banana, cherry, orange]")

        val longerDelimiterFirst = "apple<-banana<--cherry".split("<--", "<-")
        assertPrints(longerDelimiterFirst, "[apple, banana, cherry]")

        val shorterDelimiterFirst = "apple<-banana<--cherry".split("<-", "<--")
        assertPrints(shorterDelimiterFirst, "[apple, banana, -cherry]")

        val limitSplit = "a->b->c->d->e".split("->", limit = 3)
        assertPrints(limitSplit, "[a, b, c->d->e]")

        val emptyInputResult = "".split("sep")
        assertTrue(emptyInputResult == listOf(""))

        val emptyDelimiterSplit = "abc".split("")
        assertPrints(emptyDelimiterSplit, "[, a, b, c, ]")

        val mixedCase = "abcXYZdef".split("xyz")
        assertPrints(mixedCase, "[abcXYZdef]")  // No match with case sensitivity

        val mixedCaseIgnored = "abcXYZdef".split("xyz", ignoreCase = true)
        assertPrints(mixedCaseIgnored, "[abc, def]")  // Matches with case insensitivity

        val emptyResults = "##a##b##c##".split("##")
        assertPrints(emptyResults, "[, a, b, c, ]")

        val consecutiveSeparators = "a--b------c".split("--")
        assertPrints(consecutiveSeparators, "[a, b, , , c]")
    }

    @Sample
    fun splitToSequenceWithStringDelimiters() {
        fun Sequence<String>.toPrettyString() = joinToString(", ", "[", "]")

        val multiCharDelimiter = "apple--banana--cherry".splitToSequence("--").toPrettyString()
        assertPrints(multiCharDelimiter, "[apple, banana, cherry]")

        val multipleSplit = "apple->banana;;cherry:::orange".splitToSequence("->", ";;", ":::").toPrettyString()
        assertPrints(multipleSplit, "[apple, banana, cherry, orange]")

        val longerDelimiterFirst = "apple<-banana<--cherry".splitToSequence("<--", "<-").toPrettyString()
        assertPrints(longerDelimiterFirst, "[apple, banana, cherry]")

        val shorterDelimiterFirst = "apple<-banana<--cherry".splitToSequence("<-", "<--").toPrettyString()
        assertPrints(shorterDelimiterFirst, "[apple, banana, -cherry]")

        val limitSplit = "a->b->c->d->e".splitToSequence("->", limit = 3).toPrettyString()
        assertPrints(limitSplit, "[a, b, c->d->e]")

        val emptyInputResult = "".splitToSequence("sep").toList()
        assertTrue(emptyInputResult == listOf(""))

        val emptyDelimiterSplit = "abc".splitToSequence("").toPrettyString()
        assertPrints(emptyDelimiterSplit, "[, a, b, c, ]")

        val mixedCase = "abcXYZdef".splitToSequence("xyz").toPrettyString()
        assertPrints(mixedCase, "[abcXYZdef]")  // No match with case sensitivity

        val mixedCaseIgnored = "abcXYZdef".splitToSequence("xyz", ignoreCase = true).toPrettyString()
        assertPrints(mixedCaseIgnored, "[abc, def]")  // Matches with case insensitivity

        val emptyResults = "##a##b##c##".splitToSequence("##").toPrettyString()
        assertPrints(emptyResults, "[, a, b, c, ]")

        val consecutiveSeparators = "a--b------c".splitToSequence("--").toPrettyString()
        assertPrints(consecutiveSeparators, "[a, b, , , c]")
    }

    @Sample
    fun splitWithCharDelimiters() {
        val commaSplit = "apple,banana,cherry".split(',')
        assertPrints(commaSplit, "[apple, banana, cherry]")

        val charSplit = "apple,banana;cherry".split(',', ';')
        assertPrints(charSplit, "[apple, banana, cherry]")

        val limitSplit = "a,b,c,d,e".split(',', limit = 3)
        assertPrints(limitSplit, "[a, b, c,d,e]")

        val emptyInputResult = "".split('|')
        assertTrue(emptyInputResult == listOf(""))

        val mixedCase = "abcXdef".split('x')
        assertPrints(mixedCase, "[abcXdef]")  // No match with case sensitivity

        val mixedCaseIgnored = "abcXdef".split('x', ignoreCase = true)
        assertPrints(mixedCaseIgnored, "[abc, def]")  // Matches with case insensitivity

        val emptyResults = ",a,b,c,".split(',')
        assertPrints(emptyResults, "[, a, b, c, ]")

        val consecutiveSeparators = "a,,b,,,c".split(',')
        assertPrints(consecutiveSeparators, "[a, , b, , , c]")
    }

    @Sample
    fun splitToSequenceWithCharDelimiters() {
        fun Sequence<String>.toPrettyString() = joinToString(", ", "[", "]")

        val commaSplit = "apple,banana,cherry".splitToSequence(',').toPrettyString()
        assertPrints(commaSplit, "[apple, banana, cherry]")

        val charSplit = "apple,banana;cherry".splitToSequence(',', ';').toPrettyString()
        assertPrints(charSplit, "[apple, banana, cherry]")

        val limitSplit = "a,b,c,d,e".splitToSequence(',', limit = 3).toPrettyString()
        assertPrints(limitSplit, "[a, b, c,d,e]")

        val emptyInputResult = "".splitToSequence('|').toList()
        assertTrue(emptyInputResult == listOf(""))

        val mixedCase = "abcXdef".splitToSequence('x').toPrettyString()
        assertPrints(mixedCase, "[abcXdef]")  // No match with case sensitivity

        val mixedCaseIgnored = "abcXdef".splitToSequence('x', ignoreCase = true).toPrettyString()
        assertPrints(mixedCaseIgnored, "[abc, def]")  // Matches with case insensitivity

        val emptyResults = ",a,b,c,".splitToSequence(',').toPrettyString()
        assertPrints(emptyResults, "[, a, b, c, ]")

        val consecutiveSeparators = "a,,b,,,c".splitToSequence(',').toPrettyString()
        assertPrints(consecutiveSeparators, "[a, , b, , , c]")
    }

    @Sample
    fun splitWithRegex() {
        val digitSplit = "apple123banana456cherry".split(Regex("\\d+"))
        assertPrints(digitSplit, "[apple, banana, cherry]")

        val wordBoundarySplit = "The quick brown fox".split(Regex("\\s+"))
        assertPrints(wordBoundarySplit, "[The, quick, brown, fox]")

        val limitSplit = "a,b,c,d,e".split(Regex(","), limit = 3)
        assertPrints(limitSplit, "[a, b, c,d,e]")

        val patternGroups = "abc-123def_456ghi".split(Regex("[\\-_]\\d+"))
        assertPrints(patternGroups, "[abc, def, ghi]")

        val caseInsensitiveSplit = "Apple123Banana45CHERRY".split(Regex("[a-z]+", RegexOption.IGNORE_CASE))
        assertPrints(caseInsensitiveSplit, "[, 123, 45, ]")

        val emptyInputResult = "".split(Regex("sep"))
        assertTrue(emptyInputResult == listOf(""))

        val emptyDelimiterSplit = "abc".split(Regex(""))
        assertPrints(emptyDelimiterSplit, "[, a, b, c, ]")

        val splitByMultipleSpaces = "a  b    c".split(Regex("\\s+"))
        assertPrints(splitByMultipleSpaces, "[a, b, c]")

        val splitBySingleSpace = "a  b    c".split(Regex("\\s"))
        assertPrints(splitBySingleSpace, "[a, , b, , , , c]")
    }

    @Sample
    fun encodeToByteArray() {
        val format = HexFormat { bytes { groupSeparator = " "; bytesPerGroup = 1 } }

        // \u00a0 is a non-breaking space
        val str = "Kòtlin\u00a02.1.255"

        // The original string contains 14 characters, but some of them are represented with multiple UTF-8 code units
        val byteArray = str.encodeToByteArray()
        assertPrints(byteArray.toHexString(format), "4b c3 b2 74 6c 69 6e c2 a0 32 2e 31 2e 32 35 35")

        // Replacing all "wide" characters with some ASCII ones results in a byte sequence matching the length of the string
        val byteArrayWithAsciiCharacters = str.replace("\u00a0", " ").replace("ò", "o").encodeToByteArray()
        assertPrints(byteArrayWithAsciiCharacters.toHexString(format), "4b 6f 74 6c 69 6e 20 32 2e 31 2e 32 35 35")

        val byteArrayWithVersion = str.encodeToByteArray(startIndex = 7)
        assertPrints(byteArrayWithVersion.toHexString(format), "32 2e 31 2e 32 35 35")

        val byteArrayWithoutTheVersion = str.encodeToByteArray(startIndex = 0, endIndex = 6)
        assertPrints(byteArrayWithoutTheVersion.toHexString(format), "4b c3 b2 74 6c 69 6e")
    }

    @Sample
    fun substringFromStartIndex() {
        val str = "abcde"
        assertPrints(str.substring(0), "abcde")
        assertPrints(str.substring(1), "bcde")
        // startIndex exceeds the string length
        assertFailsWith<IndexOutOfBoundsException> { str.substring(6) }
    }

    @Sample
    fun substringByStartAndEndIndices() {
        val str = "abcde"
        assertPrints(str.substring(0, 0), "")
        assertPrints(str.substring(0, 1), "a")
        assertPrints(str.substring(5, 5), "")
        // endIndex exceeds string length
        assertFailsWith<IndexOutOfBoundsException> { str.substring(0, 6) }
        // endIndex is smaller than the startIndex
        assertFailsWith<IndexOutOfBoundsException> { str.substring(1, 0) }
    }

    @Sample
    fun startsWithPrefixCaseSensitive() {
        val str = "abcde"
        assertTrue(str.startsWith("abc"))
        assertFalse(str.startsWith("ABC"))
        assertFalse(str.startsWith("bcd"))
        assertFalse(str.startsWith("abcdef"))
    }

    @Sample
    fun startsWithPrefixCaseInsensitive() {
        val str = "abcde"
        assertTrue(str.startsWith("abc", ignoreCase = true))
        assertTrue(str.startsWith("ABC", ignoreCase = true))
        assertFalse(str.startsWith("bcd", ignoreCase = true))
    }

    @Sample
    fun startsWithPrefixAtPositionCaseSensitive() {
        val str = "abcde"
        assertFalse(str.startsWith("abc", startIndex = 1))
        assertFalse(str.startsWith("BCD", startIndex = 1))
        assertTrue(str.startsWith("bcd", startIndex = 1))
    }

    @Sample
    fun startsWithPrefixAtPositionCaseInsensitive() {
        val str = "abcde"
        assertFalse(str.startsWith("abc", startIndex = 1, ignoreCase = true))
        assertTrue(str.startsWith("bcd", startIndex = 1, ignoreCase = true))
        assertTrue(str.startsWith("BCD", startIndex = 1, ignoreCase = true))
    }

    @Sample
    fun endsWithSuffixCaseSensitive() {
        val str = "abcde"
        assertTrue(str.endsWith("cde"))
        assertFalse(str.endsWith("CDE"))
        assertFalse(str.endsWith("bcd"))
        assertFalse(str.endsWith("_abcde"))
    }

    @Sample
    fun endsWithSuffixCaseInsensitive() {
        val str = "abcde"
        assertTrue(str.endsWith("cde", ignoreCase = true))
        assertTrue(str.endsWith("CDE", ignoreCase = true))
        assertFalse(str.endsWith("bcd", ignoreCase = true))
    }

    @Sample
    fun replaceWithExpression() {
        val text = "The events are on 15-09-2024 and 16-10-2024."
        // Regex to match dates in dd-mm-yyyy format
        val dateRegex = "(?<day>\\d{2})-(?<month>\\d{2})-(?<year>\\d{4})".toRegex()
        // Replacement expression that puts day, month and year values in the ISO 8601 recommended yyyy-mm-dd format
        val replacement = "\${year}-\${month}-\${day}"

        // Replacing all occurrences of dates from dd-mm-yyyy to yyyy-mm-dd format
        assertPrints(text.replace(dateRegex, replacement), "The events are on 2024-09-15 and 2024-10-16.")

        // One can also reference the matched groups by index
        assertPrints(text.replace(dateRegex, "$3-$2-$1"), "The events are on 2024-09-15 and 2024-10-16.")

        // Using a backslash to include the special character '$' as a literal in the result
        assertPrints(text.replace(dateRegex, "$3-\\$2-$1"), "The events are on 2024-\$2-15 and 2024-\$2-16.")
    }

    @Sample
    fun replaceFirstWithExpression() {
        val text = "The events are on 15-09-2024 and 16-10-2024."
        // Regex to match dates in dd-mm-yyyy format
        val dateRegex = "(?<day>\\d{2})-(?<month>\\d{2})-(?<year>\\d{4})".toRegex()
        // Replacement expression that puts day, month and year values in the ISO 8601 recommended yyyy-mm-dd format
        val replacement = "\${year}-\${month}-\${day}"

        // Replacing the first occurrence of a date from dd-mm-yyyy to yyyy-mm-dd format
        assertPrints(text.replaceFirst(dateRegex, replacement), "The events are on 2024-09-15 and 16-10-2024.")

        // One can also reference the matched groups by index
        assertPrints(text.replaceFirst(dateRegex, "$3-$2-$1"), "The events are on 2024-09-15 and 16-10-2024.")

        // Using a backslash to include the special character '$' as a literal in the result
        assertPrints(text.replaceFirst(dateRegex, "$3-\\$2-$1"), "The events are on 2024-\$2-15 and 16-10-2024.")
    }

    @Sample
    fun removeRangeString() {
        val text = "Hello, world!"

        // Removing the range that correspond to the "world" substring
        assertPrints(text.removeRange(startIndex = 7, endIndex = 12), "Hello, !")

        // Also possible to remove using a Range
        assertPrints(text.removeRange(7..11), "Hello, !")

        // The original string is not changed
        assertPrints(text, "Hello, world!")

        // Throws if startIndex is greater than endIndex
        assertFails { text.removeRange(startIndex = 7, endIndex = 4) }
        // Throws if startIndex or endIndex is out of range of the string indices
        assertFails { text.removeRange(startIndex = 7, endIndex = 20) }
    }

    @Sample
    fun removeRangeCharSequence() {
        val text = StringBuilder("Hello, world!")

        // Removing the range that correspond to the "world" subsequence
        assertPrints(text.removeRange(startIndex = 7, endIndex = 12), "Hello, !")

        // Also possible to remove using a Range
        assertPrints(text.removeRange(7..11), "Hello, !")

        // The original char sequence is not changed
        assertPrints(text, "Hello, world!")

        // Throws if startIndex is greater than endIndex
        assertFails { text.removeRange(startIndex = 7, endIndex = 4) }
        // Throws if startIndex or endIndex is out of range of the char sequence indices
        assertFails { text.removeRange(startIndex = 7, endIndex = 20) }
    }

    @Suppress("KotlinConstantConditions")
    @Sample
    fun stringEquals() {
        assertTrue("" == "")
        assertTrue("abc" == "abc")

        assertFalse("abc" == "abcd")
        assertFalse("abc" == "Abc")
        // If a character's case doesn't matter, strings could be compared in a case-insensitive manner
        assertTrue("abc".equals("Abc", ignoreCase = true))

        val builder = StringBuilder("abc")
        assertPrints(builder, "abc")
        // Although the builder holds the same character sequence, it is not a String
        assertFalse("abc".equals(builder))
    }

    @Sample
    fun stringPlus() {
        assertPrints("Ko" + "dee", "Kodee")
        // 2 is not a string, but plus concatenates its string representation with the "Kotlin " string
        assertPrints("Kotlin " + 2, "Kotlin 2")
        // list is converted to a String first and then concatenated with the "Numbers: " string
        assertPrints("Numbers: " + listOf(1, 2, 3), "Numbers: [1, 2, 3]")
    }

    @Sample
    fun nullableStringPlus() {
        // null is not a string, but plus concatenates its string representation with the "Hello" string
        assertPrints(null + "Hello", "nullHello")
        assertPrints(null + null, "nullnull")
        // list is converted to a String first and then concatenated with the "Numbers: " string
        assertPrints("Numbers: " + listOf(1, 2, 3), "Numbers: [1, 2, 3]")
    }

    @Sample
    fun replaceRange() {
        val text = "Hello, world!"

        // Replacing the range that corresponds to the "world" substring with "Kotlin"
        assertPrints(text.replaceRange(startIndex = 7, endIndex = 12, replacement = "Kotlin"), "Hello, Kotlin!")

        // Also possible to replace using a Range
        assertPrints(text.replaceRange(7..11, replacement = "Kotlin"), "Hello, Kotlin!")

        // Empty replacement effectively removes the range
        assertPrints(text.replaceRange(7..11, ""), "Hello, !")

        // Replacing at the end of the string: endIndex is exclusive
        assertPrints(text.replaceRange(0, 5, "Hey"), "Hey, world!")

        // But for the overload accepting the range, range's end is inclusive (thus the comma is also replaced)
        assertPrints(text.replaceRange(0..5, "Hey"), "Hey world!")

        // Throws if startIndex is greater than endIndex
        assertFails { text.replaceRange(startIndex = 7, endIndex = 4, replacement = "Kotlin") }
        // Throws if startIndex or endIndex is out of the string indices range
        assertFails { text.replaceRange(startIndex = 7, endIndex = 20, replacement = "Kotlin") }
        // For ranges, the end is inclusive, so it has to be lower than the length of a char sequence
        assertFails { text.replaceRange(7..text.length, replacement = "Kotlin") }
    }

    @Sample
    fun removeSurroundingPrefixSuffixString() {
        val textString = "[content]"
        assertPrints(textString.removeSurrounding("[", "]"), "content")
        // Does not start with prefix
        assertPrints("content]".removeSurrounding("[", "]"), "content]")
        // Does not end with suffix
        assertPrints("[content".removeSurrounding("[", "]"), "[content")
        // Does not start or end with prefix/suffix
        assertPrints("content".removeSurrounding("[", "]"), "content")
        // Empty content
        assertPrints("[]".removeSurrounding("[", "]"), "")
        // Different delimiters
        assertPrints("<content>".removeSurrounding("[", "]"), "<content>")
    }

    @Sample
    fun removeSurroundingPrefixSuffixCharSequence() {
        val textCharSequence: CharSequence = StringBuilder("[content]")
        assertPrints(textCharSequence.removeSurrounding("[", "]"), "content")
        // Does not start with prefix
        assertPrints(StringBuilder("content]").removeSurrounding("[", "]"), "content]")
        // Does not end with suffix
        assertPrints(StringBuilder("[content").removeSurrounding("[", "]"), "[content")
        // Does not start or end with prefix/suffix
        assertPrints(StringBuilder("content").removeSurrounding("[", "]"), "content")
        // Empty content
        assertPrints(StringBuilder("[]").removeSurrounding("[", "]"), "")
        // Different delimiters
        assertPrints(StringBuilder("<content>").removeSurrounding("[", "]"), "<content>")
    }

    @Sample
    fun removeSurroundingDelimiterString() {
        val textString = "***content***"
        assertPrints(textString.removeSurrounding("***"), "content")
        // Does not end with delimiter
        assertPrints("##content".removeSurrounding("##"), "##content")
        // Does not start with delimiter
        assertPrints("content##".removeSurrounding("##"), "content##")
        // No delimiters
        assertPrints("content".removeSurrounding("##"), "content")
        // Empty content
        assertPrints("****".removeSurrounding("**"), "")
        // Delimiter is single char, removes only one pair
        assertPrints("!!!content!!!".removeSurrounding("!"), "!!content!!")
    }

    @Sample
    fun removeSurroundingDelimiterCharSequence() {
        val textCharSequence: CharSequence = StringBuilder("***content***")
        assertPrints(textCharSequence.removeSurrounding("***"), "content")
        // Does not end with delimiter
        assertPrints(StringBuilder("##content").removeSurrounding("##"), "##content")
        // Does not start with delimiter
        assertPrints(StringBuilder("content##").removeSurrounding("##"), "content##")
        // No delimiters
        assertPrints(StringBuilder("content").removeSurrounding("##"), "content")
        // Empty content
        assertPrints(StringBuilder("****").removeSurrounding("**"), "")
        // Delimiter is single char, removes only one pair
        assertPrints(StringBuilder("!!!content!!!").removeSurrounding("!"), "!!content!!")
    }

    @Sample
    fun indexOfFirst() {
        val string = "Kotlin knowledge"

        assertPrints(string.indexOfFirst { it == 'K' }, "0")
        assertPrints(string.indexOfFirst { it == 'k' }, "7")
        assertPrints(string.indexOfFirst { it == 'n' }, "5")
        assertPrints(string.indexOfFirst { it == ' ' }, "6")
        assertPrints(string.indexOfFirst { it == 'z' }, "-1")

        val emptyString = "";
        assertPrints(emptyString.indexOfFirst { it == 'z' }, "-1")
    }

    @Sample
    fun indexOfLast() {
        val string = "Kotlin knowledge"

        assertPrints(string.indexOfLast { it == 'K' }, "0")
        assertPrints(string.indexOfLast { it == 'k' }, "7")
        assertPrints(string.indexOfLast { it == 'n' }, "8")
        assertPrints(string.indexOfLast { it == ' ' }, "6")
        assertPrints(string.indexOfLast { it == 'z' }, "-1")

        val emptyString = "";
        assertPrints(emptyString.indexOfLast { it == 'z' }, "-1")
    }

    @Sample
    fun maxWith() {
        // Returns true if max character in string is '9' or less 
        // and min character in string is '0' or greater
        fun String.isNumeric(): Boolean {
            return this.maxWith(compareBy { it }) <= '9'
                && this.minWith(compareBy { it }) >= '0'
        }
    
        // Returns true if max character in string is less than or equal to upperBound
        // and min character in string is greater than or equal to lowerBound
        fun String.isBetweenLetters(lowerBound: Char, upperBound: Char): Boolean {
            return this.maxWith(compareBy { it }) <= upperBound
                && this.minWith(compareBy { it }) >= lowerBound
        }
    
        assertEquals("12345".isNumeric(), true)
        assertEquals("12a3b".isNumeric(), false)
        
        assertEquals("xyzyzx".isBetweenLetters('x', 'z'), true)
        assertEquals("abcdefg".isBetweenLetters('a', 'f'), false)
        
        // throw NoSuchElementException if the char sequence is empty
        assertFailsWith<NoSuchElementException> { "".maxWith(compareBy { it }) }
    }

    @Sample
    fun maxWithOrNull() {
        // Returns true if max character in string is '9' or less 
        // and min character in string is '0' or greater
        fun String.isNumeric(): Boolean {
            // Only null when string is empty
            return this.maxWithOrNull(compareBy { it }) ?: ' ' <= '9'
                && this.minWithOrNull(compareBy { it }) ?: ' ' >= '0'
        }
    
        // Returns true if max character in string is less than or equal to upperBound
        // and min character in string is greater than or equal to lowerBound
        fun String.isBetweenLetters(lowerBound: Char, upperBound: Char): Boolean {
            return this.maxWithOrNull(compareBy { it }) ?: ' ' <= upperBound
                && this.minWithOrNull(compareBy { it }) ?: ' '>= lowerBound
        }
    
        assertEquals("12345".isNumeric(), true)
        assertEquals("12a3b".isNumeric(), false)
        assertEquals("".isNumeric(), false)
        
        assertEquals("xyzyzx".isBetweenLetters('x', 'z'), true)
        assertEquals("abcdefg".isBetweenLetters('a', 'f'), false)
        assertEquals("".isBetweenLetters('a', 'f'), false)
    
        // return null if the char sequence is empty
        assertEquals("".maxWithOrNull(compareBy { it }), null)
    }

    @Sample
    fun minWith() {
        // Returns true if max character in string is '9' or less 
        // and min character in string is '0' or greater
        fun String.isNumeric(): Boolean {
            return this.maxWith(compareBy { it }) <= '9'
                && this.minWith(compareBy { it }) >= '0';
        }
    
        // Returns true if max character in string is less than or equal to upperBound
        // and min character in string is greater than or equal to lowerBound
        fun String.isBetweenLetters(lowerBound: Char, upperBound: Char): Boolean {
            return this.maxWith(compareBy { it }) <= upperBound
                && this.minWith(compareBy { it }) >= lowerBound
        }
    
        assertEquals("12345".isNumeric(), true)
        assertEquals("12a3b".isNumeric(), false)
        
        assertEquals("xyzyzx".isBetweenLetters('x', 'z'), true)
        assertEquals("abcdefg".isBetweenLetters('a', 'f'), false)
        
        // throw NoSuchElementException if the char sequence is empty
        assertFailsWith<NoSuchElementException> { "".minWith(compareBy { it }) }
    }

    @Sample
    fun minWithOrNull() {
        // Returns true if max character in string is '9' or less 
        // and min character in string is '0' or greater
        fun String.isNumeric(): Boolean {
            // Only null when string is empty
            return this.maxWithOrNull(compareBy { it }) ?: ' ' <= '9'
                && this.minWithOrNull(compareBy { it }) ?: ' ' >= '0'
        }
    
        // Returns true if max character in string is less than or equal to upperBound
        // and min character in string is greater than or equal to lowerBound
        fun String.isBetweenLetters(lowerBound: Char, upperBound: Char): Boolean {
            return this.maxWithOrNull(compareBy { it }) ?: ' ' <= upperBound
                && this.minWithOrNull(compareBy { it }) ?: ' '>= lowerBound
        }
    
        assertEquals("12345".isNumeric(), true)
        assertEquals("12a3b".isNumeric(), false)
        assertEquals("".isNumeric(), false)
        
        assertEquals("xyzyzx".isBetweenLetters('x', 'z'), true)
        assertEquals("abcdefg".isBetweenLetters('a', 'f'), false)
        assertEquals("".isBetweenLetters('a', 'f'), false)
    
        // return null if the char sequence is empty
        assertEquals("".minWithOrNull(compareBy { it }), null)
    }

}
