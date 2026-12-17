/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven

import org.apache.maven.model.Dependency
import org.apache.maven.plugin.MojoExecutionException
import org.apache.maven.plugin.logging.SystemStreamLog
import org.apache.maven.project.MavenProject
import org.eclipse.aether.DefaultRepositorySystemSession
import org.eclipse.aether.RepositorySystemSession
import org.jetbrains.kotlin.maven.MavenToolingDiagnostic.ReportingFrequency.ALWAYS
import org.jetbrains.kotlin.maven.MavenToolingDiagnostic.ReportingFrequency.ONCE_PER_BUILD
import org.jetbrains.kotlin.maven.MavenToolingDiagnostic.ReportingFrequency.ONCE_PER_PROJECT
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class MavenToolingDiagnosticsTest {

    private class RecordingLog : SystemStreamLog() {
        val warnings = mutableListOf<String>()

        override fun warn(content: CharSequence) {
            warnings += content.toString()
        }
    }

    /**
     * Reports through the static method with the repository session, which holds the per-build state:
     * MavenSession can't be created here since the transitive dependencies of maven-core are not on the test classpath.
     */
    private fun MavenToolingDiagnostic.reportToLog(
        frequency: MavenToolingDiagnostic.ReportingFrequency,
        buildSession: RepositorySystemSession?,
        project: MavenProject?,
        log: RecordingLog,
    ) = MavenToolingDiagnostic.report(frequency, buildSession, project, { log.warn(it) }, this)

    private class TestDiagnosticFactory(severity: MavenToolingDiagnostic.Severity) : MavenToolingDiagnosticFactory("TestDiagnostic", severity) {
        fun invoke(severity: MavenToolingDiagnostic.Severity? = null) =
            build(severity, "Test Title", "Test description.", "First solution.", "Second solution.")
    }

    @Test
    fun `diagnostic - the factory defines the ID and the predefined severity is the default`() {
        val diagnostic = TestDiagnosticFactory(MavenToolingDiagnostic.Severity.WARNING).invoke()

        assertEquals("TestDiagnostic", diagnostic.id)
        assertEquals(MavenToolingDiagnostic.Severity.WARNING, diagnostic.severity)
    }

    @Test
    fun `diagnostic - the call site overrides the predefined severity`() {
        val diagnostic = TestDiagnosticFactory(MavenToolingDiagnostic.Severity.WARNING).invoke(MavenToolingDiagnostic.Severity.ERROR)

        assertEquals(MavenToolingDiagnostic.Severity.ERROR, diagnostic.severity)
    }

    @Test
    fun `diagnostic - rendered with ID, title, description and solutions`() {
        assertEquals(
            """
            [TestDiagnostic] Test Title
            Test description.
            Solutions:
             * First solution.
             * Second solution.
            """.trimIndent(),
            TestDiagnosticFactory(MavenToolingDiagnostic.Severity.WARNING).invoke().render()
        )
    }

    @Test
    fun `diagnostic - multi-line solution is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            MavenToolingDiagnostic("Id", MavenToolingDiagnostic.Severity.WARNING, "Title", "Description.", listOf("first\nsecond"))
        }
    }

    @Test
    fun `diagnostic - warning is logged once per project`() {
        val log = RecordingLog()
        val session = DefaultRepositorySystemSession()
        val project = MavenProject()
        val diagnostic = TestDiagnosticFactory(MavenToolingDiagnostic.Severity.WARNING).invoke()

        diagnostic.reportToLog(ONCE_PER_PROJECT, session, project, log)
        diagnostic.reportToLog(ONCE_PER_PROJECT, session, project, log)
        diagnostic.reportToLog(ONCE_PER_PROJECT, session, MavenProject(), log)

        assertEquals(listOf(diagnostic.render(), diagnostic.render()), log.warnings)
    }

    @Test
    fun `diagnostic - warning is logged once per build`() {
        val log = RecordingLog()
        val session = DefaultRepositorySystemSession()
        val diagnostic = TestDiagnosticFactory(MavenToolingDiagnostic.Severity.WARNING).invoke()

        diagnostic.reportToLog(ONCE_PER_BUILD, session, MavenProject(), log)
        diagnostic.reportToLog(ONCE_PER_BUILD, session, MavenProject(), log)
        diagnostic.reportToLog(ONCE_PER_BUILD, DefaultRepositorySystemSession(), MavenProject(), log)

        assertEquals(listOf(diagnostic.render(), diagnostic.render()), log.warnings)
    }

    @Test
    fun `diagnostic - warning is logged on every report`() {
        val log = RecordingLog()
        val session = DefaultRepositorySystemSession()
        val project = MavenProject()
        val diagnostic = TestDiagnosticFactory(MavenToolingDiagnostic.Severity.WARNING).invoke()

        diagnostic.reportToLog(ALWAYS, session, project, log)
        diagnostic.reportToLog(ALWAYS, session, project, log)

        assertEquals(listOf(diagnostic.render(), diagnostic.render()), log.warnings)
    }

    @Test
    fun `diagnostic - warning is logged on every report without the scope of the frequency`() {
        val log = RecordingLog()
        val diagnostic = TestDiagnosticFactory(MavenToolingDiagnostic.Severity.WARNING).invoke()

        diagnostic.reportToLog(ONCE_PER_PROJECT, DefaultRepositorySystemSession(), null, log)
        diagnostic.reportToLog(ONCE_PER_PROJECT, DefaultRepositorySystemSession(), null, log)
        diagnostic.reportToLog(ONCE_PER_BUILD, null, MavenProject(), log)
        diagnostic.reportToLog(ONCE_PER_BUILD, null, MavenProject(), log)

        assertEquals(List(4) { diagnostic.render() }, log.warnings)
    }

    @Test
    fun `diagnostic - different messages are reported separately`() {
        val log = RecordingLog()
        val session = DefaultRepositorySystemSession()
        val first = TestDiagnosticFactory(MavenToolingDiagnostic.Severity.WARNING).invoke()
        val second = MavenToolingDiagnostic("Other", MavenToolingDiagnostic.Severity.WARNING, "Title", "Description.", emptyList())

        first.reportToLog(ONCE_PER_BUILD, session, null, log)
        second.reportToLog(ONCE_PER_BUILD, session, null, log)

        assertEquals(listOf(first.render(), second.render()), log.warnings)
    }

    @Test
    fun `diagnostic - error fails the build`() {
        for (frequency in MavenToolingDiagnostic.ReportingFrequency.entries) {
            val log = RecordingLog()
            val session = DefaultRepositorySystemSession()
            val project = MavenProject()
            val diagnostic = TestDiagnosticFactory(MavenToolingDiagnostic.Severity.ERROR).invoke()

            repeat(2) {
                val exception = assertFailsWith<MojoExecutionException> { diagnostic.reportToLog(frequency, session, project, log) }
                assertEquals(diagnostic.render(), exception.message)
            }
            assertEquals(emptyList(), log.warnings)
        }
    }

    @Test
    fun `diagnostic - static report passes a warning to the consumer once per project`() {
        val warnings = mutableListOf<String>()
        val project = MavenProject()
        val diagnostic = TestDiagnosticFactory(MavenToolingDiagnostic.Severity.WARNING).invoke()

        MavenToolingDiagnostic.report(ONCE_PER_PROJECT, null, project, { warnings += it }, diagnostic)
        MavenToolingDiagnostic.report(ONCE_PER_PROJECT, null, project, { warnings += it }, diagnostic)

        assertEquals(listOf(diagnostic.render()), warnings)
    }

    @Test
    fun `diagnostic - warnings reported to a log and to a consumer share the reported state`() {
        val log = RecordingLog()
        val warnings = mutableListOf<String>()
        val session = DefaultRepositorySystemSession()
        val project = MavenProject()
        val diagnostic = TestDiagnosticFactory(MavenToolingDiagnostic.Severity.WARNING).invoke()

        diagnostic.reportToLog(ONCE_PER_PROJECT, session, project, log)
        MavenToolingDiagnostic.report(ONCE_PER_PROJECT, session, project, { warnings += it }, diagnostic)
        diagnostic.reportToLog(ONCE_PER_BUILD, session, project, log)
        MavenToolingDiagnostic.report(ONCE_PER_BUILD, session, project, { warnings += it }, diagnostic)

        assertEquals(listOf(diagnostic.render(), diagnostic.render()), log.warnings)
        assertEquals(emptyList(), warnings)
    }

    @Test
    fun `diagnostic - static report of an error fails the build`() {
        val warnings = mutableListOf<String>()
        val diagnostic = TestDiagnosticFactory(MavenToolingDiagnostic.Severity.ERROR).invoke()

        val exception = assertFailsWith<MojoExecutionException> {
            MavenToolingDiagnostic.report(ONCE_PER_PROJECT, DefaultRepositorySystemSession(), MavenProject(), { warnings += it }, diagnostic)
        }

        assertEquals(diagnostic.render(), exception.message)
        assertEquals(emptyList(), warnings)
    }
    @Test
    fun `redundant kotlin-maven dependencies - rendered with the dependency coordinates`() {
        val diagnostic = MavenToolingDiagnostics.redundantKotlinMavenPluginDependencies(
            listOf("org.jetbrains.kotlin:kotlin-maven-allopen:2.5.0", "org.jetbrains.kotlin:kotlin-maven-noarg:2.5.0")
        )

        assertEquals(MavenToolingDiagnostic.Severity.WARNING, diagnostic.severity)
        assertEquals(
            """
            [RedundantKotlinMavenPluginDependencies] Redundant kotlin-maven-* Dependencies
            kotlin-maven-plugin resolves the Kotlin compiler plugins itself, so the following dependencies of kotlin-maven-plugin are not needed:
                org.jetbrains.kotlin:kotlin-maven-allopen:2.5.0
                org.jetbrains.kotlin:kotlin-maven-noarg:2.5.0
            They make kotlin-maven-plugin load the Kotlin compiler with a different classpath, which slows down the compilation.
            Solution: Remove these dependencies from the <dependencies> of kotlin-maven-plugin.
            """.trimIndent(),
            diagnostic.render()
        )
    }

    @Test
    fun `redundant kotlin-maven dependencies - only the legacy wrappers are detected`() {
        fun dependency(groupId: String, artifactId: String) = Dependency().apply {
            this.groupId = groupId
            this.artifactId = artifactId
        }

        assertTrue(KotlinCompilerPlugin.isLegacyWrapperDependency(dependency("org.jetbrains.kotlin", "kotlin-maven-allopen")))
        assertTrue(KotlinCompilerPlugin.isLegacyWrapperDependency(dependency("org.jetbrains.kotlin", "kotlin-maven-serialization")))
        assertFalse(KotlinCompilerPlugin.isLegacyWrapperDependency(dependency("org.jetbrains.kotlin", "kotlin-allopen-compiler-plugin-embeddable")))
        assertFalse(KotlinCompilerPlugin.isLegacyWrapperDependency(dependency("com.example", "kotlin-maven-allopen")))
    }
}
