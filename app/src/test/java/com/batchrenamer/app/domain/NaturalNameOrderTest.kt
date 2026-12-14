package com.batchrenamer.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalNameOrderTest {

    @Test
    fun `natural order keeps numbers in numeric order`() {
        val names = listOf("5_10", "5_2", "5_100", "5_1", "5_3", "5_11")

        val sorted = sortedNames(names, SortOrder.NAME_ASC)

        assertEquals(
            listOf("5_1", "5_2", "5_3", "5_10", "5_11", "5_100"),
            sorted,
        )
    }

    @Test
    fun `descending order mirrors natural ascending order`() {
        val names = listOf("file2.jpg", "file10.jpg", "file1.jpg")

        assertEquals(
            listOf("file10.jpg", "file2.jpg", "file1.jpg"),
            names.sortedWith { first, second ->
                NaturalNameComparator.compare(second, first)
            },
        )
    }

    @Test
    fun `leading zeroes do not change numeric ordering`() {
        val sorted = sortedNames(
            listOf("clip010.mp4", "clip2.mp4", "clip001.mp4", "clip1.mp4"),
            SortOrder.NAME_ASC,
        )

        assertEquals(
            listOf("clip1.mp4", "clip001.mp4", "clip2.mp4", "clip010.mp4"),
            sorted,
        )
    }

    @Test
    fun `letters compare case insensitively`() {
        val sorted = sortedNames(
            listOf("Chapter_2.jpg", "chapter_10.jpg", "Chapter_1.jpg"),
            SortOrder.NAME_ASC,
        )

        assertEquals(
            listOf("Chapter_1.jpg", "Chapter_2.jpg", "chapter_10.jpg"),
            sorted,
        )
    }

    @Test
    fun `strings without digits fall back to text comparison`() {
        val comparator = NaturalNameComparator
        assertTrue(comparator.compare("alpha", "beta") < 0)
        assertTrue(comparator.compare("beta", "alpha") > 0)
    }
}
