/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package filter

import org.jetbrains.dokka.DokkaConfigurationImpl
import org.jetbrains.dokka.DokkaDefaults
import org.jetbrains.dokka.PackageOptionsImpl
import org.jetbrains.dokka.base.testApi.testRunner.BaseAbstractTest
import org.jetbrains.dokka.model.DClass
import org.jetbrains.dokka.model.DModule
import org.jetbrains.kotlin.documentation.KdVisibility
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import testApi.testRunner.dokkaConfiguration
import utils.javaVisibilities
import kotlin.test.Test
import kotlin.test.assertEquals

class JavaVisibilityFilterTest : BaseAbstractTest() {

    @Test
    fun `should document nothing private if no visibilities are included`() {
        testVisibility(
            """
            | public class JavaVisibilityTest {
            |     public String publicProperty = "publicProperty";
            |     private String privateProperty = "privateProperty";
            |
            |     public void publicFunction() { }
            |     private void privateFunction() { }
            | }
            """.trimIndent(),
            includedVisibility = DokkaDefaults.documentedVisibilities
        ) { module ->
            val clazz = module.first().packages.first().classlikes.filterIsInstance<DClass>().first()
            clazz.properties.also {
                assertEquals(1, it.size)
                assertEquals("publicProperty", it[0].name)
            }
            clazz.functions.also {
                assertEquals(1, it.size)
                assertEquals("publicFunction", it[0].name)
            }
        }
    }

    @Test
    fun `should document private within public class`() {
        testVisibility(
            """
            | public class JavaVisibilityTest {
            |     public String publicProperty = "publicProperty";
            |     protected String noise = "noise";
            |
            |     private String privateProperty = "privateProperty";
            |
            |     public void publicFunction() { }
            |     private void privateFunction() { }
            | }
            """.trimIndent(),
            includedVisibility = setOf(KdVisibility.PUBLIC, KdVisibility.PRIVATE)
        ) { module ->
            val clazz = module.first().packages.first().classlikes.filterIsInstance<DClass>().first()
            clazz.properties.also {
                assertEquals(2, it.size)
                assertEquals("publicProperty", it[0].name)
                assertEquals("privateProperty", it[1].name)
            }
            clazz.functions.also {
                assertEquals(2, it.size)
                assertEquals("publicFunction", it[0].name)
                assertEquals("privateFunction", it[1].name)
            }
        }
    }

    @Test
    fun `should document package private within private class`() {
        testVisibility(
            """
            | public class JavaVisibilityTest {
            |     public String publicProperty = "publicProperty";
            |     protected String noise = "noise";
            |
            |     String packagePrivateProperty = "packagePrivateProperty";
            |
            |     public void publicFunction() { }
            |     void packagePrivateFunction() { }
            | }
            """.trimIndent(),
            includedVisibility = setOf(KdVisibility.PUBLIC, KdVisibility.PACKAGE_PRIVATE)
        ) { module ->
            val clazz = module.first().packages.first().classlikes.filterIsInstance<DClass>().first()
            clazz.properties.also {
                assertEquals(2, it.size)
                assertEquals("publicProperty", it[0].name)
                assertEquals("packagePrivateProperty", it[1].name)
            }
            clazz.functions.also {
                assertEquals(2, it.size)
                assertEquals("publicFunction", it[0].name)
                assertEquals("packagePrivateFunction", it[1].name)
            }
        }
    }

    @Test
    fun `should document protected within public class`() {
        testVisibility(
            """
            | public class JavaVisibilityTest {
            |     public String publicProperty = "publicProperty";
            |     String noise = "noise";
            |
            |     protected String protectedProperty = "protectedProperty";
            |
            |     public void publicFunction() { }
            |     protected void protectedFunction() { }
            | }
            """.trimIndent(),
            includedVisibility = setOf(KdVisibility.PUBLIC, KdVisibility.PACKAGE_PROTECTED)
        ) { module ->
            val clazz = module.first().packages.first().classlikes.filterIsInstance<DClass>().first()
            clazz.properties.also {
                assertEquals(2, it.size)
                assertEquals("publicProperty", it[0].name)
                assertEquals("protectedProperty", it[1].name)
            }
            clazz.functions.also {
                assertEquals(2, it.size)
                assertEquals("publicFunction", it[0].name)
                assertEquals("protectedFunction", it[1].name)
            }
        }
    }

    @Test
    fun `should document inherited package private member from same package`() {
        val configuration = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/")
                }
            }
            filters {
                visibilities = setOf(KdVisibility.PUBLIC, KdVisibility.PACKAGE_PRIVATE)
            }
        }

        testInline(
            """
            |/src/main/java/example/Base.java
            |package example;
            |
            |public class Base<T> {
            |    void packagePrivateFunction() { }
            |    void packagePrivateGenericFunction(T value) { }
            |}
            |
            |/src/main/java/example/Derived.java
            |package example;
            |
            |public class Derived extends Base<String> {
            |    public void publicFunction() { }
            |}
            |
        """.trimMargin(),
            configuration
        ) {
            preMergeDocumentablesTransformationStage = { modules ->
                val derived = modules.first().packages.first().classlikes
                    .filterIsInstance<DClass>()
                    .single { it.name == "Derived" }

                assertEquals(
                    setOf("packagePrivateFunction", "packagePrivateGenericFunction", "publicFunction"),
                    derived.functions.map { it.name }.toSet()
                )
            }
        }
    }

    @Test
    fun `should not document inherited package private member from another package`() {
        val configuration = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/")
                }
            }
            filters {
                visibilities = setOf(KdVisibility.PUBLIC, KdVisibility.PACKAGE_PRIVATE)
            }
        }

        testInline(
            """
            |/src/main/java/other/Base.java
            |package other;
            |
            |public class Base<T> {
            |    void packagePrivateFunction() { }
            |    void packagePrivateGenericFunction(T value) { }
            |}
            |
            |/src/main/java/example/Derived.java
            |package example;
            |
            |public class Derived extends Base<String> {
            |    public void publicFunction() { }
            |}
            |
        """.trimMargin(),
            configuration
        ) {
            preMergeDocumentablesTransformationStage = { modules ->
                val derived = modules.first().packages.single { it.name == "example" }.classlikes
                    .filterIsInstance<DClass>()
                    .single { it.name == "Derived" }

                assertEquals(listOf("publicFunction"), derived.functions.map { it.name })
            }
        }
    }

    @Test
    fun `should include all visibilities`() {
        testVisibility(
            """
            | public class JavaVisibilityTest {
            |     public String publicProperty = "publicProperty";
            |     private String privateProperty = "privateProperty";
            |     String packagePrivateProperty = "packagePrivateProperty";
            |     protected String protectedProperty = "protectedProperty";
            |
            |     public void publicFunction() { }
            |     private void privateFunction() { }
            |     void packagePrivateFunction() { }
            |     protected void protectedFunction() { }
            | }
            """.trimIndent(),
            includedVisibility = KdVisibility.javaVisibilities
        ) { module ->
            val clazz = module.first().packages.first().classlikes.filterIsInstance<DClass>().first()
            clazz.properties.also {
                assertEquals(4, it.size)
                assertEquals("publicProperty", it[0].name)
                assertEquals("privateProperty", it[1].name)
                assertEquals("packagePrivateProperty", it[2].name)
                assertEquals("protectedProperty", it[3].name)
            }
            clazz.functions.also {
                assertEquals(4, it.size)
                assertEquals("publicFunction", it[0].name)
                assertEquals("privateFunction", it[1].name)
                assertEquals("packagePrivateFunction", it[2].name)
                assertEquals("protectedFunction", it[3].name)
            }
        }
    }

    private fun testVisibility(body: String, includedVisibility: Set<KdVisibility>, asserts: (List<DModule>) -> Unit) {
        val configuration = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/")
                }
            }
            filters {
                visibilities = includedVisibility
            }
        }

        testInline(
            """
            |/src/main/java/basic/JavaVisibilityTest.java
            |package example;
            |
            $body
            |
        """.trimMargin(),
            configuration
        ) {
            preMergeDocumentablesTransformationStage = asserts
        }
    }

    @ParameterizedTest
    @MethodSource(value = ["nonPublicPermutations", "publicPermutations"])
    fun `includeNonPublic - should include package private java class`(configuration: ConfigurationWithVisibility) {
        testInline(
            """
            |/src/main/java/basic/VisibilityTest.java
            |package basic;
            |
            |${configuration.visibilityKeyword} class VisibilityTest {
            |    static void test() {
            | 
            |    }
            |}
            """.trimMargin(),
            configuration.configuration
        ) {
            preMergeDocumentablesTransformationStage = {
                assertEquals(configuration.expectedClasslikes, it.first().packages.first().classlikes.size)
            }
        }
    }

    @ConsistentCopyVisibility
    data class ConfigurationWithVisibility internal constructor(
        val visibilityKeyword: String,
        internal val configuration: DokkaConfigurationImpl,
        val expectedClasslikes: Int
    )

    companion object TestDataSources {
        internal val globalExcludes = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/")
                }
            }
        }

        internal val globalIncludes = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/")
                }
            }
            filters {
                visibilities = KdVisibility.javaVisibilities
            }
        }

        internal val globalIncludesPackageExcludes = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/")
                    perPackageOptions = mutableListOf(
                        PackageOptionsImpl(
                            "basic",
                            reportUndocumented = false,
                            skipDeprecated = false,
                            suppress = false,
                        )
                    )
                }
            }
            filters {
                visibilities = KdVisibility.javaVisibilities
            }
        }

        internal val globalExcludesPackageIncludes = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/")
                    perPackageOptions = mutableListOf(
                        PackageOptionsImpl(
                            matchingRegex = "basic",
                            reportUndocumented = false,
                            skipDeprecated = false,
                            suppress = false,
                        )
                    )
                }
            }
            filters {
                visibilities = KdVisibility.javaVisibilities
            }
        }

        @JvmStatic
        fun nonPublicPermutations() = listOf("", "private").flatMap { keyword ->
            listOf(globalIncludes, globalExcludesPackageIncludes).map { configuration ->
                ConfigurationWithVisibility(keyword, configuration, expectedClasslikes = 1)
            } + listOf(globalExcludes, globalExcludes).map { configuration ->
                ConfigurationWithVisibility(keyword, configuration, expectedClasslikes = 0)
            }
        }

        @JvmStatic
        fun publicPermutations() =
            listOf("protected", "public").flatMap { keyword ->
                listOf(globalIncludes, globalExcludesPackageIncludes, globalExcludes, globalExcludes).map { configuration ->
                    ConfigurationWithVisibility("public", configuration, expectedClasslikes = 1)
                }
            }
    }
}
