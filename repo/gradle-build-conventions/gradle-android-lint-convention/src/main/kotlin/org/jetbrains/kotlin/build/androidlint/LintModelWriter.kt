/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.build.androidlint

import java.io.File

/**
 * Writes the minimal "lint model" that lets Android Lint analyze a plain JVM module without the Android Gradle Plugin.
 *
 * The produced directory contains `module.xml`, `main.xml`, `main-artifact-libraries.xml` and `main-artifact-dependencies.xml`
 * and is passed to lint via `--lint-model`.
 */
internal object LintModelWriter {
    const val VARIANT_NAME = "main"

    /**
     * Bare jars/directories are exposed to lint as "local aar" libraries which makes lint accept them without Gradle module coordinates.
     */
    private fun libraryName(file: File) = "__local_aars__:${file.absolutePath}:unspecified@jar"

    fun write(
        modelDirectory: File,
        projectDirectory: File,
        sourceDirectories: List<File>,
        classOutputDirectories: List<File>,
        compileClasspath: List<File>,
        javaSourceLevel: String,
        baselineFile: File? = null,
        lintConfigFile: File? = null,
    ) {
        modelDirectory.mkdirs()

        val sourceDirs = sourceDirectories.filter { it.exists() }.joinToString(":") { it.absolutePath }
        val classesDirs = classOutputDirectories.filter { it.exists() }.joinToString(":") { it.absolutePath }

        modelDirectory.resolve("$VARIANT_NAME.xml").writeText(
            """
            <variant name="$VARIANT_NAME" package="" debuggable="true">
              <buildFeatures/>
              <sourceProviders>
                <sourceProvider javaDirectories="${sourceDirs.xmlEscaped()}"/>
              </sourceProviders>
              <testSourceProviders>
              </testSourceProviders>
              <testFixturesSourceProviders>
              </testFixturesSourceProviders>
              <artifact
                  classOutputs="${classesDirs.xmlEscaped()}"
                  type="MAIN"
                  applicationId="">
              </artifact>
            </variant>
            """.trimIndent()
        )

        // In the model-based mode lint takes the baseline and the config from the model rather than from the command line
        val optionalLintOptions = buildString {
            baselineFile?.let { append("\n                  baselineFile=\"${it.absolutePath.xmlEscaped()}\"") }
            lintConfigFile?.let { append("\n                  lintConfig=\"${it.absolutePath.xmlEscaped()}\"") }
        }
        modelDirectory.resolve("module.xml").writeText(
            """
            <lint-module
                format="1"
                dir="${projectDirectory.absolutePath.xmlEscaped()}"
                name=""
                type="JAVA_LIBRARY"
                maven=""
                agpVersion=""
                buildFolder="build"
                resourcePrefix=""
                javaSourceLevel="${javaSourceLevel.xmlEscaped()}"
                compileTarget=""
                neverShrinking="true"
                highlightGradualR8Api="false">
              <lintOptions
                  abortOnError="true"
                  absolutePaths="false"
                  checkReleaseBuilds="true"
                  explainIssues="true"$optionalLintOptions/>
              <variant name="$VARIANT_NAME"/>
            </lint-module>
            """.trimIndent()
        )

        modelDirectory.resolve("$VARIANT_NAME-artifact-libraries.xml").writeText(
            buildString {
                append("<libraries>")
                compileClasspath.forEach {
                    val path = it.absolutePath.xmlEscaped()
                    append(
                        """
                        <library
                          name="${libraryName(it).xmlEscaped()}"
                          jars="$path"
                          resolved="${"__local_aars__:${it.absolutePath}:unspecified".xmlEscaped()}"/>
                        """.trimIndent()
                    )
                }
                append("</libraries>")
            }
        )

        val commaSeparatedClasspath = compileClasspath.joinToString(",") { libraryName(it) }.xmlEscaped()
        fun StringBuilder.appendDependencies() {
            compileClasspath.forEach {
                append(
                    """
                    <dependency
                        name="${libraryName(it).xmlEscaped()}"
                        simpleName="${it.absolutePath.xmlEscaped()}"/>
                    """.trimIndent()
                )
            }
        }
        modelDirectory.resolve("$VARIANT_NAME-artifact-dependencies.xml").writeText(
            buildString {
                append("<dependencies>")
                append("<compile roots=\"$commaSeparatedClasspath\">")
                appendDependencies()
                append("</compile>")
                append("<package roots=\"$commaSeparatedClasspath\">")
                appendDependencies()
                append("</package>")
                append("</dependencies>")
            }
        )
    }

    private fun String.xmlEscaped(): String = buildString(length) {
        for (c in this@xmlEscaped) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(c)
            }
        }
    }
}
