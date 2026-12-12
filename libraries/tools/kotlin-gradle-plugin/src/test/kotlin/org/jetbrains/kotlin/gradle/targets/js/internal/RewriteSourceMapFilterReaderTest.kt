/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.internal

import kotlin.test.assertEquals
import kotlin.test.Test
import java.io.Reader
import java.io.StringReader

class RewriteSourceMapFilterReaderTest {
    @Test
    fun testShort() {
        // input json should fit in buffer (1024)
        doTest(1)
    }

    @Test
    fun testLong() {
        doTest(100)
    }

    @Test
    fun testVeryLong() {
        doTest(1000)
    }

    @Test
    fun testPrologSplitByReads() {
        // Test the case when prolog contents is splitted between reads.
        // Like, one buffer ends with `],"sourc`, and the other starts with `esContent"`
        val prolog = sample("", "").substringBefore(RewriteSourceMapFilterReader.SOURCES_CONTENT_PROLOG_END)
        doTest(1, addToProlog = "-".repeat(1024 - prolog.length - "],\"sourc".length))
    }

    @Test
    fun testNamesBeforeSourcesContent() {
        // other tools order the keys differently; "sources" still ends at the first of the two markers
        val filter = RewriteSourceMapFilterReaderMock(
            //language=JSON
            StringReader("""{"version":3,"file":"lib.js","sources":["SOURCE"],"names":["a"],"mappings":"AAAA","sourcesContent":[null]}"""),
            "",
            "",
        )

        assertEquals(
            //language=JSON
            """{"version":3,"file":"lib.js","sources":["TRANSFORMED(SOURCE)"],"names":["a"],"mappings":"AAAA","sourcesContent":[null]}""",
            filter.readText()
        )
    }

    private fun sample(mappings: String, addToProlog: String): String {
        //language=JSON
        return """{"version":3,"file":"single-platform${addToProlog}.js","sources":["SOURCE"],"sourcesContent":[null],"names":[],"mappings":"$mappings"}"""
    }

    private fun doTest(repeatMappings: Int, addToProlog: String = "") {
        val mappings0 =
            ";;;;;;;;;;;;;;;;;;;;;;;;;IAQc,c;EAAA,C;;IAQc,O;IACJ,W;EAAA,C;;IAFA,aAAE,wBAAF,kBAA4B,gCAA5B," +
                    "C;IAGJ,W;EAAA,C;;IAJA,uBAAI,yBAAJ,C;IAKJ,W;EAAA,C;;IANA,wBAAK,kBAAL,C;IAOJ,W;EAAA,C;;IATR," +
                    "QACqC,KAAb,WAAhB,oBAAgB,CAAa,UAAK,WAAL,CADrC,C;EAWJ,C;;;;;;;;;"
        val mappings = mappings0.repeat(repeatMappings)

        val filter = RewriteSourceMapFilterReaderMock(StringReader(sample(mappings, addToProlog)), "", "")

        assertEquals(
            //language=JSON
            """{"version":3,"file":"single-platform${addToProlog}.js","sources":["TRANSFORMED(SOURCE)"],"sourcesContent":[null],"names":[],"mappings":"$mappings"}""",
            filter.readText()
        )
    }

    @Test
    fun testSourceRootSpecified() {
        val filter =
            RewriteSourceMapFilterReaderMock(
                StringReader(
                    //language=JSON
                    """{"version":3,"file":"single-platform.js","sourceRoot":"../../../../","sources":["src/main/kotlin/main.kt","src/main/kotlin/lib.kt"],"sourcesContent":[null],"names":[],"mappings":""}"""
                ),
                "/root/build/classes/kotlin/test/",
                "/root/build/test_node_modules/"
            )

        assertEquals(
            //language=JSON
            """{"version":3,"file":"single-platform.js","sourceRoot":"TRANSFORMED(../../../../)","sources":["src/main/kotlin/main.kt","src/main/kotlin/lib.kt"],"sourcesContent":[null],"names":[],"mappings":""}""",
            filter.readText()
        )
    }

    @Test
    fun testPrologWithoutSourcesContent() {
        val filter =
            RewriteSourceMapFilterReaderMock(
                StringReader(
                    //language=JSON
                    """{"version":3,"file":"single-platform.js","sources":["../../../../src/main/kotlin/main.kt"],"names":[],"mappings":""}"""
                ),
                "/root/build/classes/kotlin/test/",
                "/root/build/test_node_modules/"
            )

        assertEquals(
            //language=JSON
            """{"version":3,"file":"single-platform.js","sources":["TRANSFORMED(../../../../src/main/kotlin/main.kt)"],"names":[],"mappings":""}""",
            filter.readText()
        )
    }

    @Test
    fun testUnsupportedPrologSize() {
        val repeat = "\"../../../../src/main/kotlin/main.kt\",".repeat(0xfffff / 35)
        val filter =
            RewriteSourceMapFilterReaderMock(
                StringReader(
                    //language=JSON
                    """{"version":3,"file":"single-platform.js","sources":[$repeat],"sourcesContent":[null],"names":[],"mappings":""}"""
                ),
                "/root/build/classes/kotlin/test/",
                "/root/build/test_node_modules/"
            )

        assertEquals(
            //language=JSON
            """{"version":3,"file":"single-platform.js","sources":[$repeat],"sourcesContent":[null],"names":[],"mappings":""}""",
            filter.readText()
        )
        assertEquals("Too many sources or format is not supported", filter.warning)
    }


    @Test
    fun testUnsupportedFormat() {
        val filter =
            RewriteSourceMapFilterReaderMock(
                StringReader(
                    //language=JSON
                    """{"file":"single-platform.js","version1":3,"sources":["../../../../src/main/kotlin/main.kt"],"sourcesContent":[null],"names":[],"mappings":""}"""
                ),
                "/root/build/classes/kotlin/test/",
                "/root/build/test_node_modules/"
            )

        assertEquals(
            //language=JSON
            """{"file":"single-platform.js","version1":3,"sources":["../../../../src/main/kotlin/main.kt"],"sourcesContent":[null],"names":[],"mappings":""}""",
            filter.readText()
        )
        assertEquals(
            "Unsupported format. Contents should starts with `{\"version\":3,\"file\":\"...\",\"sources\":[...],\"sourcesContent\":...`. Unknown key \"version1\" in `{\"file\":\"single-platform.js\",\"version1\":3,\"sources\":[\"../../../../src/main/kotlin/main.kt\"],\"sourcesContent\":[null],\"names\":[],\"mappings\":\"\"}",
            filter.warning
        )
    }

    @Test
    fun testSourcesIsNotAnArray() {
        //language=JSON
        val sourceMap = """{"version":3,"sources":"main.kt","ignoreList":[0],"names":[],"mappings":""}"""
        val filter = RewriteSourceMapFilterReaderMock(StringReader(sourceMap), "", "")

        assertEquals(sourceMap, filter.readText())
        assertEquals(
            "${RewriteSourceMapFilterReader.UNSUPPORTED_FORMAT_MESSAGE}. Expected an array in \"sources\" but was \"main.kt\" in `$sourceMap",
            filter.warning
        )
    }

    @Test
    fun testInvalidJson() {
        val filter =
            RewriteSourceMapFilterReaderMock(
                StringReader("{:)],\"sourcesContent\":[null]}"),
                "/root/build/classes/kotlin/test/",
                "/root/build/test_node_modules/"
            )

        assertEquals("{:)],\"sourcesContent\":[null]}", filter.readText())
        assertEquals(
            "Unsupported format. Contents should starts with `{\"version\":3,\"file\":\"...\",\"sources\":[...],\"sourcesContent\":...`. " +
                    "Unexpected JSON token at offset 1: Expected end of the object '}', but had ':' instead at path: \$ in `{:)],\"sourcesContent\":[null]}",
            filter.warning
        )
    }

    class RewriteSourceMapFilterReaderMock(input: Reader, srcSourceRoot: String, targetSourceRoot: String) :
        RewriteSourceMapFilterReader(input) {
        init {
            setProperties(this, srcSourceRoot, targetSourceRoot)
        }

        var warning: String? = null

        override fun warnUnsupported(reason: String) {
            warning = reason
        }

        override fun transformString(value: String): String {
            return "TRANSFORMED($value)"
        }
    }
}

private fun setProperties(
    it: RewriteSourceMapFilterReader,
    srcSourceRoot: String,
    targetSourceRoot: String
) {
    it.srcSourceRoot = srcSourceRoot
    it.targetSourceRoot = targetSourceRoot
}
