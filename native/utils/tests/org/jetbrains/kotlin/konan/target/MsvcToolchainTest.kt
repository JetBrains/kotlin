/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target

import org.jetbrains.kotlin.konan.KonanExternalToolFailure
import org.jetbrains.kotlin.konan.KonanPendingCompilationError
import org.jetbrains.kotlin.konan.TempFiles
import org.jetbrains.kotlin.konan.exec.Command
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.util.Properties
import kotlin.io.path.Path
import kotlin.io.path.readLines

class MsvcToolchainTest {
    @TempDir lateinit var root: File

    private fun config(target: KonanTarget = KonanTarget.MSVC_X64): Configurables {
        val properties = Properties().apply {
            File(System.getProperty("konanProperties")).inputStream().use { load(it) }
            // The compiler distribution normally supplies the host's LLVM paths at build time.
            val host = HostManager.host.name
            setProperty("llvm.$host.dev", root.resolve("LLVM tools").absolutePath)
            setProperty("llvmVersion.$host", "21")
            setProperty("airplaneMode", "true")
        }
        return loadConfigurables(target, properties, root.path)
    }

    @Test
    fun nativeAndCStubArguments() {
        val config = config() as MsvcConfigurables
        val clang = ClangArgs.Native(config)
        val args = clang.clangXXArgs.toList()
        assertEquals("x86_64-pc-windows-msvc", args[args.indexOf("-target") + 1])
        assertTrue(args.containsAll(listOf("-fexceptions", "-fcxx-exceptions", "-fms-runtime-lib=static")))
        assertFalse("-fcxx-exceptions" in clang.clangArgs)
        assertFalse(args.any { it.startsWith("-B") || it.startsWith("--sysroot") || it.startsWith("-Wl,") || it == "-fPIC" })
        assertFalse("-femulated-tls" in config.clangFlags)
        assertTrue(ClangArgs.CStubs(config).clangArgs.any { it.endsWith("/no-sysroot") })
        assertTrue(clang.clangPaths.none { it.contains("msys2") })
        assertTrue(config.absoluteLinker.replace('\\', '/').endsWith("/bin/lld-link" + if (HostManager.hostIsWindows) ".exe" else ""))
    }

    @Test
    fun mingwKeepsItsOwnAbi() {
        val mingw = config(KonanTarget.MINGW_X64) as MingwConfigurables
        val args = ClangArgs.Native(mingw).clangArgs
        assertTrue("x86_64-pc-windows-gnu" in args)
        assertTrue("-femulated-tls" in mingw.clangFlags)
        assertTrue(args.any { it.startsWith("--sysroot=") })
        assertTrue("x86_64-pc-windows-msvc" in ClangArgs.Jni(mingw).clangArgs)
    }

    @Test
    fun separatesToolsetAndSdkHeaderFlagsFromLinkerFlags() {
        val vc = Msvc.CustomPath(root.resolve("VC tools").toPath())
        val sdk = WindowsKit.CustomPath(root.resolve("Windows Kit").toPath(), KonanTarget.MSVC_X64)
        assertEquals(listOf("-Xmicrosoft-visualc-tools-root", root.resolve("VC tools").absolutePath), vc.headerFlags())
        assertEquals(listOf("-Xmicrosoft-windows-sdk-root", root.resolve("Windows Kit").absolutePath), sdk.headerFlags())
        assertEquals(listOf("-vctoolsdir:${root.resolve("VC tools").absolutePath}"), vc.linkerFlags())
        assertEquals("/libpath:${root.resolve("Windows Kit/Lib/um/x64").absolutePath}", sdk.linkerFlags().last())
    }

    @Test
    fun mapsClangLibraryOptionsAndPreservesNativeArguments() {
        val args = listOf("-LC:\\Native SDK", "-L", "other path", "-lws2_32", "-l", "kernel32", "-l:literal.lib",
                "-Wl,-Bstatic,-lz,-Bdynamic", "/debug", "-LIBPATH:folder", "-ltcg", "-lldignoreenv", "-lib",
                "-Xlinker", "/opt:ref", "-Xlinker", "-ladvapi32")
        assertEquals(
            listOf("/libpath:C:\\Native SDK", "/libpath:other path", "ws2_32.lib", "kernel32.lib", "literal.lib",
                    "z.lib", "/debug", "-LIBPATH:folder", "-ltcg", "-lldignoreenv", "-lib", "/opt:ref", "advapi32.lib"),
            msvcLinkerArguments(args)
        )
    }

    @Test
    fun invalidLinkerOptionsAreCompilationErrors() {
        for (option in listOf("-L", "-l", "-l:", "-Xlinker")) {
            val failure = assertThrows<IllegalArgumentException> { msvcLinkerArguments(listOf(option)) }
            assertTrue(failure is KonanPendingCompilationError)
            assertTrue(failure.message.orEmpty().contains(option))
        }
    }

    @Test
    fun missingToolRetainsItsNameAndCause() {
        val linker = root.resolve("missing tools/lld-link").absolutePath
        val error = assertThrows<KonanExternalToolFailure> { Command(linker).execute() }
        assertEquals(linker, error.toolName)
        assertTrue(error.message.contains(linker))
        assertTrue(error.cause is IOException)
    }

    @Test
    fun writesWindowsResponseFilesAndOneDllSwitch() {
        val tools = linker(config())
        val temp = TempFiles()
        try {
            fun command(kind: LinkerOutputKind) = with(tools) {
                LinkerArguments(temp, listOf("code.obj"), "result", listOf("C:\\lib path\\runtime.lib"), emptyList(),
                        listOf("-luser32"), false, false, kind, "").finalLinkCommands().single()
            }
            val dll = command(LinkerOutputKind.DYNAMIC_LIBRARY)
            assertEquals(1, dll.args.count { it.equals("/dll", ignoreCase = true) })
            assertTrue("user32.lib" in dll.args)
            val responseFiles = dll.args.filter { it.startsWith('@') }.map { Path(it.drop(1)).readLines() }
            assertEquals(listOf(listOf("\"code.obj\""), listOf("\"C:\\lib path\\runtime.lib\"")), responseFiles)
            assertFalse(command(LinkerOutputKind.EXECUTABLE).args.any { it.equals("/dll", ignoreCase = true) })
            val archive = command(LinkerOutputKind.STATIC_LIBRARY)
            assertTrue(archive.argsWithExecutable.first().endsWith("llvm-ar"))
            assertEquals(listOf("\"code.obj\"", "\"C:\\lib path\\runtime.lib\""),
                    Path(archive.args.single { it.startsWith('@') }.drop(1)).readLines())
        } finally {
            temp.dispose()
        }
    }

    @Test
    fun resolvesMsvcCompilerRtLibraryName() {
        root.resolve("LLVM tools/lib/clang/21").mkdirs()
        val rt = linker(config()).provideCompilerRtLibrary("builtins")
        assertNotNull(rt)
        assertTrue(rt!!.replace('\\', '/').endsWith("/lib/windows/clang_rt.builtins-x86_64.lib"))
    }

    @Test
    fun fallsBackToMulticallLldWhenLldLinkIsAbsent() {
        val exeSuffix = if (HostManager.hostIsWindows) ".exe" else ""
        val lld = root.resolve("LLVM tools/bin/lld$exeSuffix").apply {
            parentFile.mkdirs()
            createNewFile()
        }
        val tools = linker(config())
        val temp = TempFiles()
        try {
            val command = with(tools) {
                LinkerArguments(temp, listOf("code.obj"), "result.exe", emptyList(), emptyList(),
                        emptyList(), false, false, LinkerOutputKind.EXECUTABLE, "").finalLinkCommands().single()
            }
            assertEquals(lld.absolutePath, command.argsWithExecutable.first())
            assertEquals(listOf("-flavor", "link"), command.args.take(2))
        } finally {
            temp.dispose()
        }
    }
}
