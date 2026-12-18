/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven

import org.apache.maven.shared.verifier.Verifier
import org.jetbrains.kotlin.maven.test.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import java.io.File
import kotlin.io.path.writeText

/** A published kotlinx.serialization version; decoupled from the Kotlin version. */
private const val KOTLINX_SERIALIZATION_JSON_VERSION = "1.9.0"
private const val OLDER_KOTLINX_SERIALIZATION_JSON_VERSION = "1.8.0"

@DisplayName("Compiler plugins")
class CompilerPluginsIT : KotlinMavenTestBase() {

    @MavenTest
    @DisplayName("KT-77036: No-arg plugin classpath and options are logged in debug mode")
    fun testNoArgDebugLogging(mavenVersion: TestVersions.Maven) {
        testProject("kotlin-no-arg", mavenVersion) {
            build("compile", "-X") {
                assertFilesExist(
                    "target/classes/org/jetbrains/example/NoArg.class",
                    "target/classes/org/jetbrains/example/SomeClass.class"
                )
                assertPluginApplied("no-arg")
                assertCompilerArgsContain("-Xplugin=", "kotlin-noarg-compiler-plugin-embeddable")
                assertBuildLogContains("Plugin options are: plugin:org.jetbrains.kotlin.noarg:annotation=com.my.Annotation")
            }
        }
    }

    @MavenTest
    @DisplayName("A legacy plugin option requires the plugin to be listed in compilerPlugins")
    fun testPluginOptionWithoutCompilerPlugin(mavenVersion: TestVersions.Maven) {
        testProject("test-legacy-compiler-plugins", mavenVersion) {
            modifyPomXml {
                val configuration = findKotlinPlugin().getOrCreateChild("configuration")
                configuration.removeChild(configuration.getOrCreateChild("compilerPlugins"))
            }
            build("compile", expectedToFail = true) {
                assertBuildLogContains("Plugin not found: all-open")
            }
        }
    }

    @MavenTest
    @DisplayName("KT-92371: legacy compilerPlugins/pluginOptions syntax keeps working")
    fun testLegacyPluginSyntax(mavenVersion: TestVersions.Maven) {
        testProject("test-legacy-compiler-plugins", mavenVersion) {
            build(
                "package",
                "-X",
                expectedToFail = false
            ) {
                for (plugin in listOf(
                    "all-open", "spring", "no-arg", "jpa", "sam-with-receiver",
                    "lombok", "power-assert", "kotlinx-serialization", "kotlin-dataframe",
                )) {
                    assertPluginApplied(plugin)
                }
                assertBuildLogContains("plugin:org.jetbrains.kotlin.allopen:annotation=test.AllOpen")
                assertBuildLogContains("plugin:org.jetbrains.kotlin.allopen:preset=spring")
                assertBuildLogContains("plugin:org.jetbrains.kotlin.allopen:preset=jpa")
                assertBuildLogContains("plugin:org.jetbrains.kotlin.noarg:annotation=test.NoArg")
                assertBuildLogContains("plugin:org.jetbrains.kotlin.noarg:preset=jpa")
                assertBuildLogContains("plugin:org.jetbrains.kotlin.samWithReceiver:annotation=test.SamWithReceiver")
                assertBuildLogContains("plugin:org.jetbrains.kotlin.powerassert:function=kotlin.assert")
                assertBuildLogContains("plugin:org.jetbrains.kotlin.lombok:config=")
                assertTestsPassed(2)
            }
        }
    }

    @MavenTest
    @DisplayName("KT-92371: settings DSL options are passed to the compiler plugins")
    fun testDslOptions(mavenVersion: TestVersions.Maven) {
        testProject("test-dsl-options", mavenVersion) {
            modifyPomXml {
                // There is no DSL for the internal disableIntrinsic option, but it's possible to pass it
                // via pluginOptions.
                findKotlinPlugin().getOrCreateChild("configuration").appendXmlFragment(
                    "<pluginOptions><option>kotlinx-serialization:disableIntrinsic=true</option></pluginOptions>"
                )
            }
            build(
                "package",
                "-X",
                expectedToFail = false
            ) {
                assertPluginApplied("no-arg")
                assertPluginApplied("kotlinx-serialization")
                assertPluginApplied("kotlin-dataframe")
                assertBuildLogContains("plugin:org.jetbrains.kotlin.noarg:annotation=test.NoArg")
                assertBuildLogContains("plugin:org.jetbrains.kotlin.noarg:invokeInitializers=true")
                assertBuildLogContains("plugin:org.jetbrains.kotlinx.serialization:disableIntrinsic=true")
                assertBuildLogContains("plugin:org.jetbrains.kotlin.dataframe:disableTopLevelExtensionProperties=true")
                assertBuildLogContains("plugin:org.jetbrains.kotlin.dataframe:schemasPath=")
                assertTestsPassed(1)
            }
        }
    }

    private fun MavenTestProject.requestFormats(vararg formats: String = arrayOf("json")) {
        addKotlinPluginLevelConfiguration(
            """
            <serialization>
                <formats>
                    ${formats.joinToString(prefix = "", separator = "\n", postfix = "") { "<format><name>$it</name></format>" }}
                </formats>
            </serialization>
            """.trimIndent()
        )
    }

    @MavenTest
    @DisplayName("A serialization format with an explicit artifactVersion is added to the project dependencies")
    fun testSerializationFormatWithExplicitVersion(mavenVersion: TestVersions.Maven) {
        testProject("test-serialization-formats", mavenVersion) {
            requestFormats()
            modifyPomXml {
                findKotlinPlugin().getOrCreateChild("configuration")
                    .getOrCreateChild("serialization").getOrCreateChild("formats").getOrCreateChild("format")
                    .getOrCreateChild("artifactVersion").textContent = KOTLINX_SERIALIZATION_JSON_VERSION
            }
            build("package") {
                assertPluginApplied("kotlinx-serialization")
                assertBuildLogContains("Added org.jetbrains.kotlinx:kotlinx-serialization-json, version $KOTLINX_SERIALIZATION_JSON_VERSION")
                assertTestsPassed(1)
            }
        }
    }

    @MavenTest
    @DisplayName("An unknown serialization format artifact version fails the build")
    fun testUnknownSerializationArtifactFormatVersionFailsBuild(mavenVersion: TestVersions.Maven) {
        testProject("test-serialization-formats", mavenVersion) {
            requestFormats()
            modifyPomXml {
                findKotlinPlugin().getOrCreateChild("configuration")
                    .getOrCreateChild("serialization").getOrCreateChild("formats").getOrCreateChild("format")
                    .getOrCreateChild("artifactVersion").textContent = "no-such-version"
            }
            build("package", expectedToFail = true) {
                assertBuildLogContains("org.jetbrains.kotlinx:kotlinx-serialization-json:jar:no-such-version")
            }
        }
    }

    @MavenTest
    @DisplayName("A declared serialization format dependency is not added a second time")
    fun testSerializationFormatAlreadyDeclared(mavenVersion: TestVersions.Maven) {
        testProject("test-serialization-formats", mavenVersion) {
            requestFormats()
            modifyPomXml {
                documentElement.getOrCreateChild("dependencies").appendXmlFragment(
                    """
                    <dependency>
                        <groupId>org.jetbrains.kotlinx</groupId>
                        <artifactId>kotlinx-serialization-json</artifactId>
                        <version>$KOTLINX_SERIALIZATION_JSON_VERSION</version>
                    </dependency>
                    """.trimIndent()
                )
            }
            build("package") {
                assertBuildLogDoesNotContain("Added org.jetbrains.kotlinx:kotlinx-serialization-json")
                assertBuildLogDoesNotContain("No version for the kotlinx.serialization")
                assertTestsPassed(1)
            }
        }
    }

    @MavenTest
    @DisplayName("A serialization format without an artifactVersion is added versionless when the BOM manages it")
    fun testSerializationFormatVersionFromBom(mavenVersion: TestVersions.Maven) {
        testProject("test-serialization-formats", mavenVersion) {
            requestFormats()
            modifyPomXml {
                documentElement.getOrCreateChild("dependencyManagement").appendXmlFragment(
                    """
                    <dependencies>
                        <dependency>
                            <groupId>org.jetbrains.kotlinx</groupId>
                            <artifactId>kotlinx-serialization-bom</artifactId>
                            <version>$KOTLINX_SERIALIZATION_JSON_VERSION</version>
                            <type>pom</type>
                            <scope>import</scope>
                        </dependency>
                    </dependencies>
                    """.trimIndent()
                )
            }
            build("package") {
                assertBuildLogContains("Added org.jetbrains.kotlinx:kotlinx-serialization-json, version $KOTLINX_SERIALIZATION_JSON_VERSION (from <dependencyManagement>)")
                assertTestsPassed(1)
            }
        }
    }

    @MavenTest
    @DisplayName("Explicit artifactVersion wins over BOM version")
    fun testSerializationFormatVersionOverBomVersion(mavenVersion: TestVersions.Maven) {
        testProject("test-serialization-formats", mavenVersion) {
            requestFormats()
            modifyPomXml {
                findKotlinPlugin().getOrCreateChild("configuration")
                    .getOrCreateChild("serialization").getOrCreateChild("formats").getOrCreateChild("format")
                    .getOrCreateChild("artifactVersion").textContent = OLDER_KOTLINX_SERIALIZATION_JSON_VERSION
            }
            modifyPomXml {
                documentElement.getOrCreateChild("dependencyManagement").appendXmlFragment(
                    """
                    <dependencies>
                        <dependency>
                            <groupId>org.jetbrains.kotlinx</groupId>
                            <artifactId>kotlinx-serialization-bom</artifactId>
                            <version>$KOTLINX_SERIALIZATION_JSON_VERSION</version>
                            <type>pom</type>
                            <scope>import</scope>
                        </dependency>
                    </dependencies>
                    """.trimIndent()
                )
            }
            build("package") {
                assertBuildLogContains("Added org.jetbrains.kotlinx:kotlinx-serialization-json, version $OLDER_KOTLINX_SERIALIZATION_JSON_VERSION")
                assertTestsPassed(1)
            }
        }
    }

    @MavenTest
    @DisplayName("Multiple serialization formats are added")
    fun testMultipleSerializationFormatsWithBom(mavenVersion: TestVersions.Maven) {
        testProject("test-serialization-formats", mavenVersion) {
            requestFormats("json", "cbor")
            modifyPomXml {
                documentElement.getOrCreateChild("dependencyManagement").appendXmlFragment(
                    """
                    <dependencies>
                        <dependency>
                            <groupId>org.jetbrains.kotlinx</groupId>
                            <artifactId>kotlinx-serialization-bom</artifactId>
                            <version>$KOTLINX_SERIALIZATION_JSON_VERSION</version>
                            <type>pom</type>
                            <scope>import</scope>
                        </dependency>
                    </dependencies>
                    """.trimIndent()
                )
            }
            build("package") {
                assertBuildLogContains("Added org.jetbrains.kotlinx:kotlinx-serialization-json, version $KOTLINX_SERIALIZATION_JSON_VERSION (from <dependencyManagement>)")
                assertBuildLogContains("Added org.jetbrains.kotlinx:kotlinx-serialization-cbor, version $KOTLINX_SERIALIZATION_JSON_VERSION (from <dependencyManagement>)")
                assertTestsPassed(1)
            }
        }
    }

    @MavenTest
    @DisplayName("A serialization format without any version source reports a warning")
    fun testSerializationFormatWithoutVersionWarns(mavenVersion: TestVersions.Maven) {
        testProject("test-serialization-formats", mavenVersion) {
            requestFormats()
            build("package", expectedToFail = true) {
                assertBuildLogContains("No version for the kotlinx.serialization 'json' format")
            }
        }
    }

    @MavenTest
    @DisplayName("An unknown serialization format name reports a warning")
    fun testUnknownSerializationFormatWarns(mavenVersion: TestVersions.Maven) {
        testProject("test-serialization-formats", mavenVersion) {
            addKotlinPluginLevelConfiguration(
                """
                <serialization>
                    <formats>
                        <format>
                            <name>yaml</name>
                        </format>
                    </formats>
                </serialization>
                """.trimIndent()
            )
            build("package", expectedToFail = true) {
                assertBuildLogContains("Unknown kotlinx.serialization format 'yaml'")
            }
        }
    }

    @MavenTest
    @DisplayName("A serialization format is not added if kotlin.enable.compiler.plugin.dependency.injection=false")
    fun testSerializationFormatWithDependencyInjectionDisabled(mavenVersion: TestVersions.Maven) {
        testProject("test-helloworld", mavenVersion) {
            requestFormats()
            modifyPomXml {
                findKotlinPlugin().getOrCreateChild("configuration")
                    .getOrCreateChild("serialization").getOrCreateChild("formats").getOrCreateChild("format")
                    .getOrCreateChild("artifactVersion").textContent = KOTLINX_SERIALIZATION_JSON_VERSION
            }

            val disableInjection = "-Dkotlin.enable.compiler.plugin.dependency.injection=false"
            build("package", disableInjection) {
                assertBuildLogDoesNotContain("Added org.jetbrains.kotlinx:kotlinx-serialization-json, version $KOTLINX_SERIALIZATION_JSON_VERSION")
            }
        }
    }

    @MavenTest
    @DisplayName("A plugin option duplicated by a legacy pluginOption is passed to the compiler only once")
    fun testDuplicatedLegacyPluginOptionIsPassedOnce(mavenVersion: TestVersions.Maven) {
        testProject("test-dsl-options", mavenVersion) {
            modifyPomXml {
                // Duplicates the <invokeInitializers> setting of the <noArg> tag; without deduplication the
                // compiler rejects the build: "Multiple values are not allowed for plugin option no-arg:invokeInitializers"
                findKotlinPlugin().getOrCreateChild("configuration").appendXmlFragment(
                    "<pluginOptions><option>no-arg:invokeInitializers=true</option></pluginOptions>"
                )
            }
            build("package") {
                assertTestsPassed(1)
            }
        }
    }

    @MavenTest
    @DisplayName("Annotations from the settings DSL and from legacy pluginOptions are all applied")
    fun testAnnotationsFromBothSyntaxesAreApplied(mavenVersion: TestVersions.Maven) {
        testProject("test-allopen-simple", mavenVersion) {
            workDir.resolve("src/main/kotlin/LegacyOpen.kt").writeText(
                """
                package test

                annotation class LegacyOpen

                @LegacyOpen
                class LegacyOpenClass
                """.trimIndent()
            )
            modifyPomXml {
                findKotlinPlugin().getOrCreateChild("configuration").appendXmlFragment(
                    "<pluginOptions><option>all-open:annotation=test.LegacyOpen</option></pluginOptions>"
                )
            }
            build("compile") {
                // test.OpenClass comes from the <allOpen> settings, test.LegacyOpenClass from pluginOptions
                assertClassFinal("test.OpenClass", isFinal = false)
                assertClassFinal("test.LegacyOpenClass", isFinal = false)
                assertClassFinal("test.ClosedClass", isFinal = true)
            }
        }
    }

    @MavenTest
    @DisplayName("A plugin enabled through both a settings tag and compilerPlugins is applied only once")
    fun testPluginEnabledThroughBothSyntaxesIsAppliedOnce(mavenVersion: TestVersions.Maven) {
        testProject("kotlin-no-arg", mavenVersion) {
            modifyPomXml {
                findKotlinPlugin().getOrCreateChild("configuration").appendXmlFragment(
                    "<compilerPlugins><plugin>no-arg</plugin></compilerPlugins>"
                )
            }
            build("compile") {
                assertPluginApplied("no-arg")
                assertBuildLogLineCount("Applied plugin: 'no-arg'", 1)
            }
        }
    }

    @MavenTest
    @DisplayName("All-open plugin makes annotated classes non-final")
    fun testAllopen(mavenVersion: TestVersions.Maven) {
        testProject("test-allopen-simple", mavenVersion) {
            build(
                "package",
                expectedToFail = false
            ) {
                assertPluginApplied("all-open")
                assertTestsPassed(1)
                assertJarExistsAndNotEmpty("target/test-allopen-simple-1.0-SNAPSHOT.jar")
            }
        }
    }

    @MavenTest
    @DisplayName("Disabling compiler plugin dependency injection requires an explicit compiler plugin dependency")
    fun testCompilerPluginDependencyInjectionDisabled(mavenVersion: TestVersions.Maven) {
        testProject("test-allopen-simple", mavenVersion) {
            workDir.resolve("src/main/kotlin/Derived.kt").writeText("package test\n\nclass Derived : OpenClass()\n")
            modifyPomXml {
                // We inject dependencies in the Mojo and in afterProjectRead, so make sure we are testing both can be disabled
                findKotlinPlugin().getOrCreateChild("extensions").textContent = "true"
            }

            val disableInjection = "-Dkotlin.enable.compiler.plugin.dependency.injection=false"
            build("compile", disableInjection, expectedToFail = true) {
                assertBuildLogContains("This type is final, so it cannot be extended")
            }

            modifyPomXml {
                findKotlinPlugin().getOrCreateChild("dependencies").appendXmlFragment(
                    """
                    <dependency>
                        <groupId>org.jetbrains.kotlin</groupId>
                        <artifactId>kotlin-allopen-compiler-plugin-embeddable</artifactId>
                        <version>${'$'}{kotlin.version}</version>
                    </dependency>
                    """.trimIndent()
                )
            }
            build("compile", disableInjection) {
                assertFileExists("target/classes/test/Derived.class")
            }
        }
    }

    // Make sure there is no leakage of compiler plugins between executions because of the logic that injects builtin compiler dependencies
    @MavenTest
    @DisplayName("Compiler plugins stay scoped to their execution with extensions enabled")
    fun testCompilerPluginsAreScopedToExecution(mavenVersion: TestVersions.Maven) {
        testProject("test-smart-defaults-source-roots", mavenVersion) {
            modifyPomXml {
                val executions = findKotlinPlugin().getOrCreateChild("executions")
                for ((goal, settingsTag) in listOf("compile" to "allOpen", "test-compile" to "noArg")) {
                    executions.appendXmlFragment(
                        """
                        <execution>
                            <id>default-$goal</id>
                            <phase>$goal</phase>
                            <goals><goal>$goal</goal></goals>
                            <configuration>
                                <$settingsTag/>
                            </configuration>
                        </execution>
                        """.trimIndent()
                    )
                }
            }

            build("test-compile", "-X") {
                val projectId = "org.jetbrains.kotlin:test-smart-defaults-source-roots:jar:1.0"
                val expectedPlugins = mapOf(
                    "compile" to "kotlin-allopen-compiler-plugin-embeddable",
                    "test-compile" to "kotlin-noarg-compiler-plugin-embeddable",
                )
                for ((goal, artifactId) in expectedPlugins) {
                    val pluginJars = compilerPluginJarNames(projectId, goal, "default-$goal")
                        .filter { "-compiler-plugin-embeddable-" in it }
                    assertEquals(listOf("$artifactId-${context.kotlinVersion}.jar"), pluginJars, "Compiler plugins for $goal")
                }
            }
        }
    }

    @MavenTest
    @DisplayName("All-open Spring preset makes @Component classes non-final")
    fun testAllopenSpring(mavenVersion: TestVersions.Maven) {
        testProject("test-allopen-spring", mavenVersion) {
            build(
                "package",
                expectedToFail = false
            ) {
                assertPluginApplied("spring")
                assertTestsPassed(1)
                assertJarExistsAndNotEmpty("target/test-allopen-spring-1.0-SNAPSHOT.jar")
            }
        }
    }

    @MavenTest
    @DisplayName("JPA preset generates no-arg constructors for classes with JPA annotations")
    fun testNoArgJpa(mavenVersion: TestVersions.Maven) {
        testProject("test-noarg-jpa", mavenVersion) {
            build(
                "package",
                expectedToFail = false
            ) {
                assertPluginApplied("jpa")
                assertPluginApplied("all-open")
                assertTestsPassed(2)
                assertJarExistsAndNotEmpty("target/test-noarg-jpa-1.0-SNAPSHOT.jar")
            }
        }
    }

    @MavenTest
    @DisplayName("No-arg plugin generates no-arg constructor alongside primary constructor")
    fun testNoArg(mavenVersion: TestVersions.Maven) {
        testProject("test-noarg-simple", mavenVersion) {
            build(
                "package",
                expectedToFail = false
            ) {
                assertPluginApplied("no-arg")
                assertTestsPassed(1)
                assertJarExistsAndNotEmpty("target/test-noarg-simple-1.0-SNAPSHOT.jar")
            }
        }
    }

    @MavenTest
    @DisplayName("Sam-with-receiver plugin enables implicit this for annotated SAM interfaces")
    fun testSamWithReceiver(mavenVersion: TestVersions.Maven) {
        testProject("test-sam-with-receiver-simple", mavenVersion) {
            build(
                "package",
                expectedToFail = false
            ) {
                assertPluginApplied("sam-with-receiver")
                assertJarExistsAndNotEmpty("target/test-sam-with-receiver-simple-1.0-SNAPSHOT.jar")
            }
        }
    }

    @MavenTest
    @DisplayName("Lombok plugin allows Kotlin to access Lombok-generated getters and setters")
    fun testLombok(mavenVersion: TestVersions.Maven) {
        testProject("test-lombok-simple", mavenVersion, buildOptions.copy(javaVersion = TestVersions.Java.JDK_17)) {
            build(
                "package",
                expectedToFail = false
            ) {
                assertPluginApplied("lombok")
                assertJarExistsAndNotEmpty("target/test-lombok-simple-1.0-SNAPSHOT.jar")
            }
        }
    }

    @MavenTest
    @DisplayName("Power-assert plugin produces detailed assertion failure messages")
    fun testPowerAssert(mavenVersion: TestVersions.Maven) {
        testProject("test-power-assert", mavenVersion) {
            build(
                "package",
                expectedToFail = false
            ) {
                assertPluginApplied("power-assert")
                assertTestsPassed(1)
                assertJarExistsAndNotEmpty("target/test-power-assert-1.0-SNAPSHOT.jar")
            }
        }
    }

    @MavenTest
    // TODO KT-84463: test-extension under src/it/test-plugins registers as a Plexus component,
    //  and kotlin-maven-plugin discovers extensions via Plexus container.lookup() (see KotlinCompileMojoBase).
    //  It seems that both need to be migrated to JSR-330 to run this test with Maven 4 - remove @MavenVersions restriction after.
    @MavenVersions(additional = [])
    @DisplayName("Custom compiler plugin is configured, loaded, and executed with correct options")
    fun testCustomPlugin(mavenVersion: TestVersions.Maven) {
        testProject("test-plugins", mavenVersion) {
            build(
                "package",
                expectedToFail = false
            ) {
                assertPluginApplied("test-me")
                assertBuildLogContains(
                    "[INFO] Configuring test plugin with arguments",
                    "[INFO] Plugin applied",
                    "[INFO] Option value: my-special-value",
                )
            }
        }
    }

    @MavenTest
    /**
     * Same as in [org.jetbrains.kotlin.maven.CompilerPluginsIT.testCustomPlugin]
     */
    @MavenVersions(additional = [])
    @DisplayName("The compiler plugin classpath uses Maven's mediated plugin version")
    fun testCustomPluginVersionConflict(mavenVersion: TestVersions.Maven) {
        testProject("test-plugins", mavenVersion) {
            val extensionPom = "test-extension/pom.xml"
            modifyPomXml(extensionPom) {
                documentElement.getOrCreateChild("version").textContent = "1.0"
            }
            build("--projects", "test-extension", "--also-make", "install")
            modifyPomXml(extensionPom) {
                documentElement.getOrCreateChild("version").textContent = "2.0"
            }
            build("--projects", "test-extension", "--also-make", "install")
            modifyPomXml(extensionPom) {
                // Move version one more time to avoid "test-extension/target/classes"
                documentElement.getOrCreateChild("version").textContent = "3.0"
            }

            modifyPomXml("use-test-extension/pom.xml") {
                val plugin = findKotlinPlugin()
                plugin.removeChild(plugin.getOrCreateChild("dependencies"))
                plugin.getOrCreateChild("dependencies").appendXmlFragment(
                    """
                    <dependency>
                        <groupId>org.jetbrains.kotlin</groupId>
                        <artifactId>test-extension</artifactId>
                        <version>2.0</version>
                    </dependency>
                    <dependency>
                        <groupId>org.jetbrains.kotlin</groupId>
                        <artifactId>test-extension</artifactId>
                        <version>1.0</version>
                    </dependency>
                    """.trimIndent()
                )
            }
            build("-f", "use-test-extension/pom.xml", "compile", "-X") {
                val projectId = "org.jetbrains.kotlin:use-test-extension:jar:1.0-SNAPSHOT"
                val pluginJars = compilerPluginJarNames(projectId, "compile", "compile")
                assertEquals(listOf("test-extension-2.0.jar"), pluginJars.filter { it.startsWith("test") })
            }
        }
    }

    @MavenTest
    @DisplayName("Kotlin-dataframe plugin compiles code using generated column accessors")
    fun testKotlinDataframe(mavenVersion: TestVersions.Maven) {
        testProject("test-kotlin-dataframe", mavenVersion) {
            build(
                "package",
                expectedToFail = false
            ) {
                assertPluginApplied("kotlin-dataframe")
                assertJarExistsAndNotEmpty("target/test-kotlin-dataframe-1.0-SNAPSHOT.jar")
            }
        }
    }

    @MavenTest
    @DisplayName("KT-91998: no-arg plugin works when the shaded kotlin-maven-noarg jar is the only -Xplugin entry")
    fun testNoArgStandaloneShadedJar(mavenVersion: TestVersions.Maven) {
        testProject("test-noarg-standalone-shaded-jar", mavenVersion) {
            build(
                "package",
                expectedToFail = false
            ) {
                assertPluginApplied("no-arg")
                assertTestsPassed(1)
            }
        }
    }

    @MavenTest
    @DisplayName("KT-91998: JPA presets for both no-arg and all-open work when the shaded kotlin-maven-noarg jar is the only -Xplugin entry")
    fun testNoArgJpaStandaloneShadedJar(mavenVersion: TestVersions.Maven) {
        testProject("test-noarg-jpa-standalone-shaded-jar", mavenVersion) {
            build(
                "package",
                expectedToFail = false
            ) {
                assertPluginApplied("jpa")
                assertPluginApplied("all-open")
                assertTestsPassed(2)
            }
        }
    }

    private fun Verifier.compilerPluginJarNames(projectId: String, goal: String, executionId: String): List<String> = buildList {
        val prefix = "[$projectId $goal ($executionId)] Plugin classpaths are:"
        forEachBuildLogLine { line ->
            if (prefix in line) {
                addAll(line.substringAfter(prefix).split(',').map { File(it.trim()).name })
            }
        }
    }
}
