/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven

import org.codehaus.plexus.util.xml.Xpp3Dom
import org.codehaus.plexus.util.xml.Xpp3DomBuilder
import org.junit.jupiter.api.Test
import java.io.StringReader
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KotlinLifecycleParticipantSerializationFormatsTest {
    @Test
    fun `serializationSettings - empty when there is no serialization tag`() {
        assertTrue(KotlinLifecycleParticipant.serializationSettings(null).formats.isEmpty())
        assertTrue(KotlinLifecycleParticipant.serializationSettings(Xpp3Dom("configuration")).formats.isEmpty())
        assertTrue(KotlinLifecycleParticipant.serializationSettings(configuration("<serialization/>")).formats.isEmpty())
    }

    @Test
    fun `serializationSettings - reads format names`() {
        val configuration = configuration(
            """
            <serialization>
                <formats>
                    <format>json</format>
                    <format>cbor</format>
                </formats>
            </serialization>
            """.trimIndent()
        )

        val serialization = KotlinLifecycleParticipant.serializationSettings(configuration)
        assertEquals(listOf("json", "cbor"), serialization.formats)
        assertNull(serialization.version)
    }

    @Test
    fun `serializationSettings - reads the version`() {
        val configuration = configuration(
            """
            <serialization>
                <version>1.9.0</version>
                <formats>
                    <format>json</format>
                </formats>
            </serialization>
            """.trimIndent()
        )

        val serialization = KotlinLifecycleParticipant.serializationSettings(configuration)
        assertEquals(listOf("json"), serialization.formats)
        assertEquals("1.9.0", serialization.version)
    }

    @Test
    fun `serializationSettings - a duplicated format name is parsed once`() {
        val configuration = configuration(
            """
            <serialization>
                <formats>
                    <format>json</format>
                    <format>json</format>
                </formats>
            </serialization>
            """.trimIndent()
        )

        assertEquals(listOf("json"), KotlinLifecycleParticipant.serializationSettings(configuration).formats)
    }

    @Test
    fun `serializationSettings - a format without a value is ignored`() {
        val configuration = configuration(
            """
            <serialization>
                <formats>
                    <format/>
                    <format>  </format>
                    <format>json</format>
                </formats>
            </serialization>
            """.trimIndent()
        )

        assertEquals(listOf("json"), KotlinLifecycleParticipant.serializationSettings(configuration).formats)
    }

    private fun configuration(serializationTag: String): Xpp3Dom =
        Xpp3DomBuilder.build(StringReader("<configuration>$serializationTag</configuration>"))
}
