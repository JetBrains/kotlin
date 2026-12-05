/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation

import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.fail

private val overwriteExpectedOutput = System.getProperty("kdm.test.overwrite")?.toBoolean() ?: false // use -Pkdm.test.overwrite=true

class KdJsonSchemaTest {
    @Test
    fun `the JSON schema generated for KdBundle matches the checked-in golden file`() {
        val actualSchema = generateSchemaToString(
            json = Json(KdJson) {
                prettyPrint = true
            },
            descriptor = KdBundle.serializer().descriptor,
            sealedClasses = listOf(
                KdElement::class,
                KdType::class,
                KdTypeProjection::class,
                KdAnnotationArgumentValue::class,
                KdConstValue::class,
                KdDefaultValueExpression::class,
                KdDocumentationElement::class,
                KdDocumentationElement.Link.Target::class,
            ),
        )

        val expectedSchemaFile = File("src/test/resources/kdm-bundle.schema.json")
        val expectedSchema = expectedSchemaFile.readText()

        if (actualSchema.trim() != expectedSchema.trim()) {
            if (overwriteExpectedOutput) {
                expectedSchemaFile.writeText(actualSchema + "\n")
            }
            fail(
                "The JSON schema generated for KdBundle differs from the checked-in golden file " +
                        "'${expectedSchemaFile.name}'. If this is an intentional, reviewed change to the KDM wire " +
                        "format, rerun with -Pkdm.test.overwrite=true to update it" +
                        (if (overwriteExpectedOutput) " (file has been updated, rerun the test to verify)." else ".")
            )
        }
    }
}
