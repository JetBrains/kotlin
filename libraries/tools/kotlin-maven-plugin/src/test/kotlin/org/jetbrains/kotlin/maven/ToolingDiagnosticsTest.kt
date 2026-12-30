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
import org.jetbrains.kotlin.maven.ToolingDiagnostic.ReportingFrequency.ALWAYS
import org.jetbrains.kotlin.maven.ToolingDiagnostic.ReportingFrequency.ONCE_PER_BUILD
import org.jetbrains.kotlin.maven.ToolingDiagnostic.ReportingFrequency.ONCE_PER_PROJECT
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class ToolingDiagnosticsTest {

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
    private fun ToolingDiagnostic.reportToLog(
        frequency: ToolingDiagnostic.ReportingFrequency,
        buildSession: RepositorySystemSession?,
        project: MavenProject?,
        log: RecordingLog,
    ) = ToolingDiagnostic.report(frequency, buildSession, project, { log.warn(it) }, this)

    private class TestDiagnosticFactory(severity: ToolingDiagnostic.Severity) : ToolingDiagnosticFactory("TestDiagnostic", severity) {
        fun invoke(severity: ToolingDiagnostic.Severity? = null, description: String = "Test description.") =
            if (severity == null) build("Test Title", description, "First solution.", "Second solution.")
            else build(severity, "Test Title", description, "First solution.", "Second solution.")
    }

    @Test
    fun `diagnostic - the factory defines the ID and the predefined severity is the default`() {
        val diagnostic = TestDiagnosticFactory(ToolingDiagnostic.Severity.WARNING).invoke()

        assertEquals("TestDiagnostic", diagnostic.id)
        assertEquals(ToolingDiagnostic.Severity.WARNING, diagnostic.severity)
    }

    @Test
    fun `diagnostic - the call site overrides the predefined severity`() {
        val diagnostic = TestDiagnosticFactory(ToolingDiagnostic.Severity.WARNING).invoke(ToolingDiagnostic.Severity.ERROR)

        assertEquals(ToolingDiagnostic.Severity.ERROR, diagnostic.severity)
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
            TestDiagnosticFactory(ToolingDiagnostic.Severity.WARNING).invoke().render()
        )
    }

    @Test
    fun `diagnostic - multi-line solution is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            ToolingDiagnostic(
                "Id",
                ToolingDiagnostic.Severity.WARNING,
                "Title",
                "Description.",
                listOf("first\nsecond")
            )
        }
    }

    @Test
    fun `diagnostic - warning is logged once per project`() {
        val log = RecordingLog()
        val session = DefaultRepositorySystemSession()
        val project = MavenProject()
        val diagnostic = TestDiagnosticFactory(ToolingDiagnostic.Severity.WARNING).invoke()

        diagnostic.reportToLog(ONCE_PER_PROJECT, session, project, log)
        diagnostic.reportToLog(ONCE_PER_PROJECT, session, project, log)
        diagnostic.reportToLog(ONCE_PER_PROJECT, session, MavenProject(), log)

        assertEquals(listOf(diagnostic.render(), diagnostic.render()), log.warnings)
    }

    @Test
    fun `diagnostic - warning is logged once per build`() {
        val log = RecordingLog()
        val session = DefaultRepositorySystemSession()
        val diagnostic = TestDiagnosticFactory(ToolingDiagnostic.Severity.WARNING).invoke()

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
        val diagnostic = TestDiagnosticFactory(ToolingDiagnostic.Severity.WARNING).invoke()

        diagnostic.reportToLog(ALWAYS, session, project, log)
        diagnostic.reportToLog(ALWAYS, session, project, log)

        assertEquals(listOf(diagnostic.render(), diagnostic.render()), log.warnings)
    }

    @Test
    fun `diagnostic - warning is logged on every report without the scope of the frequency`() {
        val log = RecordingLog()
        val diagnostic = TestDiagnosticFactory(ToolingDiagnostic.Severity.WARNING).invoke()

        diagnostic.reportToLog(ONCE_PER_PROJECT, DefaultRepositorySystemSession(), null, log)
        diagnostic.reportToLog(ONCE_PER_PROJECT, DefaultRepositorySystemSession(), null, log)
        diagnostic.reportToLog(ONCE_PER_BUILD, null, MavenProject(), log)
        diagnostic.reportToLog(ONCE_PER_BUILD, null, MavenProject(), log)

        assertEquals(List(4) { diagnostic.render() }, log.warnings)
    }

    @Test
    fun `diagnostic - diagnostics with different IDs are reported separately`() {
        val log = RecordingLog()
        val session = DefaultRepositorySystemSession()
        val first = TestDiagnosticFactory(ToolingDiagnostic.Severity.WARNING).invoke()
        val second =
            ToolingDiagnostic("Other", ToolingDiagnostic.Severity.WARNING, "Title", "Description.", emptyList())

        first.reportToLog(ONCE_PER_BUILD, session, null, log)
        second.reportToLog(ONCE_PER_BUILD, session, null, log)

        assertEquals(listOf(first.render(), second.render()), log.warnings)
    }

    /**
     * Diagnostics are deduplicated by ID, so a diagnostic with a parameterized message, e.g. with a project name,
     * is reported only once in the scope of the frequency.
     */
    @Test
    fun `diagnostic - diagnostics with the same ID and different messages are reported once`() {
        val factory = TestDiagnosticFactory(ToolingDiagnostic.Severity.WARNING)
        val first = factory.invoke(description = "Description of project 'a'.")
        val second = factory.invoke(description = "Description of project 'b'.")

        val buildLog = RecordingLog()
        val session = DefaultRepositorySystemSession()
        first.reportToLog(ONCE_PER_BUILD, session, MavenProject(), buildLog)
        second.reportToLog(ONCE_PER_BUILD, session, MavenProject(), buildLog)
        assertEquals(listOf(first.render()), buildLog.warnings)

        val projectLog = RecordingLog()
        val project = MavenProject()
        first.reportToLog(ONCE_PER_PROJECT, null, project, projectLog)
        second.reportToLog(ONCE_PER_PROJECT, null, project, projectLog)
        assertEquals(listOf(first.render()), projectLog.warnings)

        val alwaysLog = RecordingLog()
        first.reportToLog(ALWAYS, session, project, alwaysLog)
        second.reportToLog(ALWAYS, session, project, alwaysLog)
        assertEquals(listOf(first.render(), second.render()), alwaysLog.warnings)
    }

    @Test
    fun `diagnostic - error fails the build`() {
        for (frequency in ToolingDiagnostic.ReportingFrequency.entries) {
            val log = RecordingLog()
            val session = DefaultRepositorySystemSession()
            val project = MavenProject()
            val diagnostic = TestDiagnosticFactory(ToolingDiagnostic.Severity.ERROR).invoke()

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
        val diagnostic = TestDiagnosticFactory(ToolingDiagnostic.Severity.WARNING).invoke()

        ToolingDiagnostic.report(ONCE_PER_PROJECT, null, project, { warnings += it }, diagnostic)
        ToolingDiagnostic.report(ONCE_PER_PROJECT, null, project, { warnings += it }, diagnostic)

        assertEquals(listOf(diagnostic.render()), warnings)
    }

    @Test
    fun `diagnostic - warnings reported to a log and to a consumer share the reported state`() {
        val log = RecordingLog()
        val warnings = mutableListOf<String>()
        val session = DefaultRepositorySystemSession()
        val project = MavenProject()
        val diagnostic = TestDiagnosticFactory(ToolingDiagnostic.Severity.WARNING).invoke()

        diagnostic.reportToLog(ONCE_PER_PROJECT, session, project, log)
        ToolingDiagnostic.report(ONCE_PER_PROJECT, session, project, { warnings += it }, diagnostic)
        diagnostic.reportToLog(ONCE_PER_BUILD, session, project, log)
        ToolingDiagnostic.report(ONCE_PER_BUILD, session, project, { warnings += it }, diagnostic)

        assertEquals(listOf(diagnostic.render(), diagnostic.render()), log.warnings)
        assertEquals(emptyList(), warnings)
    }

    @Test
    fun `diagnostic - static report of an error fails the build`() {
        val warnings = mutableListOf<String>()
        val diagnostic = TestDiagnosticFactory(ToolingDiagnostic.Severity.ERROR).invoke()

        val exception = assertFailsWith<MojoExecutionException> {
            ToolingDiagnostic.report(ONCE_PER_PROJECT, DefaultRepositorySystemSession(), MavenProject(), { warnings += it }, diagnostic)
        }

        assertEquals(diagnostic.render(), exception.message)
        assertEquals(emptyList(), warnings)
    }

    @Test
    fun `legacy compiler plugins - bundled plugins and their options migrate to the DSL, the rest stays`() {
        val migration = LegacyCompilerPluginsMigration.create(
            listOf("all-open", "spring", "my-plugin"),
            listOf("all-open:annotation=test.AllOpen", "all-open:unknown=x", "my-plugin:foo=bar"),
            null,
        )

        val warning = ToolingDiagnostics.legacyCompilerPluginsConfiguration(migration.migratedPluginNames())
        val diagnostic = ToolingDiagnostics.compilerPluginsSettingsDslMigration(migration)

        assertEquals(ToolingDiagnostic.Severity.WARNING, warning.severity)
        assertEquals(
            """
            [LegacyCompilerPluginsConfiguration] Legacy Kotlin Compiler Plugins Configuration
            The Kotlin compiler plugins 'all-open', 'spring' are configured with the <compilerPlugins> and <pluginOptions> parameters of kotlin-maven-plugin.
            IDEs cannot validate or complete these parameters, unlike the dedicated tags for these plugins in the <configuration> of kotlin-maven-plugin.
            Solution: Configure these plugins with the dedicated tags, as the CompilerPluginsSettingsDslMigration diagnostic suggests.
            """.trimIndent(),
            warning.render()
        )

        assertEquals(ToolingDiagnostic.Severity.WARNING, diagnostic.severity)
        assertEquals(
            """
            [CompilerPluginsSettingsDslMigration] Migration to the Kotlin Compiler Plugins Settings DSL
            To configure the Kotlin compiler plugins 'all-open', 'spring' with the dedicated tags, add the following to the <configuration> of kotlin-maven-plugin:

                <allOpen>
                    <annotations>
                        <annotation>test.AllOpen</annotation>
                    </annotations>
                </allOpen>
                <spring/>

            The following entries have no dedicated tags, keep them as they are:

                <compilerPlugins>
                    <plugin>my-plugin</plugin>
                </compilerPlugins>
                <pluginOptions>
                    <option>all-open:unknown=x</option>
                    <option>my-plugin:foo=bar</option>
                </pluginOptions>
            Solution: Replace the listed <compilerPlugins> and <pluginOptions> entries with the tags above.
            """.trimIndent(),
            diagnostic.render()
        )
    }

    @Test
    fun `legacy compiler plugins - options of a plugin enabled through the DSL also migrate`() {
        val migration = LegacyCompilerPluginsMigration.create(
            null,
            listOf("no-arg:annotation=test.NoArg", "no-arg:invokeInitializers=false", "no-arg:invokeInitializers=true", "lombok:config=a&b"),
            null,
        )

        assertTrue(migration.hasMigratablePlugins())
        assertFalse(migration.hasRemainingEntries())
        assertEquals(listOf("no-arg", "lombok"), migration.migratedPluginNames())
        assertEquals(
            """
            <noArg>
                <annotations>
                    <annotation>test.NoArg</annotation>
                </annotations>
                <invokeInitializers>true</invokeInitializers>
            </noArg>
            <lombok>
                <config>a&amp;b</config>
            </lombok>

            """.trimIndent(),
            migration.renderDsl()
        )
    }

    @Test
    fun `legacy compiler plugins - only third-party plugins need no migration`() {
        val migration = LegacyCompilerPluginsMigration.create(listOf("my-plugin"), listOf("my-plugin:foo=bar", "malformed"), null)

        assertFalse(migration.hasMigratablePlugins())
    }

    @Test
    fun `legacy compiler plugins - the project base directory is rendered as an expression`() {
        val basedir = File("project").absoluteFile
        val migration = LegacyCompilerPluginsMigration.create(
            null,
            listOf(
                "lombok:config=$basedir/lombok.config",
                "kotlin-dataframe:schemasPath=$basedir",
                "my-plugin:path=$basedir${File.separator}x",
                "my-plugin:sibling=${basedir}2/x",
            ),
            basedir,
        )

        assertEquals(
            """
            <lombok>
                <config>${'$'}{project.basedir}/lombok.config</config>
            </lombok>
            <dataframe>
                <schemasPath>${'$'}{project.basedir}</schemasPath>
            </dataframe>

            """.trimIndent(),
            migration.renderDsl()
        )
        assertEquals(
            """
            <pluginOptions>
                <option>my-plugin:path=${'$'}{project.basedir}${File.separator}x</option>
                <option>my-plugin:sibling=${basedir}2/x</option>
            </pluginOptions>

            """.trimIndent(),
            migration.renderRemainingEntries()
        )
    }

    @Test
    fun `legacy compiler plugins - the base directory is recognized through a symlink`() {
        val tempDir = Files.createTempDirectory("legacy-compiler-plugins").toFile().canonicalFile
        try {
            val realBasedir = File(tempDir, "real").apply { mkdirs() }
            val linkedBasedir = File(tempDir, "link")
            if (runCatching { Files.createSymbolicLink(linkedBasedir.toPath(), realBasedir.toPath()) }.isFailure) {
                return // Symlinks are not available, e.g. on Windows without the privilege
            }

            val migration = LegacyCompilerPluginsMigration.create(null, listOf("lombok:config=$realBasedir/lombok.config"), linkedBasedir)

            assertTrue(migration.renderDsl().contains("<config>${'$'}{project.basedir}/lombok.config</config>"), migration.renderDsl())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `legacy compiler plugins - DSL options match the settings beans`() {
        for (plugin in KotlinCompilerPlugin.entries) {
            val beanClass = KotlinCompileMojoBase::class.java.getDeclaredField(plugin.dslTagName).type
            val dslOptions = LegacyCompilerPluginsMigration.dslOptions(plugin)

            assertEquals(
                beanClass.fields.map { it.name }.toSet(),
                dslOptions.map { it.listTag ?: it.key }.toSet(),
                "DSL options of ${plugin.pluginName}"
            )

            val bean = beanClass.getConstructor().newInstance() as CompilerPluginSettings
            for (option in dslOptions) {
                val field = beanClass.getField(option.listTag ?: option.key)
                field.set(bean, if (option.listTag != null) listOf("value") else if (field.type == Boolean::class.javaObjectType) true else "value")
            }
            assertEquals(
                dslOptions.map { it.key }.toSet(),
                bean.toPluginOptions().map { it.key }.toSet(),
                "Plugin options rendered by the settings bean of ${plugin.pluginName}"
            )
        }
    }

    @Test
    fun `redundant kotlin-maven dependencies - rendered with the dependency coordinates`() {
        val diagnostic = ToolingDiagnostics.redundantKotlinMavenPluginDependencies(
            listOf("org.jetbrains.kotlin:kotlin-maven-allopen:2.5.0", "org.jetbrains.kotlin:kotlin-maven-noarg:2.5.0")
        )

        assertEquals(ToolingDiagnostic.Severity.WARNING, diagnostic.severity)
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
