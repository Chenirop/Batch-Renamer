package com.batchrenamer.app.domain

import java.util.Locale

/**
 * Compares names using natural-number ordering. Digit runs are compared by
 * their numeric value instead of character-by-character, so 5_2 sorts before
 * 5_10 and 5_100. Letter runs are compared case-insensitively.
 */
object NaturalNameComparator : Comparator<String> {
    override fun compare(first: String, second: String): Int = naturalCompare(first, second)
}

fun naturalCompare(first: String, second: String): Int {
    var firstIndex = 0
    var secondIndex = 0

    while (firstIndex < first.length && secondIndex < second.length) {
        val firstChar = first[firstIndex]
        val secondChar = second[secondIndex]

        if (firstChar.isDigit() && secondChar.isDigit()) {
            val firstDigitStart = firstIndex
            while (firstIndex < first.length && first[firstIndex].isDigit()) {
                firstIndex++
            }
            val secondDigitStart = secondIndex
            while (secondIndex < second.length && second[secondIndex].isDigit()) {
                secondIndex++
            }

            var firstSignificant = firstDigitStart
            while (firstSignificant < firstIndex && first[firstSignificant] == '0') {
                firstSignificant++
            }
            var secondSignificant = secondDigitStart
            while (secondSignificant < secondIndex && second[secondSignificant] == '0') {
                secondSignificant++
            }

            val firstDigitCount = firstIndex - firstSignificant
            val secondDigitCount = secondIndex - secondSignificant
            if (firstDigitCount != secondDigitCount) {
                return firstDigitCount.compareTo(secondDigitCount)
            }

            for (offset in 0 until firstDigitCount) {
                val comparison =
                    first[firstSignificant + offset].compareTo(second[secondSignificant + offset])
                if (comparison != 0) {
                    return comparison
                }
            }

            // Same numeric value: fewer leading zeroes sorts first.
            val firstTotalDigits = firstIndex - firstDigitStart
            val secondTotalDigits = secondIndex - secondDigitStart
            if (firstTotalDigits != secondTotalDigits) {
                return firstTotalDigits.compareTo(secondTotalDigits)
            }
        } else {
            val comparison = firstChar.lowercaseChar().compareTo(secondChar.lowercaseChar())
            if (comparison != 0) {
                return comparison
            }
            firstIndex++
            secondIndex++
        }
    }

    if (firstIndex < first.length) return 1
    if (secondIndex < second.length) return -1
    return first.compareTo(second)
}

fun sortedNames(names: List<String>, order: SortOrder, locale: Locale = Locale.ROOT): List<String> {
    return when (order) {
        SortOrder.ORIGINAL -> names
        SortOrder.NAME_ASC -> names.sortedWith(NaturalNameComparator)
        SortOrder.NAME_DESC -> names.sortedWith { first, second ->
            NaturalNameComparator.compare(second, first)
        }
    }
}
