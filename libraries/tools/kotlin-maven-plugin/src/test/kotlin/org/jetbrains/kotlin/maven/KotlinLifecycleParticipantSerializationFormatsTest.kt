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
import kotlin.test.assertTrue

class KotlinLifecycleParticipantSerializationFormatsTest {
    @Test
    fun `serializationFormatVersions - empty when there is no serialization tag`() {
        assertTrue(KotlinLifecycleParticipant.serializationFormatVersions(null).isEmpty())
        assertTrue(KotlinLifecycleParticipant.serializationFormatVersions(Xpp3Dom("configuration")).isEmpty())
        assertTrue(KotlinLifecycleParticipant.serializationFormatVersions(configuration("<serialization/>")).isEmpty())
    }

    @Test
    fun `serializationFormatVersions - reads names and artifact versions`() {
        val configuration = configuration(
            """
            <serialization>
                <formats>
                    <format>
                        <name>json</name>
                        <artifactVersion>1.9.0</artifactVersion>
                    </format>
                    <format>
                        <name>cbor</name>
                    </format>
                </formats>
            </serialization>
            """.trimIndent()
        )

        assertEquals(
            mapOf("json" to "1.9.0", "cbor" to null),
            KotlinLifecycleParticipant.serializationFormatVersions(configuration)
        )
    }

    @Test
    fun `serializationFormatVersions - the first version for a duplicated format name wins`() {
        val configuration = configuration(
            """
            <serialization>
                <formats>
                    <format>
                        <name>json</name>
                        <artifactVersion>1.9.0</artifactVersion>
                    </format>
                    <format>
                        <name>json</name>
                    </format>
                </formats>
            </serialization>
            """.trimIndent()
        )

        assertEquals(
            mapOf("json" to "1.9.0"),
            KotlinLifecycleParticipant.serializationFormatVersions(configuration)
        )
    }

    @Test
    fun `serializationFormatVersions - a format without a name is ignored`() {
        val configuration = configuration(
            """
            <serialization>
                <formats>
                    <format>
                        <artifactVersion>1.9.0</artifactVersion>
                    </format>
                    <format>
                        <name></name>
                    </format>
                </formats>
            </serialization>
            """.trimIndent()
        )

        assertTrue(KotlinLifecycleParticipant.serializationFormatVersions(configuration).isEmpty())
    }

    private fun configuration(serializationTag: String): Xpp3Dom =
        Xpp3DomBuilder.build(StringReader("<configuration>$serializationTag</configuration>"))
}
