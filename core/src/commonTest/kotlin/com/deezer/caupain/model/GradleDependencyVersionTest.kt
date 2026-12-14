/*
 * MIT License
 *
 * Copyright (c) 2025 Deezer
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.deezer.caupain.model

import com.deezer.caupain.toStaticVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GradleDependencyVersionTest {

    private fun checkParsing(
        text: String,
        expectedVersion: GradleDependencyVersion
    ) {
        assertEquals(
            expected = expectedVersion,
            actual = GradleDependencyVersion(text)
        )
    }

    @Test
    fun testExact() {
        checkParsing("1.3", GradleDependencyVersion.Exact("1.3"))
        checkParsing("1.3.0-beta3", GradleDependencyVersion.Exact("1.3.0-beta3"))
        checkParsing(
            "1.0-20150201.131010-1",
            GradleDependencyVersion.Exact("1.0-20150201.131010-1")
        )
    }

    @Test
    fun testExactSorting() {
        val versions = listOf(
            "1.1",
            "1.1.2",
            "1.1.2-rc",
            "1.1.2.202505142326",
            "1.1.2-dev",
        )
        val parsedVersions = versions.map { versionText ->
            GradleDependencyVersion(versionText) as GradleDependencyVersion.Exact
        }
        assertEquals(
            expected = listOf(
                parsedVersions[0],
                parsedVersions[4],
                parsedVersions[2],
                parsedVersions[1],
                parsedVersions[3],
            ),
            actual = parsedVersions.sorted()
        )
    }

    @Test
    fun testRangeParsing() {
        fun String?.toBound(isExclusive: Boolean): GradleDependencyVersion.Range.Bound? {
            return this?.let { value ->
                GradleDependencyVersion.Range.Bound(
                    value = GradleDependencyVersion(value) as GradleDependencyVersion.Static,
                    isExclusive = isExclusive
                )
            }
        }

        fun checkBounds(
            text: String,
            lowerBound: String?,
            upperBound: String?,
            isLowerBoundExclusive: Boolean = false,
            isUpperBoundExclusive: Boolean = false,
        ) {
            val range = GradleDependencyVersion(text) as GradleDependencyVersion.Range
            assertEquals(lowerBound.toBound(isLowerBoundExclusive), range.lowerBound)
            assertEquals(upperBound.toBound(isUpperBoundExclusive), range.upperBound)
        }
        checkBounds(
            text = "[1.1, 2.0]",
            lowerBound = "1.1",
            upperBound = "2.0",
            isLowerBoundExclusive = false,
            isUpperBoundExclusive = false
        )
        checkBounds(
            text = "(1.1, 2.0)",
            lowerBound = "1.1",
            upperBound = "2.0",
            isLowerBoundExclusive = true,
            isUpperBoundExclusive = true
        )
        checkBounds(
            text = "(1.2, 1.5]",
            lowerBound = "1.2",
            upperBound = "1.5",
            isLowerBoundExclusive = true,
            isUpperBoundExclusive = false
        )
        checkBounds(
            text = "[1.1, 2.0)",
            lowerBound = "1.1",
            upperBound = "2.0",
            isLowerBoundExclusive = false,
            isUpperBoundExclusive = true
        )
        checkBounds(
            text = "]1.2, 1.5]",
            lowerBound = "1.2",
            upperBound = "1.5",
            isLowerBoundExclusive = true,
            isUpperBoundExclusive = false
        )
        checkBounds(
            text = "[1.1, 2.0[",
            lowerBound = "1.1",
            upperBound = "2.0",
            isLowerBoundExclusive = false,
            isUpperBoundExclusive = true
        )
        assertIs<GradleDependencyVersion.Unknown>(
            GradleDependencyVersion("[1.+,2.+)")
        )
        assertIs<GradleDependencyVersion.Unknown>(
            GradleDependencyVersion("[1,2],[3)")
        )
    }

    @Test
    fun testRangeUnionParsing() {
        val union = GradleDependencyVersion("(,1.0],[1.2,)")
        assertIs<GradleDependencyVersion.RangeUnion>(union)
        assertEquals(2, union.ranges.size)
        assertTrue("0.5".toStaticVersion() in union)
        assertTrue("1.0".toStaticVersion() in union)
        assertFalse("1.1".toStaticVersion() in union)
        assertTrue("1.2".toStaticVersion() in union)
        assertTrue("2.0".toStaticVersion() in union)
        assertFalse(union.isUpdate("1.1".toStaticVersion()))
        assertFalse(union.isUpdate("3.0".toStaticVersion()))

        val hole = GradleDependencyVersion("(,1.1),(1.1,)")
        assertIs<GradleDependencyVersion.RangeUnion>(hole)
        assertTrue("1.0".toStaticVersion() in hole)
        assertFalse("1.1".toStaticVersion() in hole)
        assertTrue("1.2".toStaticVersion() in hole)
        assertFalse(hole.isUpdate("1.1".toStaticVersion()))

        val bounded = GradleDependencyVersion("[1,2], [3,4)")
        assertIs<GradleDependencyVersion.RangeUnion>(bounded)
        assertTrue("1.5".toStaticVersion() in bounded)
        assertFalse("2.5".toStaticVersion() in bounded)
        assertTrue("3.5".toStaticVersion() in bounded)
        assertFalse("4".toStaticVersion() in bounded)
        assertFalse(bounded.isUpdate("2.5".toStaticVersion()))
        assertTrue(bounded.isUpdate("4".toStaticVersion()))
        assertTrue(bounded.isUpdate("5".toStaticVersion()))
    }

    @Test
    fun testHardRange() {
        val hard = GradleDependencyVersion("[1.0]")
        assertIs<GradleDependencyVersion.Range>(hard)
        assertFalse(hard.isStatic)
        assertEquals("[1.0]", hard.text)
        assertTrue("1.0".toStaticVersion() in hard)
        assertFalse("1.1".toStaticVersion() in hard)
        assertFalse(hard.isUpdate("0.9".toStaticVersion()))
        assertTrue(hard.isUpdate("1.1".toStaticVersion()))
        assertIs<GradleDependencyVersion.Range>(GradleDependencyVersion("[ 1.0 ]"))
        assertIs<GradleDependencyVersion.Range>(GradleDependencyVersion("[1.0-SNAPSHOT]"))
        assertIs<GradleDependencyVersion.Unknown>(GradleDependencyVersion("[1.+]"))

        val union = GradleDependencyVersion("[1.0],[2.0,)")
        assertIs<GradleDependencyVersion.RangeUnion>(union)
        assertTrue("1.0".toStaticVersion() in union)
        assertFalse("1.5".toStaticVersion() in union)
        assertTrue("2.5".toStaticVersion() in union)
    }

    @Test
    fun testPrefixParsing() {
        val prefix = GradleDependencyVersion("1.3+")
        assertIs<GradleDependencyVersion.Prefix>(prefix)
        assertEquals(GradleDependencyVersion.Exact("1.3"), prefix.baseVersion)
        assertTrue(GradleDependencyVersion.Exact("1.3") in prefix)
        assertTrue(GradleDependencyVersion.Exact("1.3.5") in prefix)
        assertFalse(GradleDependencyVersion.Exact("1.4.1") in prefix)
        assertEquals(
            expected = GradleDependencyVersion.Exact("1.3"),
            actual = (GradleDependencyVersion("1.3.+") as GradleDependencyVersion.Prefix).baseVersion
        )
        assertNull((GradleDependencyVersion("+") as GradleDependencyVersion.Prefix).baseVersion)
    }

    @Test
    fun testLatestParsing() {
        checkParsing("latest.release", GradleDependencyVersion.Latest("latest.release"))
        checkParsing("latest.integration", GradleDependencyVersion.Latest("latest.integration"))
    }

    @Test
    fun testSnapshotParsing() {
        val snapshot = GradleDependencyVersion("1.3-SNAPSHOT")
        assertIs<GradleDependencyVersion.Snapshot>(snapshot)
        assertEquals(snapshot.exactVersion, GradleDependencyVersion.Exact("1.3"))
    }
}
