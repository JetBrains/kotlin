/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
package org.jetbrains.kotlin.utils

import org.jetbrains.annotations.NonNls
import java.io.*
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFilePermission
import java.util.*
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.function.Predicate
import java.util.logging.Level
import java.util.logging.Logger
import java.util.regex.Pattern
import kotlin.math.max
import kotlin.math.min

/**
 * A copy of the subset of `com.intellij.openapi.util.io.FileUtil`/`FileUtilRt` used by the compiler.
 */
object FileUtilKt {
    private val LOG: Logger = Logger.getLogger(FileUtilKt::class.java.getName())

    private val OS_NAME = System.getProperty("os.name").lowercase()
    private val IS_WINDOWS = OS_NAME.startsWith("windows")
    private val IS_MAC = OS_NAME.startsWith("mac")
    private val IS_UNIX = !IS_WINDOWS
    private val IS_FILE_SYSTEM_CASE_SENSITIVE =
        IS_UNIX && !IS_MAC || "true".equals(System.getProperty("idea.case.sensitive.fs"), ignoreCase = true)

    private const val KILOBYTE = 1024
    private const val DEFAULT_INTELLISENSE_LIMIT = 2500 * KILOBYTE

    const val MEGABYTE: Int = KILOBYTE * KILOBYTE

    /**
     * File size that is 'big enough' to load.
     * Used to either skip the file content loading completely, if larger -- or at least to switch from simple
     * one-chunk loading to more memory-efficient incremental loading
     */
    val LARGE_FOR_CONTENT_LOADING: Int = max(20 * MEGABYTE, max(userFileSizeLimit, userContentLoadLimit))

    private const val MAX_FILE_IO_ATTEMPTS = 10
    private val TRY_GC_IF_FILE_DELETE_FAILS = "true" == System.getProperty("idea.fs.try-gc-if-file-delete-fails", "true")
    private val USE_FILE_CHANNELS = "true".equals(System.getProperty("idea.fs.useChannels"), ignoreCase = true)

    private var ourCanonicalTempPathCache: String? = null

    private val RANDOM = Random()

    private val NULL_APPENDABLE: Appendable = object : Appendable {
        override fun append(csq: CharSequence?): Appendable {
            return this
        }

        override fun append(csq: CharSequence?, start: Int, end: Int): Appendable {
            return this
        }

        override fun append(c: Char): Appendable {
            return this
        }
    }

    /**
     * Comparing paths by elements and without taking separators into account.
     * The key difference from [String.compareTo] is that "a/b" is less than "a.b":
     * instead of character-to-character matching, the paths are compared as ["a", "b"] vs. ["a.b"].
     */
    private val OS_AGNOSTIC_PATH_COMPARATOR = Comparator { path1: String?, path2: String? ->
        if (path1 === path2) return@Comparator 0
        if (path1 == null) return@Comparator -1
        if (path2 == null) return@Comparator 1

        val length1 = path1.length
        val length2 = path2.length
        val ignoreCase = !IS_FILE_SYSTEM_CASE_SENSITIVE

        var pos = 0
        while (pos < length1 && pos < length2) {
            val ch1 = path1.get(pos)
            val ch2 = path2.get(pos)
            if (ch1 == ch2) {
                pos++
                continue
            }
            if (ch1 == '/') {
                if (ch2 == '\\') {
                    pos++
                    continue
                }
                return@Comparator -1
            } else if (ch1 == '\\') {
                if (ch2 == '/') {
                    pos++
                    continue
                }
                return@Comparator -1
            } else if (ch2 == '/' || ch2 == '\\') {
                return@Comparator 1
            }
            val diff = compare(ch1, ch2, ignoreCase)
            if (diff != 0) {
                return@Comparator diff
            }
            pos++
        }
        Integer.compare(length1, length2)
    }

    /*
     * Character and string helpers (inlined from StringUtilRt/Strings to keep this class IntelliJ-free).
     */
    private fun toUpperCase(ch: Char): Char {
        if (ch.code <= 0x7F) {
            if (ch >= 'a' && ch <= 'z') {
                //in ASCII lower and upper case letters differ by a single bit:
                return (ch.code and 0b1101_1111).toChar()
            }
            return ch
        }
        return ch.uppercaseChar()
    }

    private fun toLowerCase(ch: Char): Char {
        if (ch.code <= 0x7F) {
            if (ch >= 'A' && ch <= 'Z') {
                //in ASCII lower and upper case letters differ by a single bit:
                return (ch.code or 0b0010_0000).toChar()
            }
            return ch
        }
        return ch.lowercaseChar()
    }

    private fun charsEqualIgnoreCase(a: Char, b: Char): Boolean {
        return a == b || toUpperCase(a) == toUpperCase(b) || toLowerCase(a) == toLowerCase(b)
    }

    private fun compare(c1: Char, c2: Char, ignoreCase: Boolean): Int {
        // duplicating String.equalsIgnoreCase logic
        var d = c1.code - c2.code
        if (d == 0 || !ignoreCase) {
            return d
        }
        // If characters don't match but case may be ignored,
        // try converting both characters to uppercase.
        // If the results match, then the comparison scan should
        // continue.
        val u1 = toUpperCase(c1)
        val u2 = toUpperCase(c2)
        d = u1.code - u2.code
        if (d != 0) {
            // Unfortunately, conversion to uppercase does not work properly
            // for the Georgian alphabet, which has strange rules about case
            // conversion.  So we need to make one last check before
            // exiting.
            d = toLowerCase(u1).code - toLowerCase(u2).code
        }
        return d
    }

    private fun lastIndexOf(s: CharSequence, c: Char, start: Int, end: Int): Int {
        var start = start
        start = max(start, 0)
        for (i in min(end, s.length) - 1 downTo start) {
            if (s.get(i) == c) return i
        }
        return -1
    }

    private fun endsWith(text: CharSequence, suffix: CharSequence): Boolean {
        val l1 = text.length
        val l2 = suffix.length
        if (l1 < l2) return false

        for (i in l1 - 1 downTo l1 - l2) {
            if (text.get(i) != suffix.get(i + l2 - l1)) return false
        }
        return true
    }

    private fun stringHashCodeInsensitive(chars: CharSequence): Int {
        var h = 0
        for (off in 0..<chars.length) {
            h = 31 * h + toLowerCase(chars.get(off)).code
        }
        return h
    }

    /*
     * Path and name utilities.
     */
    @JvmStatic
    @NonNls
    fun toSystemIndependentName(path: String): String {
        return path.replace('\\', '/')
    }

    @JvmStatic
    fun toSystemDependentName(path: String): String {
        return path.replace('/', File.separatorChar).replace('\\', File.separatorChar)
    }

    fun getNameWithoutExtension(name: String): String {
        return getNameWithoutExtension(name as CharSequence).toString()
    }

    private fun getNameWithoutExtension(name: CharSequence): CharSequence {
        val i = lastIndexOf(name, '.', 0, name.length)
        return if (i < 0) name else name.subSequence(0, i)
    }

    fun getExtension(fileName: String): String {
        val index = fileName.lastIndexOf('.')
        if (index < 0) return ""
        return fileName.substring(index + 1)
    }

    @JvmStatic
    fun extensionEquals(@NonNls filePath: String, @NonNls extension: String): Boolean {
        val extLen = extension.length
        if (extLen == 0) {
            val lastSlash = max(filePath.lastIndexOf('/'), filePath.lastIndexOf('\\'))
            return filePath.indexOf('.', lastSlash + 1) == -1
        }
        val extStart = filePath.length - extLen
        return extStart >= 1 && filePath.get(extStart - 1) == '.' && filePath.regionMatches(
            extStart,
            extension,
            0,
            extLen,
            ignoreCase = !IS_FILE_SYSTEM_CASE_SENSITIVE
        )
    }

    /**
     * Converts given path to canonical representation by eliminating '.'s, traversing '..'s, and omitting duplicate separators.
     * Please note that this method is symlink-unfriendly (i.e. result of "/path/to/link/../next" most probably will differ from
     * what [File.getCanonicalPath] will return), so if the path may contain symlinks,
     * consider using [File.getCanonicalPath] instead.
     */
    @JvmStatic
    fun toCanonicalPath(path: String?): String? {
        var path = path
        val separatorChar = File.separatorChar
        val removeLastSlash = true
        if (path == null || path.isEmpty()) {
            return path
        }
        if (path.get(0) == '.') {
            if (path.length == 1) {
                return ""
            }
            val c = path.get(1)
            if (c == '/' || c == separatorChar) {
                path = path.substring(2)
            }
        }

        if (separatorChar != '/') {
            path = path.replace(separatorChar, '/')
        }
        // trying to speed up the common case when there are no "//" or "/."
        var index = -1
        do {
            index = path.indexOf('/', index + 1)
            val next = if (index == path.length - 1) 0.toChar() else path.get(index + 1)
            if (next == '.' || next == '/') {
                break
            }
        } while (index != -1)
        if (index == -1) {
            val start = processRoot(path, NULL_APPENDABLE)
            val slashIndex = path.lastIndexOf('/')
            return if (slashIndex != -1 && slashIndex > start && slashIndex == path.length - 1)
                path.substring(0, path.length - 1)
            else
                path
        }

        val result = StringBuilder(path.length)
        val start = processRoot(path, result)
        var dots = 0
        var separator = true

        for (i in start..<path.length) {
            val c = path.get(i)
            if (c == '/') {
                if (!separator) {
                    processDots(result, dots, start)
                    dots = 0
                }
                separator = true
            } else if (c == '.') {
                if (separator || dots > 0) {
                    ++dots
                } else {
                    result.append('.')
                }
                separator = false
            } else {
                while (dots > 0) {
                    result.append('.')
                    dots--
                }
                result.append(c)
                separator = false
            }
        }

        if (dots > 0) {
            processDots(result, dots, start)
        }

        val lastChar = result.length - 1
        if (removeLastSlash && lastChar >= 0 && result.get(lastChar) == '/' && lastChar > start) {
            result.deleteCharAt(lastChar)
        }

        return result.toString()
    }

    private fun processRoot(path: String, result: Appendable): Int {
        try {
            if (IS_WINDOWS && path.length > 1 && path.get(0) == '/' && path.get(1) == '/') {
                result.append("//")

                var hostStart = 2
                while (hostStart < path.length && path.get(hostStart) == '/') hostStart++
                if (hostStart == path.length) return hostStart
                var hostEnd = path.indexOf('/', hostStart)
                if (hostEnd < 0) hostEnd = path.length
                result.append(path, hostStart, hostEnd)
                result.append('/')

                var shareStart = hostEnd
                while (shareStart < path.length && path.get(shareStart) == '/') shareStart++
                if (shareStart == path.length) return shareStart
                var shareEnd = path.indexOf('/', shareStart)
                if (shareEnd < 0) shareEnd = path.length
                result.append(path, shareStart, shareEnd)
                result.append('/')

                return shareEnd
            }

            if (!path.isEmpty() && path.get(0) == '/') {
                result.append('/')
                return 1
            }

            if (path.length > 2 && path.get(1) == ':' && path.get(2) == '/') {
                result.append(path, 0, 3)
                return 3
            }

            return 0
        } catch (e: IOException) {
            throw RuntimeException(e)
        }
    }

    private fun processDots(result: StringBuilder, dots: Int, start: Int) {
        if (dots == 2) {
            var pos = -1
            if (!endsWith(result, "/../") && !"../".contentEquals(result)) {
                pos = lastIndexOf(result, '/', start, result.length - 1)
                if (pos >= 0) {
                    ++pos // separator found, trim to next char
                } else if (start > 0) {
                    pos = start // path is absolute, trim to root ('/..' -> '/')
                } else if (result.length > 0) {
                    pos = 0 // path is relative, trim to default ('a/..' -> '')
                }
            }
            if (pos >= 0) {
                result.delete(pos, result.length)
            } else {
                result.append("../") // impossible to traverse, keep as-is
            }
        } else if (dots != 1) {
            for (i in 0..<dots) {
                result.append('.')
            }
            result.append('/')
        }
    }

    @JvmStatic
    fun pathHashCode(path: String?): Int {
        var path = path
        if (path == null || path.isEmpty()) {
            return 0
        }
        path = toCanonicalPath(path)
        return if (IS_FILE_SYSTEM_CASE_SENSITIVE) path.hashCode() else stringHashCodeInsensitive(path!!)
    }

    fun pathsEqual(path1: String?, path2: String?): Boolean {
        var path1 = path1
        var path2 = path2
        if (path1 === path2) {
            return true
        }
        if (path1 == null || path2 == null) {
            return false
        }

        path1 = toCanonicalPath(path1)
        path2 = toCanonicalPath(path2)
        if (IS_FILE_SYSTEM_CASE_SENSITIVE) {
            return path1 == path2
        } else {
            return path1.equals(path2, ignoreCase = true)
        }
    }

    private fun filesEqual(file1: File?, file2: File?): Boolean {
        // on macOS java.io.File.equals() is incorrectly case-sensitive
        return pathsEqual(
            if (file1 == null) null else file1.getPath(),
            if (file2 == null) null else file2.getPath()
        )
    }

    fun comparePaths(path1: String?, path2: String?): Int {
        return OS_AGNOSTIC_PATH_COMPARATOR.compare(path1, path2)
    }

    /**
     * converts back slashes to forward slashes
     * removes double slashes inside the path, e.g. "x/y//z" => "x/y/z"
     */
    fun normalize(path: String): String {
        var start = 0
        var separator = false
        if (IS_WINDOWS) {
            if (path.startsWith("//")) {
                start = 2
                separator = true
            } else if (path.startsWith("\\\\")) {
                return normalizeTail(0, path, false)
            }
        }

        for (i in start..<path.length) {
            val c = path.get(i)
            if (c == '/') {
                if (separator) {
                    return normalizeTail(i, path, true)
                }
                separator = true
            } else if (c == '\\') {
                return normalizeTail(i, path, separator)
            } else {
                separator = false
            }
        }

        return path
    }

    private fun normalizeTail(prefixEnd: Int, path: String, separator: Boolean): String {
        var separator = separator
        val result = StringBuilder(path.length)
        result.append(path, 0, prefixEnd)
        var start = prefixEnd
        if (start == 0 && IS_WINDOWS && (path.startsWith("//") || path.startsWith("\\\\"))) {
            start = 2
            result.append("//")
            separator = true
        }

        for (i in start..<path.length) {
            val c = path.get(i)
            if (c == '/' || c == '\\') {
                if (!separator) result.append('/')
                separator = true
            } else {
                result.append(c)
                separator = false
            }
        }

        return result.toString()
    }

    fun sanitizeFileName(name: String): String {
        var result: StringBuilder? = null

        var last = 0
        val length = name.length
        for (i in 0..<length) {
            val c = name.get(i)
            var appendReplacement = true
            if (c.code > 0 && c.code < 255) {
                if (Character.isLetterOrDigit(c) || c == '_') {
                    continue
                }
            } else {
                appendReplacement = false
            }

            if (result == null) {
                result = StringBuilder()
            }
            if (last < i) {
                result.append(name, last, i)
            }
            if (appendReplacement) {
                result.append("_")
            }
            last = i + 1
        }

        if (result == null) {
            return name
        }

        if (last < length) {
            result.append(name, last, length)
        }

        return result.toString()
    }

    fun getTempDirectory(): String {
        if (ourCanonicalTempPathCache == null) {
            ourCanonicalTempPathCache = calcCanonicalTempPath()
        }
        return ourCanonicalTempPathCache!!
    }

    private fun calcCanonicalTempPath(): String {
        val file = File(System.getProperty("java.io.tmpdir"))
        try {
            val canonical = file.getCanonicalPath()
            if (!IS_WINDOWS || !canonical.contains(" ")) {
                return canonical
            }
        } catch (_: IOException) {
        }
        return file.getAbsolutePath()
    }

    @JvmStatic
    @Throws(IOException::class)
    fun loadFile(file: File, convertLineSeparators: Boolean): String {
        return loadFile(file, null, convertLineSeparators)
    }

    /*
     * Loading content.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun loadFile(file: File, encoding: String? = null, convertLineSeparators: Boolean = false): String {
        val s = String(loadFileText(file, encoding))
        return if (convertLineSeparators) StringUtilsKt.convertLineSeparators(s) else s
    }

    @JvmStatic
    @Throws(IOException::class)
    fun loadFile(file: File, encoding: Charset): String {
        return String(loadFileText(file, encoding))
    }

    @Throws(IOException::class)
    private fun loadFileText(file: File, encoding: String?): CharArray {
        val stream: InputStream = FileInputStream(file)
        val reader = if (encoding == null)
            InputStreamReader(stream, Charset.defaultCharset())
        else
            InputStreamReader(stream, encoding)
        return reader.use { reader ->
            loadText(reader, file.length().toInt())
        }
    }

    @Throws(IOException::class)
    private fun loadFileText(file: File, encoding: Charset): CharArray {
        InputStreamReader(FileInputStream(file), encoding).use { reader ->
            return loadText(reader, file.length().toInt())
        }
    }

    @Throws(IOException::class)
    private fun loadText(reader: Reader, length: Int): CharArray {
        val chars = CharArray(length)
        var count = 0
        while (count < chars.size) {
            val n = reader.read(chars, count, chars.size - count)
            if (n <= 0) break
            count += n
        }
        if (count == chars.size) {
            return chars
        } else {
            return chars.copyOf(count)
        }
    }

    @Throws(IOException::class)
    fun loadFileBytes(file: File): ByteArray {
        val bytes: ByteArray
        FileInputStream(file).use { stream ->
            val len = file.length()
            if (isTooLarge(len)) {
                throw IOException("Attempt to load '" + file + "' in memory buffer, file length is " + len + " bytes.")
            }
            bytes = loadBytes(stream, len.toInt())
        }
        return bytes
    }

    private fun isTooLarge(len: Long): Boolean {
        return len > LARGE_FOR_CONTENT_LOADING
    }

    @Throws(IOException::class)
    private fun loadBytes(stream: InputStream, length: Int): ByteArray {
        if (length == 0) {
            return ByteArray(0)
        }
        val bytes = ByteArray(length)
        var count = 0
        while (count < length) {
            val n = stream.read(bytes, count, length - count)
            if (n <= 0) break
            count += n
        }
        return bytes
    }

    private val userFileSizeLimit: Int
        get() = parseKilobyteProperty("idea.max.intellisense.filesize", DEFAULT_INTELLISENSE_LIMIT)

    private val userContentLoadLimit: Int
        get() = parseKilobyteProperty("idea.max.content.load.filesize", 20 * MEGABYTE)

    private fun parseKilobyteProperty(key: String, defaultValue: Int): Int {
        try {
            val i = System.getProperty(key, (defaultValue / KILOBYTE).toString()).toInt().toLong()
            if (i < 0) return MAX_VALUE
            return min(i * KILOBYTE, Int.MAX_VALUE.toLong()).toInt()
        } catch (_: NumberFormatException) {
            return defaultValue
        }
    }

    /*
     * Writing content.
     */
    @JvmStatic
    @Throws(IOException::class)
    fun writeToFile(file: File, text: String) {
        writeToFile(file, text.toByteArray(StandardCharsets.UTF_8))
    }

    @Throws(IOException::class)
    fun writeToFile(file: File, content: ByteArray) {
        createParentDirs(file)

        FileOutputStream(file).use { stream ->
            stream.write(content)
        }
    }

    private fun createParentDirs(file: File) {
        val parentPath = file.getParentFile()
        if (parentPath != null) {
            createDirectory(parentPath)
        }
    }

    fun createDirectory(path: File): Boolean {
        return path.isDirectory() || path.mkdirs()
    }

    /*
     * Deleting.
     */
    @JvmStatic
    fun delete(file: File): Boolean {
        try {
            deleteRecursively(file.toPath())
            return true
        } catch (_: IOException) {
            return false
        } catch (e: Exception) {
            LOG.log(Level.INFO, "Failed to delete " + file, e)
            return false
        }
    }

    @Throws(IOException::class)
    private fun deleteRecursively(path: Path) {
        if (!Files.exists(path, NOFOLLOW_LINKS)) {
            return
        }

        try {
            Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
                @Throws(IOException::class)
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (IS_WINDOWS && attrs.isOther()) {
                        // probably an NTFS reparse point
                        doDelete(dir)
                        return SKIP_SUBTREE
                    } else {
                        return CONTINUE
                    }
                }

                @Throws(IOException::class)
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    doDelete(file)
                    return CONTINUE
                }

                @Throws(IOException::class)
                override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                    try {
                        doDelete(dir)
                        return CONTINUE
                    } catch (e: IOException) {
                        if (exc != null) {
                            exc.addSuppressed(e)
                            throw exc
                        } else {
                            throw e
                        }
                    }
                }

                @Throws(IOException::class)
                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                    if (IS_WINDOWS && exc is NoSuchFileException) {
                        // could be an aimless junction
                        doDelete(file)
                        return CONTINUE
                    } else {
                        throw exc
                    }
                }
            })
        } catch (_: NoSuchFileException) {
        }
    }

    @Throws(IOException::class)
    private fun doDelete(path: Path) {
        //Issues with file removal usually happen on Windows, *nix-type OSes usually don't need >1 attempt:
        val attemptsCount = if (IS_WINDOWS) MAX_FILE_IO_ATTEMPTS else 1
        var previousException: IOException? = null
        for (attemptsLeft in attemptsCount - 1 downTo 0) {
            try {
                Files.deleteIfExists(path)
                return
            } catch (e: IOException) {
                if (previousException != null && previousException.javaClass != e.javaClass) {
                    //throttle suppressed exceptions by .getClass(): exceptions of the same class usually carries no additional info
                    e.addSuppressed(previousException)
                }
                previousException = e

                if (attemptsLeft == 0) { // ==last attempt
                    if (e is DirectoryNotEmptyException) {
                        //add the directory content to the exception:
                        val replacingEx = directoryNotEmptyExceptionWithMoreDiagnostic(path)
                        replacingEx.addSuppressed(e)
                        throw replacingEx
                    }
                    throw e
                }

                //OS is Windows below:
                if (e is AccessDeniedException) {
                    // a file could be read-only, then fallback to legacy java.io API helps
                    try {
                        // Dos readonly Attribute isn't cleared since JDK 25
                        Files.setAttribute(path, "dos:readonly", false)
                        val file = path.toFile()
                        if (file.delete() || !file.exists()) {
                            return  // success!
                        }
                    } catch (t: Throwable) {
                        e.addSuppressed(t)
                    }

                    if (TRY_GC_IF_FILE_DELETE_FAILS && attemptsLeft == attemptsCount / 2) {
                        //Non-closed stream/channel, or not-yet-unmapped memory-mapped buffer could be a reason for
                        // AccessDeniedException on an attempt to delete file on Windows.
                        // => kick in GC/finalizers to collect that is not yet collected.
                        //
                        // Those are quite heavy, system-wide operations, which is why we fall back to them only after
                        // several attempts to delete the file already failed. But we don't do it at the _last_ attempt
                        // either, because GC/finalizers tasks could run async/background and may need some time to
                        // finish.

                        System.gc()
                        System.runFinalization()
                    }
                }
            }

            try {
                Thread.sleep(10)
            } catch (_: InterruptedException) {
            }
        }
    }

    @Throws(IOException::class)
    private fun directoryNotEmptyExceptionWithMoreDiagnostic(path: Path): DirectoryNotEmptyException {
        Files.newDirectoryStream(path).use { children ->
            val sb = StringBuilder()
            for (child in children) {
                sb.append(child.getFileName()).append(", ")
            }
            return DirectoryNotEmptyException(path.toAbsolutePath().toString() + " (children: " + sb + ")")
        }
    }

    /*
     * Temporary files and directories.
     */
    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun createTempDirectory(prefix: String, suffix: String?, deleteOnExit: Boolean = true): File {
        val dir = File(getTempDirectory())
        return createTempDirectory(dir, prefix, suffix, deleteOnExit)
    }

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun createTempDirectory(
        dir: File,
        prefix: String, suffix: String?,
        deleteOnExit: Boolean = true
    ): File {
        val file = doCreateTempFile(dir, prefix, suffix, true)
        if (deleteOnExit) {
            // default deleteOnExit does not remove dirs if they are not empty
            FilesToDeleteHolder.ourFilesToDelete.add(file.getPath())
        }
        if (!file.isDirectory()) {
            throw IOException("Cannot create a directory: " + file)
        }
        return file
    }

    @Throws(IOException::class)
    fun createTempFile(prefix: String, suffix: String?): File {
        val dir = File(getTempDirectory())
        return doCreateTempFile(dir, prefix, suffix, false)
    }

    @Throws(IOException::class)
    private fun doCreateTempFile(dir: File, prefix: String, suffix: String?, isDirectory: Boolean): File {
        var prefix = prefix
        var suffix = suffix
        dir.mkdirs()

        if (prefix.length < 3) {
            prefix = (prefix + "___").substring(0, 3)
        }
        if (suffix == null) {
            suffix = ""
        }
        // normalize and use only the file name from the prefix
        prefix = File(prefix).getName()

        var attempts = 0
        var i = 0
        var maxFileNumber = 10
        var exception: IOException? = null
        while (true) {
            var f: File? = null
            try {
                f = calcName(dir, prefix, suffix, i)

                val success = if (isDirectory) f.mkdir() else f.createNewFile()
                if (success) {
                    return normalizeFile(f)
                }
            } catch (e: IOException) { // Win32 createFileExclusively access denied
                exception = e
            }
            attempts++
            val MAX_ATTEMPTS = 100
            if (attempts > maxFileNumber / 2 || attempts > MAX_ATTEMPTS) {
                val children = dir.list()
                val size = if (children == null) 0 else children.size
                maxFileNumber = max(10, size * 10) // if too many files are in tmp dir, we need a bigger random range than a meager 10
                if (attempts > MAX_ATTEMPTS) {
                    throw if (exception != null) exception else IOException(
                        "Unable to create a temporary file " + f + "\nDirectory '" + dir +
                                "' list (" + size + " children): " + children.contentToString()
                    )
                }
            }

            // For some reason, the file1 can't be created (previous file1 was deleted but got locked by antivirus?). Try file2.
            i++
            if (i > 2) {
                // generate random suffix if too many failures
                i = 2 + RANDOM.nextInt(maxFileNumber)
            }
        }
    }

    @Throws(IOException::class)
    private fun calcName(dir: File, prefix: String, suffix: String, i: Int): File {
        var prefix = prefix
        prefix = if (i == 0) prefix else prefix + i
        if (prefix.endsWith(".") && suffix.startsWith(".")) {
            prefix = prefix.substring(0, prefix.length - 1)
        }
        val name = prefix + suffix
        val f = File(dir, name)
        if (name != f.getName()) {
            throw IOException("A generated name is malformed: '" + name + "' (" + f + ")")
        }
        return f
    }

    @Throws(IOException::class)
    private fun normalizeFile(temp: File): File {
        val canonical = temp.getCanonicalFile()
        return if (IS_WINDOWS && canonical.getAbsolutePath().contains(" ")) temp.getAbsoluteFile() else canonical
    }

    /*
     * Copying.
     */
    @JvmStatic
    @Throws(IOException::class)
    fun copy(inputStream: InputStream, outputStream: OutputStream) {
        if (USE_FILE_CHANNELS && inputStream is FileInputStream && outputStream is FileOutputStream) {
            inputStream.getChannel().use { fromChannel ->
                outputStream.getChannel().use { toChannel ->
                    fromChannel.transferTo(0, MAX_VALUE, toChannel)
                }
            }
        } else {
            val buffer = ByteArray(8192)
            while (true) {
                val read = inputStream.read(buffer)
                if (read < 0) break
                outputStream.write(buffer, 0, read)
            }
        }
    }

    @Throws(IOException::class)
    fun copy(fromFile: File, toFile: File) {
        performCopy(fromFile, toFile, true)
    }

    @Throws(IOException::class)
    fun copyContent(fromFile: File, toFile: File) {
        performCopy(fromFile, toFile, false)
    }

    @Throws(IOException::class)
    private fun performCopy(_fromFile: File, _toFile: File, syncTimestamp: Boolean) {
        if (filesEqual(_fromFile, _toFile)) return

        val fromFile = _fromFile.toPath()
        val toFile = _toFile.toPath()
        try {
            Files.newInputStream(fromFile).use { `in` ->
                openOutputStream(toFile).use { out ->
                    copy(`in`, out)
                }
            }
        } catch (e: IOException) {
            throw IOException(String.format("Couldn't copy [%s] to [%s]", fromFile, toFile), e)
        }

        if (syncTimestamp) {
            try {
                val timeStamp = Files.getLastModifiedTime(fromFile)
                Files.setLastModifiedTime(toFile, timeStamp)
            } catch (_: IOException) {
                LOG.warning("Unable to set timestamp of '" + toFile + "'")
            }
        }

        if (IS_UNIX) {
            val exec: MutableSet<PosixFilePermission?> = EnumSet.of<PosixFilePermission?>(
                PosixFilePermission.OWNER_EXECUTE,
                PosixFilePermission.GROUP_EXECUTE,
                PosixFilePermission.OTHERS_EXECUTE
            )
            try {
                val fromSet = Files.getPosixFilePermissions(fromFile)
                var fromIsExecutable = false
                for (permission in exec) {
                    if (fromSet.contains(permission)) {
                        fromIsExecutable = true
                        break
                    }
                }
                if (fromIsExecutable) {
                    val toSet = Files.getPosixFilePermissions(toFile)
                    for (permission in exec) {
                        if (fromSet.contains(permission)) toSet.add(permission) else toSet.remove(permission)
                    }
                    Files.setPosixFilePermissions(toFile, toSet)
                }
            } catch (_: IOException) {
                LOG.warning("Unable to set permissions of '" + toFile + "'")
            }
        }
    }

    @Throws(IOException::class)
    private fun openOutputStream(file: Path): OutputStream {
        try {
            return Files.newOutputStream(file)
        } catch (e: NoSuchFileException) {
            val parentDir = file.getParent()
            if (parentDir == null) {
                throw IOException("Parent file is null for " + file, e)
            }
            Files.createDirectories(parentDir)
            return Files.newOutputStream(file)
        }
    }

    @Throws(IOException::class)
    fun copyDir(fromDir: File, toDir: File) {
        copyDir(fromDir, toDir, null)
    }

    @Throws(IOException::class)
    private fun copyDir(fromDir: File, toDir: File, filter: FileFilter?) {
        ensureExists(toDir)
        if (isAncestor(fromDir, toDir, true)) {
            throw IOException(fromDir.getAbsolutePath() + " is ancestor of " + toDir + ". Can't copy to itself.")
        }
        val files = fromDir.listFiles()
        if (files == null) throw IOException("Directory is invalid " + fromDir.getPath())
        if (!fromDir.canRead()) throw IOException("Directory is not readable " + fromDir.getPath())
        for (file in files) {
            if (filter != null && !filter.accept(file)) {
                continue
            }
            if (file!!.isDirectory()) {
                copyDir(file, File(toDir, file.getName()), filter)
            } else {
                copy(file, File(toDir, file.getName()))
            }
        }
    }

    @Throws(IOException::class)
    fun ensureExists(dir: File) {
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Cannot create directory " + dir.getPath())
        }
    }

    @Throws(IOException::class)
    fun rename(source: File, target: File) {
        if (source.renameTo(target)) return
        if (!source.exists()) return

        copy(source, target)
        delete(source)
    }

    /*
     * Ancestry and relative paths.
     */
    /**
     * Check if the `ancestor` is an ancestor of `file`.
     *
     * @param ancestor supposed ancestor.
     * @param file     supposed descendant.
     * @param strict   if `false` then this method returns `true` if `ancestor` equals to `file`.
     * @return `true` if `ancestor` is parent of `file`; `false` otherwise.
     */
    @JvmStatic
    fun isAncestor(ancestor: File, file: File, strict: Boolean): Boolean {
        val ancestorPath = toCanonicalPath(ancestor.getPath())
        val filePath = toCanonicalPath(file.getPath())
        return startsWith(filePath!!, ancestorPath!!, strict) != NO
    }

    private fun startsWith(path: String, prefix: String, strict: Boolean): ThreeState {
        val pathLength = path.length
        val prefixLength = prefix.length
        if (prefixLength == 0) return if (pathLength == 0) YES else UNSURE
        if (prefixLength > pathLength) return NO
        if (!path.regionMatches(0, prefix, 0, prefixLength, ignoreCase = !IS_FILE_SYSTEM_CASE_SENSITIVE)) return NO
        if (pathLength == prefixLength) {
            return if (strict) NO else YES
        }
        val lastPrefixChar = prefix.get(prefixLength - 1)
        var slashOrSeparatorIdx = prefixLength
        if (lastPrefixChar == '/' || lastPrefixChar == File.separatorChar) {
            slashOrSeparatorIdx = prefixLength - 1
        }
        val next = path.get(slashOrSeparatorIdx)
        if (next == '/' || next == File.separatorChar) {
            if (slashOrSeparatorIdx == pathLength - 1) return YES
            var idxNext = path.indexOf(next, slashOrSeparatorIdx + 1)
            idxNext = if (idxNext == -1) path.indexOf(if (next == '/') '\\' else '/', slashOrSeparatorIdx + 1) else idxNext
            return if (idxNext == -1) YES else UNSURE
        } else {
            return NO
        }
    }

    /**
     *
     * Gets the relative path from the `base` to the `file` regardless existence or the type of the `base`.
     *
     *
     * NOTE: if a file (not a directory) is passed as the `base`, the result cannot be used as a relative path
     * from the `base` parent directory to the `file`.
     *
     * @return the relative path from the `base` to the `file`, or `null`
     */
    @JvmStatic
    fun getRelativePath(base: File?, file: File?): String? {
        if (base == null || file == null) return null

        if (base == file) return "."

        val filePath = file.getAbsolutePath()
        var basePath = base.getAbsolutePath()
        basePath = ensureEndsWithSeparator(basePath)

        if (if (IS_FILE_SYSTEM_CASE_SENSITIVE)
                (basePath == ensureEndsWithSeparator(filePath))
            else
                basePath.equals(
                    ensureEndsWithSeparator(
                        filePath
                    ), ignoreCase = true
                )
        ) {
            return "."
        }

        var len = 0
        var lastSeparatorIndex = 0 // need this for cases like this: base="/temp/abc/base" and file="/temp/ab"
        val strategy: CharComparingStrategy = if (IS_FILE_SYSTEM_CASE_SENSITIVE) IDENTITY else CASE_INSENSITIVE
        while (len < filePath.length && len < basePath.length && strategy.charsEqual(filePath.get(len), basePath.get(len))) {
            if (basePath.get(len) == File.separatorChar) {
                lastSeparatorIndex = len
            }
            len++
        }

        if (len == 0) return null

        val relativePath = StringBuilder()
        for (i in len..<basePath.length) {
            if (basePath.get(i) == File.separatorChar) {
                relativePath.append("..")
                relativePath.append(File.separatorChar)
            }
        }
        relativePath.append(filePath.substring(lastSeparatorIndex + 1))

        return relativePath.toString()
    }

    private fun ensureEndsWithSeparator(s: String): String {
        if (!s.isEmpty() && s.get(s.length - 1) == File.separatorChar) {
            return s
        }
        return s + File.separatorChar
    }

    /*
     * Traversal.
     */
    @JvmStatic
    fun processFilesRecursively(root: File, processor: Predicate<in File>): Boolean {
        val queue = ArrayDeque<File>()
        queue.add(root)
        while (!queue.isEmpty()) {
            val file = queue.pollFirst()
            if (!processor.test(file)) return false

            val children = file.listFiles()
            if (children != null) {
                for (child in children) {
                    if (child != null) queue.add(child)
                }
            }
        }
        return true
    }

    fun visitFiles(root: File, processor: Predicate<in File>): Boolean {
        if (!processor.test(root)) {
            return false
        }

        val children = root.listFiles()
        if (children != null) {
            for (child in children) {
                if (!visitFiles(child!!, processor)) {
                    return false
                }
            }
        }

        return true
    }

    fun findFilesByMask(pattern: Pattern, dir: File): List<File> {
        val found = mutableListOf<File>()
        val files = dir.listFiles()
        if (files != null) {
            for (file in files) {
                if (file!!.isDirectory()) {
                    found.addAll(findFilesByMask(pattern, file))
                } else if (pattern.matcher(file.getName()).matches()) {
                    found.add(file)
                }
            }
        }
        return found
    }

    private object FilesToDeleteHolder {
        val ourFilesToDelete = createFilesToDelete()

        fun createFilesToDelete(): Queue<String> {
            val queue = ConcurrentLinkedQueue<String>()
            Runtime.getRuntime().addShutdownHook(object : Thread("FileUtilKt deleteOnExit") {
                override fun run() {
                    while (queue.isNotEmpty()) {
                        val name = queue.poll() ?: break
                        delete(File(name))
                    }
                }
            })
            return queue
        }
    }

    private enum class ThreeState {
        YES, UNSURE, NO
    }

    private fun interface CharComparingStrategy {
        fun charsEqual(ch1: Char, ch2: Char): Boolean

        companion object {
            val IDENTITY: CharComparingStrategy = CharComparingStrategy { ch1: Char, ch2: Char -> ch1 == ch2 }
            val CASE_INSENSITIVE: CharComparingStrategy = CharComparingStrategy { ch1: Char, ch2: Char -> charsEqualIgnoreCase(ch1, ch2) }
        }
    }
}
