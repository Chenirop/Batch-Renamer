package com.batchrenamer.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NamingPlannerTest {

    private fun source(id: String, name: String) = PlanSource(documentId = id, displayName = name)

    private fun plan(
        sources: List<PlanSource>,
        settings: NamingSettings,
        order: SortOrder = SortOrder.NAME_ASC,
        children: List<String> = sources.map { it.displayName },
    ): RenamePlan = NamingPlanner.buildPlan(
        sources = sources,
        allChildNames = children,
        settings = settings,
        order = order,
    )

    @Test
    fun `mode A uses plain increasing numbers and preserves extensions`() {
        val result = plan(
            sources = listOf(source("a", "a.jpg"), source("b", "b.png")),
            settings = NamingSettings(),
        )

        assertEquals(listOf("1.jpg", "2.png"), result.items.map { it.targetName })
        assertEquals(2, result.changedCount)
        assertTrue(result.canExecute)
    }

    @Test
    fun `mode B uses a custom prefix`() {
        val result = plan(
            sources = listOf(source("a", "a.jpg"), source("b", "b.jpg"), source("c", "c.jpg")),
            settings = NamingSettings(prefix = "Chapter_", digits = "0"),
            order = SortOrder.ORIGINAL,
        )

        assertEquals(
            listOf("Chapter_1.jpg", "Chapter_2.jpg", "Chapter_3.jpg"),
            result.items.map { it.targetName },
        )
        assertTrue(result.canExecute)
    }

    @Test
    fun `mode C pads numbers with zeroes`() {
        val result = plan(
            sources = listOf(source("a", "a.jpg"), source("b", "b.jpg"), source("c", "c.jpg")),
            settings = NamingSettings(digits = "3"),
            order = SortOrder.ORIGINAL,
        )

        assertEquals(
            listOf("001.jpg", "002.jpg", "003.jpg"),
            result.items.map { it.targetName },
        )
    }

    @Test
    fun `start step and padding are applied together`() {
        val result = plan(
            sources = listOf(source("a", "a.jpg"), source("b", "b.jpg"), source("c", "c.jpg")),
            settings = NamingSettings(startNumber = "5", step = "5", digits = "2"),
            order = SortOrder.ORIGINAL,
        )

        assertEquals(listOf("05.jpg", "10.jpg", "15.jpg"), result.items.map { it.targetName })
    }

    @Test
    fun `extension can be omitted`() {
        val result = plan(
            sources = listOf(source("a", "a.jpg")),
            settings = NamingSettings(keepExtension = false),
        )

        assertEquals("1", result.items.single().targetName)
    }

    @Test
    fun `extension handles hidden files and multi dot names`() {
        assertEquals(".gz", NamingPlanner.extensionOf("archive.tar.gz"))
        assertEquals(".JPG", NamingPlanner.extensionOf("photo.JPG"))
        assertEquals("", NamingPlanner.extensionOf("README"))
        assertEquals("", NamingPlanner.extensionOf(".hidden"))
        assertEquals("", NamingPlanner.extensionOf("file."))
    }

    @Test
    fun `name ascending uses natural order and numbers files accordingly`() {
        val result = plan(
            sources = listOf(
                source("a", "5_10.jpg"),
                source("b", "5_2.jpg"),
                source("c", "5_1.jpg"),
                source("d", "5_100.jpg"),
            ),
            settings = NamingSettings(digits = "2"),
            order = SortOrder.NAME_ASC,
        )

        assertEquals(
            listOf("5_1.jpg", "5_2.jpg", "5_10.jpg", "5_100.jpg"),
            result.items.map { it.source.displayName },
        )
        assertEquals(listOf("01.jpg", "02.jpg", "03.jpg", "04.jpg"), result.items.map { it.targetName })
    }

    @Test
    fun `name descending uses natural order and numbers files accordingly`() {
        val result = plan(
            sources = listOf(
                source("a", "5_2.jpg"),
                source("b", "5_10.jpg"),
                source("c", "5_1.jpg"),
            ),
            settings = NamingSettings(),
            order = SortOrder.NAME_DESC,
        )

        assertEquals(
            listOf("5_10.jpg", "5_2.jpg", "5_1.jpg"),
            result.items.map { it.source.displayName },
        )
    }

    @Test
    fun `original order is preserved`() {
        val result = plan(
            sources = listOf(source("z", "z.jpg"), source("a", "a.jpg")),
            settings = NamingSettings(),
            order = SortOrder.ORIGINAL,
        )

        assertEquals(listOf("z.jpg", "a.jpg"), result.items.map { it.source.displayName })
    }

    @Test
    fun `existing child with target name is a conflict`() {
        val result = plan(
            sources = listOf(source("a", "a.jpg")),
            settings = NamingSettings(keepExtension = false),
            children = listOf("a.jpg", "1"),
        )

        assertEquals(1, result.conflictCount)
        assertFalse(result.canExecute)
        assertTrue(result.items.single().conflict!!.contains("同名"))
    }

    @Test
    fun `existing directory name with generated target is a conflict`() {
        val result = plan(
            sources = listOf(source("a", "a.jpg")),
            settings = NamingSettings(prefix = "docs", keepExtension = false),
            children = listOf("a.jpg", "docs1"),
        )

        assertEquals(1, result.conflictCount)
        assertFalse(result.canExecute)
    }

    @Test
    fun `target owned by another file that moves away is allowed`() {
        val result = plan(
            sources = listOf(source("a", "a.jpg"), source("b", "1.jpg")),
            settings = NamingSettings(digits = "0"),
            order = SortOrder.ORIGINAL,
        )

        // a.jpg -> 1.jpg, 1.jpg -> 2.jpg: 1.jpg is vacated by the second file.
        assertEquals(listOf("1.jpg", "2.jpg"), result.items.map { it.targetName })
        assertEquals(0, result.conflictCount)
        assertTrue(result.canExecute)
    }

    @Test
    fun `invalid prefix is reported`() {
        val result = plan(
            sources = listOf(source("a", "a.jpg")),
            settings = NamingSettings(prefix = "bad/name_"),
        )

        assertTrue(result.errors.any { it.contains("前缀") })
        assertFalse(result.canExecute)
    }

    @Test
    fun `zero step is rejected`() {
        val result = plan(
            sources = listOf(source("a", "a.jpg")),
            settings = NamingSettings(step = "0"),
        )

        assertTrue(result.errors.any { it.contains("步长") })
        assertFalse(result.canExecute)
    }

    @Test
    fun `negative start is rejected`() {
        val result = plan(
            sources = listOf(source("a", "a.jpg")),
            settings = NamingSettings(startNumber = "-1"),
        )

        assertTrue(result.errors.any { it.contains("起始数字") })
        assertFalse(result.canExecute)
    }

    @Test
    fun `padding above twelve is rejected`() {
        val result = plan(
            sources = listOf(source("a", "a.jpg")),
            settings = NamingSettings(digits = "13"),
        )

        assertTrue(result.errors.any { it.contains("位数") })
        assertFalse(result.canExecute)
    }

    @Test
    fun `target same as source is a no-op and is not counted as changed`() {
        val result = plan(
            sources = listOf(source("a", "1.jpg")),
            settings = NamingSettings(),
            children = listOf("1.jpg"),
        )

        assertEquals(0, result.changedCount)
        assertTrue(result.items.single().isNoOp)
        assertTrue(result.canExecute)
    }

    @Test
    fun `case-only rename of the same file is allowed and is a change`() {
        val result = plan(
            sources = listOf(source("a", "Photo1")),
            settings = NamingSettings(prefix = "photo", keepExtension = false),
            children = listOf("Photo1"),
        )

        assertEquals("photo1", result.items.single().targetName)
        assertFalse(result.items.single().isNoOp)
        assertEquals(0, result.conflictCount)
        assertTrue(result.canExecute)
    }

    @Test
    fun `names that differ only by case are treated as a conflict`() {
        val result = plan(
            sources = listOf(source("a", "Photo1")),
            settings = NamingSettings(prefix = "photo", keepExtension = false),
            children = listOf("Photo1", "PHOTO1"),
        )

        assertEquals(1, result.conflictCount)
        assertFalse(result.canExecute)
    }

    @Test
    fun `empty folder produces a clear error`() {
        val result = plan(
            sources = emptyList(),
            settings = NamingSettings(),
            children = emptyList(),
        )

        assertTrue(result.errors.isNotEmpty())
        assertFalse(result.canExecute)
    }

    @Test
    fun `failed validation is never executable`() {
        val result = plan(
            sources = listOf(source("a", "a.jpg")),
            settings = NamingSettings(step = "0"),
        )

        assertTrue(result.items.isNotEmpty())
        assertFalse(result.canExecute)
        assertTrue(result.errors.isNotEmpty())
    }
}
