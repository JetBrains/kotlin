/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

import com.intellij.openapi.util.Disposer
import java.io.File
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The acceptance protocol of the multi-unit hot compiler: descriptor parsing and
 * topological validation, a cold wave over a three-unit dependency chain, cascade and
 * short-circuit semantics of incremental waves, hot cross-unit ABI propagation (a new
 * declaration in an upstream unit is visible to a downstream unit without any cold
 * rebuild), rollback of a red unit, library tier sharing, and the library registry.
 */
class HotProjectSessionTest {
    private lateinit var tempDir: File
    private lateinit var projectRoot: File
    private var rootDisposable = Disposer.newDisposable("hot-project-test")

    private lateinit var libSource: File
    private lateinit var midSource: File
    private lateinit var appSource: File
    private lateinit var emptyJar: File

    private lateinit var session: HotProjectSession

    @BeforeTest
    fun setUp() {
        tempDir = createTempDirectory("hot-project-test").toFile()
        projectRoot = File(tempDir, "project").apply { mkdirs() }

        libSource = source("lib", "Lib.kt", """package lib\n\nfun greeting(): String = "hello"\nfun extra(): String = "extra"\n""")
        midSource = source("mid", "Mid.kt", """package mid\n\nimport lib.greeting\n\nfun mid(): String = greeting() + "-mid"\n""")
        appSource = source("app", "App.kt", """package app\n\nimport lib.greeting\nimport mid.mid\n\nfun app(): String = greeting() + "/" + mid()\n""")
        emptyJar = File(tempDir, "empty.jar")
        ZipOutputStream(emptyJar.outputStream()).use { }

        session = HotProjectSession(descriptor(), File(tempDir, "hot-work"), rootDisposable)
    }

    @AfterTest
    fun tearDown() {
        Disposer.dispose(rootDisposable)
        tempDir.deleteRecursively()
    }

    private fun source(unit: String, file: String, text: String): File =
        File(projectRoot, "$unit/src").apply { mkdirs() }.resolve(file).apply {
            writeText(text.replace("\\n", "\n"))
        }

    /** The three-unit descriptor: app → mid → lib, everything against the stdlib. */
    private fun descriptor(): HotProjectDescriptor = HotProjectDescriptor.finish(
        libraries = listOf(stdlibJar().absolutePath),
        units = listOf(
            HotUnitDescriptor("lib", listOf(libSource.parentFile.absolutePath, "-module-name", "lib", "-cp", stdlibJar().absolutePath)),
            HotUnitDescriptor("mid", listOf(midSource.parentFile.absolutePath, "-module-name", "mid", "-cp", stdlibJar().absolutePath), dependsOn = listOf("lib")),
            HotUnitDescriptor("app", listOf(appSource.parentFile.absolutePath, "-module-name", "app", "-cp", stdlibJar().absolutePath), dependsOn = listOf("mid", "lib")),
        ),
    )

    private fun stdlibJar(): File {
        val entries = System.getProperty("java.class.path").split(File.pathSeparator)
        val entry = entries.firstOrNull { File(it).name.matches(Regex("kotlin-(stdlib|runtime)(-\\d[\\d.]+.*)?\\.jar")) }
            ?: entries.firstOrNull { "kotlin-stdlib" in File(it).name }
            ?: error("kotlin-stdlib not found on the test classpath")
        return File(entry)
    }

    private fun unit(name: String): HotUnitSession = session.units.getValue(name)

    // ---------------------------------------------------- Descriptor ----------------------------------------------------

    @Test
    fun testDescriptorValidation() {
        // topological order: dependencies first
        val descriptor = descriptor()
        assertEquals(listOf("lib", "mid", "app"), descriptor.units.map { it.name })

        // duplicate names are rejected
        assertFailsWith<IllegalArgumentException> {
            HotProjectDescriptor.finish(emptyList(), listOf(HotUnitDescriptor("a", listOf("x")), HotUnitDescriptor("a", listOf("y"))))
        }
        // unknown dependency is rejected
        assertFailsWith<IllegalArgumentException> {
            HotProjectDescriptor.finish(emptyList(), listOf(HotUnitDescriptor("a", listOf("x"), dependsOn = listOf("ghost"))))
        }
        // a dependency cycle is rejected
        val cycle = assertFailsWith<IllegalStateException> {
            HotProjectDescriptor.finish(
                emptyList(),
                listOf(
                    HotUnitDescriptor("a", listOf("x"), dependsOn = listOf("b")),
                    HotUnitDescriptor("b", listOf("y"), dependsOn = listOf("a")),
                ),
            )
        }
        assertTrue("cycle" in (cycle.message ?: ""), "the error must mention the cycle")
    }

    // ---------------------------------------------------- Waves ----------------------------------------------------

    @Test
    fun testColdWaveCompilesAllUnitsAndWritesOutputs() {
        session.compileWave(force = true)

        for (name in listOf("lib", "mid", "app")) {
            val result = unitStates(name)
            assertEquals("GREEN", result.state.name, "unit $name must be green after the cold wave")
            assertTrue(unit(name).outputFingerprint() != "<missing>", "unit $name must have committed output")
            assertTrue(
                unit(name).outputDir.walkTopDown().any { it.extension == "class" },
                "unit $name must have class files",
            )
            assertTrue(
                unit(name).outputDir.walkTopDown().any { it.name.endsWith(".kotlin_module") },
                "unit $name must have Kotlin module metadata (its ABI for downstream units)",
            )
        }
    }

    @Test
    fun testUnrelatedUnitEditDoesNotCascade() {
        session.compileWave(force = true)
        val generationsBefore = session.units.values.associateBy({ it.descriptor.name }, { it.generation })

        // A body edit in the most-downstream unit recompiles only that unit.
        source("app", "App.kt", """package app\n\nimport lib.greeting\nimport mid.mid\n\nfun app(): String = greeting() + "/" + mid() + "!"\n""")
        session.compileWave(dirty = setOf("app"))

        assertEquals(generationsBefore.getValue("app") + 1, unit("app").generation, "app must recompile")
        assertEquals(generationsBefore.getValue("lib"), unit("lib").generation, "lib must be skipped")
        assertEquals(generationsBefore.getValue("mid"), unit("mid").generation, "mid must be skipped")
    }

    @Test
    fun testUpstreamAbiChangeCascadesAndPropagatesHot() {
        session.compileWave(force = true)

        // A NEW declaration in the most-upstream unit — a pure ABI change.
        source("lib", "Lib.kt", """package lib\n\nfun greeting(): String = "hello"\nfun extra(): String = "extra"\nfun added(): String = "added-by-hot-abi"\n""")
        session.compileWave(dirty = setOf("lib"))
        assertEquals("GREEN", unitStates("lib").state.name)
        assertEquals("GREEN", unitStates("mid").state.name, "mid must recompile against the new lib output")
        assertEquals("GREEN", unitStates("app").state.name, "app must recompile against the new mid output")
        assertEquals(2, unit("mid").generation.toLong(), "mid must have recompiled (2nd transaction)")
        assertEquals(2, unit("app").generation.toLong(), "app must have recompiled")

        // The hot ABI propagation proof: the downstream unit sees the NEW upstream symbol
        // through its upstream tier — no jar rebuild, no daemon restart.
        source("app", "App.kt", """package app\n\nimport lib.added\nimport mid.mid\n\nfun app(): String = added() + "/" + mid()\n""")
        session.compileWave(dirty = setOf("app"))
        assertEquals("GREEN", unitStates("app").state.name, "the new upstream declaration must resolve in the downstream unit")
    }

    @Test
    fun testRedUnitRollsBackAndDependentsKeepTheirGreenState() {
        session.compileWave(force = true)

        // mid breaks: its transaction is red, its previous green output is untouched.
        val midOutputBefore = unit("mid").outputFingerprint()
        source("mid", "Mid.kt", """package mid\n\nfun mid(): String = undefined\n""")
        session.compileWave(dirty = setOf("mid"))
        assertEquals("RED", unitStates("mid").state.name)
        assertEquals(midOutputBefore, unit("mid").outputFingerprint(), "a red transaction must not touch the committed output")
        // app was not dirty and mid did not commit a change → app keeps its green state.
        assertEquals("GREEN", unitStates("app").state.name)

        // Fixing mid cascades: its output changes, so app recompiles.
        source("mid", "Mid.kt", """package mid\n\nimport lib.greeting\n\nfun mid(): String = greeting() + "-mid-fixed"\n""")
        session.compileWave(dirty = setOf("mid"))
        assertEquals("GREEN", unitStates("mid").state.name)
        assertEquals("GREEN", unitStates("app").state.name, "app must recompile after mid's fix (upstream output changed)")
    }

    @Test
    fun testLibraryTiersAreSharedAcrossUnits() {
        session.compileWave(force = true)
        assertEquals(1, session.pool.tierCount(), "all three units share one stdlib tier")

        // A unit with a different classpath gets its own tier, sharing nothing extra.
        val affected = session.replaceUnit(
            "app",
            listOf(
                appSource.parentFile.absolutePath,
                "-module-name", "app",
                "-cp", stdlibJar().absolutePath + File.pathSeparator + emptyJar.absolutePath,
            ),
            listOf("mid", "lib"),
        )
        session.compileWave(dirty = affected)
        assertEquals(2, session.pool.tierCount(), "the reconfigured unit needs its own tier")
        assertEquals("GREEN", unitStates("app").state.name, "the replaced unit must recompile green")
    }

    @Test
    fun testLibraryRegistry() {
        session.compileWave(force = true)

        // Unloading a library that a unit references: the unit goes red until its descriptor drops it.
        val affected = session.unloadLibrary(stdlibJar().absolutePath)
        assertEquals(setOf("lib", "mid", "app"), affected)
        session.compileWave(dirty = affected)
        assertEquals("RED", unitStates("lib").state.name, "compiling without the stdlib must be red")

        // Loading it back restores the units.
        session.loadLibrary(stdlibJar().absolutePath)
        session.compileWave(dirty = affected)
        assertEquals("GREEN", unitStates("lib").state.name)
        assertEquals("GREEN", unitStates("mid").state.name)
    }

    @Test
    fun testSubmitSourceRoutesToTheOwningUnit() {
        session.compileWave(force = true)

        val owner = session.submitSource(
            libSource.absolutePath,
            """package lib

fun greeting(): String = "hot-submitted"
fun extra(): String = "extra"
""",
            null,
        )
        assertEquals("lib", owner)
        session.compileWave(dirty = setOf(owner))
        assertEquals("GREEN", unitStates("lib").state.name)
        assertEquals(2, unit("lib").generation.toLong())
    }

    @Test
    fun testSubmitSourcePatch() {
        session.compileWave(force = true)

        val owner = session.submitSource(
            libSource.absolutePath,
            null,
            """
                --- a/Lib.kt
                +++ b/Lib.kt
                @@ -1,3 +1,3 @@
                 package lib

                -fun greeting(): String = "hello"
                +fun greeting(): String = "patched"
                 fun extra(): String = "extra"
            """.trimIndent(),
        )
        assertEquals("lib", owner)
        assertTrue(
            libSource.readText().contains("\"patched\""),
            "the unified diff must have been applied",
        )
        session.compileWave(dirty = setOf(owner))
        assertEquals("GREEN", unitStates("lib").state.name)
    }

    // ---------------------------------------------------- Status ----------------------------------------------------

    @Test
    fun testStatusDocument() {
        assertTrue("""state":"COLD"""" in session.statusJson(), "before the cold wave the daemon is cold")
        session.compileWave(force = true)
        val status = session.statusJson()
        assertTrue("""state":"GREEN"""" in status)
        assertTrue(""""name":"lib"""" in status)
        assertTrue(""""name":"mid"""" in status)
        assertTrue(""""name":"app"""" in status)
    }

    private fun unitStates(name: String): HotResult =
        session.unitResult(name) ?: error("no result for unit $name")
}
