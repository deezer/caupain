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
        fun v(text: String) = GradleDependencyVersion(text) as GradleDependencyVersion.Static

        val union = GradleDependencyVersion("(,1.0],[1.2,)")
        assertIs<GradleDependencyVersion.RangeUnion>(union)
        assertEquals(2, union.ranges.size)
        assertTrue(v("0.5") in union)
        assertTrue(v("1.0") in union)
        assertFalse(v("1.1") in union)
        assertTrue(v("1.2") in union)
        assertTrue(v("2.0") in union)
        assertFalse(union.isUpdate(v("1.1")))
        assertFalse(union.isUpdate(v("3.0")))

        val hole = GradleDependencyVersion("(,1.1),(1.1,)")
        assertIs<GradleDependencyVersion.RangeUnion>(hole)
        assertTrue(v("1.0") in hole)
        assertFalse(v("1.1") in hole)
        assertTrue(v("1.2") in hole)
        assertFalse(hole.isUpdate(v("1.1")))

        val bounded = GradleDependencyVersion("[1,2], [3,4)")
        assertIs<GradleDependencyVersion.RangeUnion>(bounded)
        assertTrue(v("1.5") in bounded)
        assertFalse(v("2.5") in bounded)
        assertTrue(v("3.5") in bounded)
        assertFalse(v("4") in bounded)
        assertFalse(bounded.isUpdate(v("2.5")))
        assertTrue(bounded.isUpdate(v("4")))
        assertTrue(bounded.isUpdate(v("5")))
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
