/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.utils;

import org.jetbrains.annotations.NonNls;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.FileFilter;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.channels.FileChannel;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import static java.lang.System.getProperty;
import static java.nio.file.attribute.PosixFilePermission.GROUP_EXECUTE;
import static java.nio.file.attribute.PosixFilePermission.OTHERS_EXECUTE;
import static java.nio.file.attribute.PosixFilePermission.OWNER_EXECUTE;

/**
 * A copy of the subset of {@code com.intellij.openapi.util.io.FileUtil}/{@code FileUtilRt} used by the compiler.
 */
public final class FileUtilKt {
    private static final Logger LOG = Logger.getLogger(FileUtilKt.class.getName());

    private static final String OS_NAME = getProperty("os.name").toLowerCase(Locale.ENGLISH);
    private static final boolean IS_WINDOWS = OS_NAME.startsWith("windows");
    private static final boolean IS_MAC = OS_NAME.startsWith("mac");
    private static final boolean IS_UNIX = !IS_WINDOWS;
    private static final boolean IS_FILE_SYSTEM_CASE_SENSITIVE =
            IS_UNIX && !IS_MAC || "true".equalsIgnoreCase(getProperty("idea.case.sensitive.fs"));

    private static final int KILOBYTE = 1024;
    private static final int DEFAULT_INTELLISENSE_LIMIT = 2500 * KILOBYTE;

    public static final int MEGABYTE = KILOBYTE * KILOBYTE;

    /**
     * File size that is 'big enough' to load.
     * Used to either skip the file content loading completely, if larger -- or at least to switch from simple
     * one-chunk loading to more memory-efficient incremental loading
     */
    public static final int LARGE_FOR_CONTENT_LOADING = Math.max(20 * MEGABYTE, Math.max(getUserFileSizeLimit(), getUserContentLoadLimit()));

    private static final int MAX_FILE_IO_ATTEMPTS = 10;
    private static final boolean TRY_GC_IF_FILE_DELETE_FAILS = "true".equals(getProperty("idea.fs.try-gc-if-file-delete-fails", "true"));
    private static final boolean USE_FILE_CHANNELS = "true".equalsIgnoreCase(getProperty("idea.fs.useChannels"));

    private static String ourCanonicalTempPathCache;

    private static final Random RANDOM = new Random();

    private static final Appendable NULL_APPENDABLE = new Appendable() {
        @Override
        public Appendable append(CharSequence csq) {
            return this;
        }

        @Override
        public Appendable append(CharSequence csq, int start, int end) {
            return this;
        }

        @Override
        public Appendable append(char c) {
            return this;
        }
    };

    /**
     * Comparing paths by elements and without taking separators into account.
     * The key difference from {@link String#compareTo} is that "a/b" is less than "a.b":
     * instead of character-to-character matching, the paths are compared as ["a", "b"] vs. ["a.b"].
     */
    private static final Comparator<String> OS_AGNOSTIC_PATH_COMPARATOR = (@Nullable String path1, @Nullable String path2) -> {
        if (path1 == path2) return 0;
        if (path1 == null) return -1;
        if (path2 == null) return 1;

        int length1 = path1.length();
        int length2 = path2.length();
        boolean ignoreCase = !IS_FILE_SYSTEM_CASE_SENSITIVE;

        for (int pos = 0; pos < length1 && pos < length2; pos++) {
            char ch1 = path1.charAt(pos);
            char ch2 = path2.charAt(pos);
            if (ch1 == ch2) continue;
            if (ch1 == '/') {
                if (ch2 == '\\') continue;
                return -1;
            }
            else if (ch1 == '\\') {
                if (ch2 == '/') continue;
                return -1;
            }
            else if (ch2 == '/' || ch2 == '\\') {
                return 1;
            }
            int diff = compare(ch1, ch2, ignoreCase);
            if (diff != 0) {
                return diff;
            }
        }
        return Integer.compare(length1, length2);
    };

    private FileUtilKt() {
    }

    /*
     * Character and string helpers (inlined from StringUtilRt/Strings to keep this class IntelliJ-free).
     */

    private static char toUpperCase(char ch) {
        if (ch <= 0x7F) {
            if (ch >= 'a' && ch <= 'z') {
                //in ASCII lower and upper case letters differ by a single bit:
                return (char) (ch & 0b1101_1111);
            }
            return ch;
        }
        return Character.toUpperCase(ch);
    }

    private static char toLowerCase(char ch) {
        if (ch <= 0x7F) {
            if (ch >= 'A' && ch <= 'Z') {
                //in ASCII lower and upper case letters differ by a single bit:
                return (char) (ch | 0b0010_0000);
            }
            return ch;
        }
        return Character.toLowerCase(ch);
    }

    private static boolean charsEqualIgnoreCase(char a, char b) {
        return a == b || toUpperCase(a) == toUpperCase(b) || toLowerCase(a) == toLowerCase(b);
    }

    private static int compare(char c1, char c2, boolean ignoreCase) {
        // duplicating String.equalsIgnoreCase logic
        int d = c1 - c2;
        if (d == 0 || !ignoreCase) {
            return d;
        }
        // If characters don't match but case may be ignored,
        // try converting both characters to uppercase.
        // If the results match, then the comparison scan should
        // continue.
        char u1 = toUpperCase(c1);
        char u2 = toUpperCase(c2);
        d = u1 - u2;
        if (d != 0) {
            // Unfortunately, conversion to uppercase does not work properly
            // for the Georgian alphabet, which has strange rules about case
            // conversion.  So we need to make one last check before
            // exiting.
            d = toLowerCase(u1) - toLowerCase(u2);
        }
        return d;
    }

    private static int lastIndexOf(@NotNull CharSequence s, char c, int start, int end) {
        start = Math.max(start, 0);
        for (int i = Math.min(end, s.length()) - 1; i >= start; i--) {
            if (s.charAt(i) == c) return i;
        }
        return -1;
    }

    private static boolean endsWithChar(@Nullable CharSequence s, char suffix) {
        return s != null && s.length() != 0 && s.charAt(s.length() - 1) == suffix;
    }

    private static boolean endsWith(@NotNull CharSequence text, @NotNull CharSequence suffix) {
        int l1 = text.length();
        int l2 = suffix.length();
        if (l1 < l2) return false;

        for (int i = l1 - 1; i >= l1 - l2; i--) {
            if (text.charAt(i) != suffix.charAt(i + l2 - l1)) return false;
        }
        return true;
    }

    private static int stringHashCodeInsensitive(@NotNull CharSequence chars) {
        int h = 0;
        for (int off = 0; off < chars.length(); off++) {
            h = 31 * h + toLowerCase(chars.charAt(off));
        }
        return h;
    }

    /*
     * Path and name utilities.
     */

    public static @NotNull @NonNls String toSystemIndependentName(@NotNull String path) {
        return path.replace('\\', '/');
    }

    public static @NotNull String toSystemDependentName(@NotNull String path) {
        return toSystemDependentName(path, File.separatorChar);
    }

    private static @NotNull String toSystemDependentName(@NotNull String path, char separatorChar) {
        return path.replace('/', separatorChar).replace('\\', separatorChar);
    }

    public static @NotNull String getNameWithoutExtension(@NotNull String name) {
        return getNameWithoutExtension((CharSequence) name).toString();
    }

    private static @NotNull CharSequence getNameWithoutExtension(@NotNull CharSequence name) {
        int i = lastIndexOf(name, '.', 0, name.length());
        return i < 0 ? name : name.subSequence(0, i);
    }

    public static @NotNull String getExtension(@NotNull String fileName) {
        int index = fileName.lastIndexOf('.');
        if (index < 0) return "";
        return fileName.substring(index + 1);
    }

    public static boolean extensionEquals(@NotNull @NonNls String filePath, @NotNull @NonNls String extension) {
        int extLen = extension.length();
        if (extLen == 0) {
            int lastSlash = Math.max(filePath.lastIndexOf('/'), filePath.lastIndexOf('\\'));
            return filePath.indexOf('.', lastSlash + 1) == -1;
        }
        int extStart = filePath.length() - extLen;
        return extStart >= 1 && filePath.charAt(extStart - 1) == '.'
               && filePath.regionMatches(!IS_FILE_SYSTEM_CASE_SENSITIVE, extStart, extension, 0, extLen);
    }

    /**
     * Converts given path to canonical representation by eliminating '.'s, traversing '..'s, and omitting duplicate separators.
     * Please note that this method is symlink-unfriendly (i.e. result of "/path/to/link/../next" most probably will differ from
     * what {@link File#getCanonicalPath()} will return), so if the path may contain symlinks,
     * consider using {@link File#getCanonicalPath()} instead.
     */
    public static String toCanonicalPath(@Nullable String path) {
        return toCanonicalPath(path, File.separatorChar, true);
    }

    private static String toCanonicalPath(@Nullable String path, char separatorChar, boolean removeLastSlash) {
        if (path == null || path.isEmpty()) {
            return path;
        }
        if (path.charAt(0) == '.') {
            if (path.length() == 1) {
                return "";
            }
            char c = path.charAt(1);
            if (c == '/' || c == separatorChar) {
                path = path.substring(2);
            }
        }

        if (separatorChar != '/') {
            path = path.replace(separatorChar, '/');
        }
        // trying to speed up the common case when there are no "//" or "/."
        int index = -1;
        do {
            index = path.indexOf('/', index + 1);
            char next = index == path.length() - 1 ? 0 : path.charAt(index + 1);
            if (next == '.' || next == '/') {
                break;
            }
        }
        while (index != -1);
        if (index == -1) {
            if (removeLastSlash) {
                int start = processRoot(path, NULL_APPENDABLE);
                int slashIndex = path.lastIndexOf('/');
                return slashIndex != -1 && slashIndex > start && slashIndex == path.length() - 1
                       ? path.substring(0, path.length() - 1) : path;
            }
            return path;
        }

        StringBuilder result = new StringBuilder(path.length());
        int start = processRoot(path, result);
        int dots = 0;
        boolean separator = true;

        for (int i = start; i < path.length(); ++i) {
            char c = path.charAt(i);
            if (c == '/') {
                if (!separator) {
                    processDots(result, dots, start);
                    dots = 0;
                }
                separator = true;
            }
            else if (c == '.') {
                if (separator || dots > 0) {
                    ++dots;
                }
                else {
                    result.append('.');
                }
                separator = false;
            }
            else {
                while (dots > 0) {
                    result.append('.');
                    dots--;
                }
                result.append(c);
                separator = false;
            }
        }

        if (dots > 0) {
            processDots(result, dots, start);
        }

        int lastChar = result.length() - 1;
        if (removeLastSlash && lastChar >= 0 && result.charAt(lastChar) == '/' && lastChar > start) {
            result.deleteCharAt(lastChar);
        }

        return result.toString();
    }

    @SuppressWarnings("DuplicatedCode")
    private static int processRoot(@NotNull String path, @NotNull Appendable result) {
        try {
            if (IS_WINDOWS && path.length() > 1 && path.charAt(0) == '/' && path.charAt(1) == '/') {
                result.append("//");

                int hostStart = 2;
                while (hostStart < path.length() && path.charAt(hostStart) == '/') hostStart++;
                if (hostStart == path.length()) return hostStart;
                int hostEnd = path.indexOf('/', hostStart);
                if (hostEnd < 0) hostEnd = path.length();
                result.append(path, hostStart, hostEnd);
                result.append('/');

                int shareStart = hostEnd;
                while (shareStart < path.length() && path.charAt(shareStart) == '/') shareStart++;
                if (shareStart == path.length()) return shareStart;
                int shareEnd = path.indexOf('/', shareStart);
                if (shareEnd < 0) shareEnd = path.length();
                result.append(path, shareStart, shareEnd);
                result.append('/');

                return shareEnd;
            }

            if (!path.isEmpty() && path.charAt(0) == '/') {
                result.append('/');
                return 1;
            }

            if (path.length() > 2 && path.charAt(1) == ':' && path.charAt(2) == '/') {
                result.append(path, 0, 3);
                return 3;
            }

            return 0;
        }
        catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static void processDots(@NotNull StringBuilder result, int dots, int start) {
        if (dots == 2) {
            int pos = -1;
            if (!endsWith(result, "/../") && !"../".contentEquals(result)) {
                pos = lastIndexOf(result, '/', start, result.length() - 1);
                if (pos >= 0) {
                    ++pos;  // separator found, trim to next char
                }
                else if (start > 0) {
                    pos = start;  // path is absolute, trim to root ('/..' -> '/')
                }
                else if (result.length() > 0) {
                    pos = 0;  // path is relative, trim to default ('a/..' -> '')
                }
            }
            if (pos >= 0) {
                result.delete(pos, result.length());
            }
            else {
                result.append("../");  // impossible to traverse, keep as-is
            }
        }
        else if (dots != 1) {
            for (int i = 0; i < dots; i++) {
                result.append('.');
            }
            result.append('/');
        }
    }

    public static int pathHashCode(@Nullable String path) {
        if (path == null || path.isEmpty()) {
            return 0;
        }
        path = toCanonicalPath(path, File.separatorChar, true);
        return IS_FILE_SYSTEM_CASE_SENSITIVE ? path.hashCode() : stringHashCodeInsensitive(path);
    }

    public static boolean pathsEqual(@Nullable String path1, @Nullable String path2) {
        //noinspection StringEquality
        if (path1 == path2) {
            return true;
        }
        if (path1 == null || path2 == null) {
            return false;
        }

        path1 = toCanonicalPath(path1, File.separatorChar, true);
        path2 = toCanonicalPath(path2, File.separatorChar, true);
        if (IS_FILE_SYSTEM_CASE_SENSITIVE) {
            return path1.equals(path2);
        }
        else {
            return path1.equalsIgnoreCase(path2);
        }
    }

    private static boolean filesEqual(@Nullable File file1, @Nullable File file2) {
        // on macOS java.io.File.equals() is incorrectly case-sensitive
        return pathsEqual(file1 == null ? null : file1.getPath(),
                          file2 == null ? null : file2.getPath());
    }

    public static int comparePaths(@Nullable String path1, @Nullable String path2) {
        return OS_AGNOSTIC_PATH_COMPARATOR.compare(path1, path2);
    }

    /**
     * converts back slashes to forward slashes
     * removes double slashes inside the path, e.g. "x/y//z" => "x/y/z"
     */
    public static @NotNull String normalize(@NotNull String path) {
        int start = 0;
        boolean separator = false;
        if (IS_WINDOWS) {
            if (path.startsWith("//")) {
                start = 2;
                separator = true;
            }
            else if (path.startsWith("\\\\")) {
                return normalizeTail(0, path, false);
            }
        }

        for (int i = start; i < path.length(); ++i) {
            char c = path.charAt(i);
            if (c == '/') {
                if (separator) {
                    return normalizeTail(i, path, true);
                }
                separator = true;
            }
            else if (c == '\\') {
                return normalizeTail(i, path, separator);
            }
            else {
                separator = false;
            }
        }

        return path;
    }

    private static @NotNull String normalizeTail(int prefixEnd, @NotNull String path, boolean separator) {
        StringBuilder result = new StringBuilder(path.length());
        result.append(path, 0, prefixEnd);
        int start = prefixEnd;
        if (start == 0 && IS_WINDOWS && (path.startsWith("//") || path.startsWith("\\\\"))) {
            start = 2;
            result.append("//");
            separator = true;
        }

        for (int i = start; i < path.length(); ++i) {
            char c = path.charAt(i);
            if (c == '/' || c == '\\') {
                if (!separator) result.append('/');
                separator = true;
            }
            else {
                result.append(c);
                separator = false;
            }
        }

        return result.toString();
    }

    public static @NotNull String sanitizeFileName(@NotNull String name) {
        return sanitizeFileName(name, true);
    }

    private static @NotNull String sanitizeFileName(@NotNull String name, boolean strict) {
        return sanitizeFileName(name, strict, "_");
    }

    private static @NotNull String sanitizeFileName(@NotNull String name, boolean strict, @NotNull String replacement) {
        StringBuilder result = null;

        int last = 0;
        int length = name.length();
        for (int i = 0; i < length; i++) {
            char c = name.charAt(i);
            boolean appendReplacement = true;
            if (c > 0 && c < 255) {
                if (strict
                    ? Character.isLetterOrDigit(c) || c == '_'
                    : Character.isJavaIdentifierPart(c) || c == ' ' || c == '@' || c == '-') {
                    continue;
                }
            }
            else {
                appendReplacement = false;
            }

            if (result == null) {
                result = new StringBuilder();
            }
            if (last < i) {
                result.append(name, last, i);
            }
            if (appendReplacement) {
                result.append(replacement);
            }
            last = i + 1;
        }

        if (result == null) {
            return name;
        }

        if (last < length) {
            result.append(name, last, length);
        }

        return result.toString();
    }

    public static @NotNull String getTempDirectory() {
        if (ourCanonicalTempPathCache == null) {
            ourCanonicalTempPathCache = calcCanonicalTempPath();
        }
        return ourCanonicalTempPathCache;
    }

    private static @NotNull String calcCanonicalTempPath() {
        File file = new File(getProperty("java.io.tmpdir"));
        try {
            String canonical = file.getCanonicalPath();
            if (!IS_WINDOWS || !canonical.contains(" ")) {
                return canonical;
            }
        }
        catch (IOException ignore) {
        }
        return file.getAbsolutePath();
    }

    /*
     * Loading content.
     */

    public static @NotNull String loadFile(@NotNull File file) throws IOException {
        return loadFile(file, null, false);
    }

    public static @NotNull String loadFile(@NotNull File file, boolean convertLineSeparators) throws IOException {
        return loadFile(file, null, convertLineSeparators);
    }

    public static @NotNull String loadFile(@NotNull File file, @Nullable String encoding, boolean convertLineSeparators) throws IOException {
        String s = new String(loadFileText(file, encoding));
        return convertLineSeparators ? StringUtilsKt.convertLineSeparators(s) : s;
    }

    public static @NotNull String loadFile(@NotNull File file, @NotNull Charset encoding) throws IOException {
        return String.valueOf(loadFileText(file, encoding));
    }

    private static char[] loadFileText(@NotNull File file, @Nullable String encoding) throws IOException {
        InputStream stream = new FileInputStream(file);
        try (Reader reader = encoding == null
                             ? new InputStreamReader(stream, Charset.defaultCharset())
                             : new InputStreamReader(stream, encoding)) {
            return loadText(reader, (int) file.length());
        }
    }

    private static char[] loadFileText(@NotNull File file, @NotNull Charset encoding) throws IOException {
        try (Reader reader = new InputStreamReader(new FileInputStream(file), encoding)) {
            return loadText(reader, (int) file.length());
        }
    }

    private static char[] loadText(@NotNull Reader reader, int length) throws IOException {
        char[] chars = new char[length];
        int count = 0;
        while (count < chars.length) {
            int n = reader.read(chars, count, chars.length - count);
            if (n <= 0) break;
            count += n;
        }
        if (count == chars.length) {
            return chars;
        }
        else {
            return Arrays.copyOf(chars, count);
        }
    }

    public static byte[] loadFileBytes(@NotNull File file) throws IOException {
        byte[] bytes;
        try (InputStream stream = new FileInputStream(file)) {
            long len = file.length();
            if (len < 0) {
                throw new IOException("File length reported negative, probably doesn't exist");
            }

            if (isTooLarge(len)) {
                throw new IOException("Attempt to load '" + file + "' in memory buffer, file length is " + len + " bytes.");
            }

            bytes = loadBytes(stream, (int) len);
        }
        return bytes;
    }

    private static boolean isTooLarge(long len) {
        return len > LARGE_FOR_CONTENT_LOADING;
    }

    private static byte[] loadBytes(@NotNull InputStream stream, int length) throws IOException {
        if (length == 0) {
            return new byte[0];
        }
        byte[] bytes = new byte[length];
        int count = 0;
        while (count < length) {
            int n = stream.read(bytes, count, length - count);
            if (n <= 0) break;
            count += n;
        }
        return bytes;
    }

    private static int getUserFileSizeLimit() {
        return parseKilobyteProperty("idea.max.intellisense.filesize", DEFAULT_INTELLISENSE_LIMIT);
    }

    private static int getUserContentLoadLimit() {
        return parseKilobyteProperty("idea.max.content.load.filesize", 20 * MEGABYTE);
    }

    private static int parseKilobyteProperty(String key, int defaultValue) {
        try {
            long i = Integer.parseInt(getProperty(key, String.valueOf(defaultValue / KILOBYTE)));
            if (i < 0) return Integer.MAX_VALUE;
            return (int) Math.min(i * KILOBYTE, Integer.MAX_VALUE);
        }
        catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /*
     * Writing content.
     */

    public static void writeToFile(@NotNull File file, @NotNull String text) throws IOException {
        writeToFile(file, text.getBytes(StandardCharsets.UTF_8));
    }

    public static void writeToFile(@NotNull File file, byte[] content) throws IOException {
        writeToFile(file, content, 0, content.length, false);
    }

    private static void writeToFile(@NotNull File file, byte[] content, int off, int len, boolean append) throws IOException {
        createParentDirs(file);

        try (OutputStream stream = new FileOutputStream(file, append)) {
            stream.write(content, off, len);
        }
    }

    private static boolean createParentDirs(@NotNull File file) {
        File parentPath = file.getParentFile();
        return parentPath == null || createDirectory(parentPath);
    }

    public static boolean createDirectory(@NotNull File path) {
        return path.isDirectory() || path.mkdirs();
    }

    /*
     * Deleting.
     */

    public static boolean delete(@NotNull File file) {
        try {
            deleteRecursively(file.toPath());
            return true;
        }
        catch (IOException e) {
            return false;
        }
        catch (Exception e) {
            LOG.log(Level.INFO, "Failed to delete " + file, e);
            return false;
        }
    }

    private static void deleteRecursively(@NotNull Path path) throws IOException {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }

        try {
            Files.walkFileTree(path, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                    if (IS_WINDOWS && attrs.isOther()) {
                        // probably an NTFS reparse point
                        doDelete(dir);
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    else {
                        return FileVisitResult.CONTINUE;
                    }
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    doDelete(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                    try {
                        doDelete(dir);
                        return FileVisitResult.CONTINUE;
                    }
                    catch (IOException e) {
                        if (exc != null) {
                            exc.addSuppressed(e);
                            throw exc;
                        }
                        else {
                            throw e;
                        }
                    }
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException exc) throws IOException {
                    if (IS_WINDOWS && exc instanceof NoSuchFileException) {
                        // could be an aimless junction
                        doDelete(file);
                        return FileVisitResult.CONTINUE;
                    }
                    else {
                        throw exc;
                    }
                }
            });
        }
        catch (NoSuchFileException ignored) {
        }
    }

    private static void doDelete(@NotNull Path path) throws IOException {
        //Issues with file removal usually happen on Windows, *nix-type OSes usually don't need >1 attempt:
        int attemptsCount = IS_WINDOWS ? MAX_FILE_IO_ATTEMPTS : 1;
        IOException previousException = null;
        for (int attemptsLeft = attemptsCount - 1; attemptsLeft >= 0; attemptsLeft--) {
            try {
                Files.deleteIfExists(path);
                return;
            }
            catch (IOException e) {
                if (previousException != null && !previousException.getClass().equals(e.getClass())) {
                    //throttle suppressed exceptions by .getClass(): exceptions of the same class usually carries no additional info
                    e.addSuppressed(previousException);
                }
                previousException = e;

                if (attemptsLeft == 0) {// ==last attempt
                    //noinspection InstanceofCatchParameter
                    if (e instanceof DirectoryNotEmptyException) {
                        //add the directory content to the exception:
                        DirectoryNotEmptyException replacingEx = directoryNotEmptyExceptionWithMoreDiagnostic(path);
                        replacingEx.addSuppressed(e);
                        throw replacingEx;
                    }
                    throw e;
                }

                //OS is Windows below:

                //noinspection InstanceofCatchParameter
                if (e instanceof AccessDeniedException) {
                    // a file could be read-only, then fallback to legacy java.io API helps
                    try {
                        // Dos readonly Attribute isn't cleared since JDK 25
                        Files.setAttribute(path, "dos:readonly", false);
                        //noinspection IO_FILE_USAGE
                        File file = path.toFile();
                        if (file.delete() || !file.exists()) {
                            return; // success!
                        }
                    }
                    catch (Throwable t) {
                        e.addSuppressed(t);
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

                        //noinspection CallToSystemGC
                        System.gc();
                        System.runFinalization();
                    }
                }
            }

            try {
                Thread.sleep(10);
            }
            catch (InterruptedException ignored) {
            }
        }
    }

    private static DirectoryNotEmptyException directoryNotEmptyExceptionWithMoreDiagnostic(@NotNull Path path) throws IOException {
        try (DirectoryStream<Path> children = Files.newDirectoryStream(path)) {
            StringBuilder sb = new StringBuilder();
            for (Path child : children) {
                sb.append(child.getFileName()).append(", ");
            }
            return new DirectoryNotEmptyException(path.toAbsolutePath() + " (children: " + sb + ")");
        }
    }

    /*
     * Temporary files and directories.
     */

    public static @NotNull File createTempDirectory(@NotNull String prefix, @Nullable String suffix) throws IOException {
        return createTempDirectory(prefix, suffix, true);
    }

    public static @NotNull File createTempDirectory(@NotNull String prefix, @Nullable String suffix, boolean deleteOnExit) throws IOException {
        File dir = new File(getTempDirectory());
        return createTempDirectory(dir, prefix, suffix, deleteOnExit);
    }

    public static @NotNull File createTempDirectory(@NotNull File dir,
                                                    @NotNull String prefix, @Nullable String suffix) throws IOException {
        return createTempDirectory(dir, prefix, suffix, true);
    }

    public static @NotNull File createTempDirectory(@NotNull File dir,
                                                    @NotNull String prefix, @Nullable String suffix,
                                                    boolean deleteOnExit) throws IOException {
        File file = doCreateTempFile(dir, prefix, suffix, true);
        if (deleteOnExit) {
            // default deleteOnExit does not remove dirs if they are not empty
            FilesToDeleteHolder.ourFilesToDelete.add(file.getPath());
        }
        if (!file.isDirectory()) {
            throw new IOException("Cannot create a directory: " + file);
        }
        return file;
    }

    private static class FilesToDeleteHolder {
        private static final Queue<String> ourFilesToDelete = createFilesToDelete();

        private static @NotNull Queue<String> createFilesToDelete() {
            final ConcurrentLinkedQueue<String> queue = new ConcurrentLinkedQueue<>();
            Runtime.getRuntime().addShutdownHook(new Thread("FileUtilKt deleteOnExit") {
                @Override
                public void run() {
                    String name;
                    while ((name = queue.poll()) != null) {
                        delete(new File(name));
                    }
                }
            });
            return queue;
        }
    }

    public static @NotNull File createTempFile(@NotNull String prefix, @Nullable String suffix) throws IOException {
        return createTempFile(prefix, suffix, false); //false until TeamCity fixes its plugin
    }

    private static @NotNull File createTempFile(@NonNls @NotNull String prefix, @NonNls @Nullable String suffix, boolean deleteOnExit) throws IOException {
        File dir = new File(getTempDirectory());
        return createTempFile(dir, prefix, suffix, true, deleteOnExit);
    }

    private static @NotNull File createTempFile(@NotNull File dir,
                                                @NotNull String prefix, @Nullable String suffix,
                                                boolean create, boolean deleteOnExit) throws IOException {
        File file = doCreateTempFile(dir, prefix, suffix, false);
        if (deleteOnExit) {
            //noinspection SSBasedInspection
            file.deleteOnExit();
        }
        if (!create) {
            if (!file.delete() && file.exists()) {
                throw new IOException("Cannot delete a file: " + file);
            }
        }
        return file;
    }

    private static @NotNull File doCreateTempFile(@NotNull File dir, @NotNull String prefix, @Nullable String suffix, boolean isDirectory) throws IOException {
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();

        if (prefix.length() < 3) {
            prefix = (prefix + "___").substring(0, 3);
        }
        if (suffix == null) {
            suffix = "";
        }
        // normalize and use only the file name from the prefix
        prefix = new File(prefix).getName();

        int attempts = 0;
        int i = 0;
        int maxFileNumber = 10;
        IOException exception = null;
        while (true) {
            File f = null;
            try {
                f = calcName(dir, prefix, suffix, i);

                boolean success = isDirectory ? f.mkdir() : f.createNewFile();
                if (success) {
                    return normalizeFile(f);
                }
            }
            catch (IOException e) { // Win32 createFileExclusively access denied
                exception = e;
            }
            attempts++;
            int MAX_ATTEMPTS = 100;
            if (attempts > maxFileNumber / 2 || attempts > MAX_ATTEMPTS) {
                String[] children = dir.list();
                int size = children == null ? 0 : children.length;
                maxFileNumber = Math.max(10, size * 10); // if too many files are in tmp dir, we need a bigger random range than a meager 10
                if (attempts > MAX_ATTEMPTS) {
                    throw exception != null ? exception : new IOException("Unable to create a temporary file " + f + "\nDirectory '" + dir +
                                                                          "' list (" + size + " children): " + Arrays.toString(children));
                }
            }

            // For some reason, the file1 can't be created (previous file1 was deleted but got locked by antivirus?). Try file2.
            i++;
            if (i > 2) {
                // generate random suffix if too many failures
                i = 2 + RANDOM.nextInt(maxFileNumber);
            }
        }
    }

    private static @NotNull File calcName(@NotNull File dir, @NotNull String prefix, @NotNull String suffix, int i) throws IOException {
        prefix = i == 0 ? prefix : prefix + i;
        if (prefix.endsWith(".") && suffix.startsWith(".")) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }
        String name = prefix + suffix;
        File f = new File(dir, name);
        if (!name.equals(f.getName())) {
            throw new IOException("A generated name is malformed: '" + name + "' (" + f + ")");
        }
        return f;
    }

    private static @NotNull File normalizeFile(@NotNull File temp) throws IOException {
        File canonical = temp.getCanonicalFile();
        return IS_WINDOWS && canonical.getAbsolutePath().contains(" ") ? temp.getAbsoluteFile() : canonical;
    }

    /*
     * Copying.
     */

    public static void copy(@NotNull InputStream inputStream, @NotNull OutputStream outputStream) throws IOException {
        if (USE_FILE_CHANNELS && inputStream instanceof FileInputStream && outputStream instanceof FileOutputStream) {
            try (FileChannel fromChannel = ((FileInputStream) inputStream).getChannel()) {
                try (FileChannel toChannel = ((FileOutputStream) outputStream).getChannel()) {
                    fromChannel.transferTo(0, Long.MAX_VALUE, toChannel);
                }
            }
        }
        else {
            byte[] buffer = new byte[8192];
            while (true) {
                int read = inputStream.read(buffer);
                if (read < 0) break;
                outputStream.write(buffer, 0, read);
            }
        }
    }

    public static void copy(@NotNull File fromFile, @NotNull File toFile) throws IOException {
        performCopy(fromFile, toFile, true);
    }

    public static void copyContent(@NotNull File fromFile, @NotNull File toFile) throws IOException {
        performCopy(fromFile, toFile, false);
    }

    private static void performCopy(@NotNull File _fromFile, @NotNull File _toFile, boolean syncTimestamp) throws IOException {
        if (filesEqual(_fromFile, _toFile)) return;

        Path fromFile = _fromFile.toPath(), toFile = _toFile.toPath();
        try (InputStream in = Files.newInputStream(fromFile); OutputStream out = openOutputStream(toFile)) {
            copy(in, out);
        }
        catch (IOException e) {
            throw new IOException(String.format("Couldn't copy [%s] to [%s]", fromFile, toFile), e);
        }

        if (syncTimestamp) {
            try {
                FileTime timeStamp = Files.getLastModifiedTime(fromFile);
                Files.setLastModifiedTime(toFile, timeStamp);
            }
            catch (IOException e) {
                LOG.warning("Unable to set timestamp of '" + toFile + "'");
            }
        }

        if (IS_UNIX) {
            Set<PosixFilePermission> exec = EnumSet.of(OWNER_EXECUTE, GROUP_EXECUTE, OTHERS_EXECUTE);
            try {
                Set<PosixFilePermission> fromSet = Files.getPosixFilePermissions(fromFile);
                boolean fromIsExecutable = false;
                for (PosixFilePermission permission : exec) {
                    if (fromSet.contains(permission)) {
                        fromIsExecutable = true;
                        break;
                    }
                }
                if (fromIsExecutable) {
                    Set<PosixFilePermission> toSet = Files.getPosixFilePermissions(toFile);
                    for (PosixFilePermission permission : exec) {
                        if (fromSet.contains(permission)) toSet.add(permission); else toSet.remove(permission);
                    }
                    Files.setPosixFilePermissions(toFile, toSet);
                }
            }
            catch (IOException e) {
                LOG.warning("Unable to set permissions of '" + toFile + "'");
            }
        }
    }

    private static OutputStream openOutputStream(Path file) throws IOException {
        try {
            return Files.newOutputStream(file);
        }
        catch (NoSuchFileException e) {
            Path parentDir = file.getParent();
            if (parentDir == null) {
                throw new IOException("Parent file is null for " + file, e);
            }
            Files.createDirectories(parentDir);
            return Files.newOutputStream(file);
        }
    }

    public static void copyDir(@NotNull File fromDir, @NotNull File toDir) throws IOException {
        copyDir(fromDir, toDir, null);
    }

    private static void copyDir(@NotNull File fromDir, @NotNull File toDir, @Nullable FileFilter filter) throws IOException {
        ensureExists(toDir);
        if (isAncestor(fromDir, toDir, true)) {
            throw new IOException(fromDir.getAbsolutePath() + " is ancestor of " + toDir + ". Can't copy to itself.");
        }
        File[] files = fromDir.listFiles();
        if (files == null) throw new IOException("Directory is invalid " + fromDir.getPath());
        if (!fromDir.canRead()) throw new IOException("Directory is not readable " + fromDir.getPath());
        for (File file : files) {
            if (filter != null && !filter.accept(file)) {
                continue;
            }
            if (file.isDirectory()) {
                copyDir(file, new File(toDir, file.getName()), filter);
            }
            else {
                copy(file, new File(toDir, file.getName()));
            }
        }
    }

    public static void ensureExists(@NotNull File dir) throws IOException {
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Cannot create directory " + dir.getPath());
        }
    }

    public static void rename(@NotNull File source, @NotNull File target) throws IOException {
        if (source.renameTo(target)) return;
        if (!source.exists()) return;

        copy(source, target);
        delete(source);
    }

    /*
     * Ancestry and relative paths.
     */

    /**
     * Check if the {@code ancestor} is an ancestor of {@code file}.
     *
     * @param ancestor supposed ancestor.
     * @param file     supposed descendant.
     * @param strict   if {@code false} then this method returns {@code true} if {@code ancestor} equals to {@code file}.
     * @return {@code true} if {@code ancestor} is parent of {@code file}; {@code false} otherwise.
     */
    public static boolean isAncestor(@NotNull File ancestor, @NotNull File file, boolean strict) {
        return isAncestor(ancestor.getPath(), file.getPath(), strict);
    }

    private static boolean isAncestor(@NotNull String ancestor, @NotNull String file, boolean strict) {
        return isAncestorThreeState(ancestor, file, strict) != ThreeState.NO;
    }

    /**
     * Checks if the {@code ancestor} is an ancestor of the {@code file}, and if it is an immediate parent or not.
     *
     * @return {@code ThreeState.YES} if ancestor is an immediate parent of the file,
     * {@code ThreeState.UNSURE} if ancestor is not immediate parent of the file,
     * {@code ThreeState.NO} if ancestor is not a parent of the file at all.
     */
    private static @NotNull ThreeState isAncestorThreeState(@NotNull String ancestor, @NotNull String file, boolean strict) {
        String ancestorPath = toCanonicalPath(ancestor);
        String filePath = toCanonicalPath(file);
        return startsWith(filePath, ancestorPath, strict, IS_FILE_SYSTEM_CASE_SENSITIVE, true);
    }

    private static @NotNull ThreeState startsWith(@NotNull String path, @NotNull String prefix, boolean strict, boolean isCaseSensitive, boolean checkImmediateParent) {
        int pathLength = path.length();
        int prefixLength = prefix.length();
        if (prefixLength == 0) return pathLength == 0 ? ThreeState.YES : ThreeState.UNSURE;
        if (prefixLength > pathLength) return ThreeState.NO;
        if (!path.regionMatches(!isCaseSensitive, 0, prefix, 0, prefixLength)) return ThreeState.NO;
        if (pathLength == prefixLength) {
            return strict ? ThreeState.NO : ThreeState.YES;
        }
        char lastPrefixChar = prefix.charAt(prefixLength - 1);
        int slashOrSeparatorIdx = prefixLength;
        if (lastPrefixChar == '/' || lastPrefixChar == File.separatorChar) {
            slashOrSeparatorIdx = prefixLength - 1;
        }
        char next = path.charAt(slashOrSeparatorIdx);
        if (next == '/' || next == File.separatorChar) {
            if (!checkImmediateParent) return ThreeState.YES;
            if (slashOrSeparatorIdx == pathLength - 1) return ThreeState.YES;
            int idxNext = path.indexOf(next, slashOrSeparatorIdx + 1);
            idxNext = idxNext == -1 ? path.indexOf(next == '/' ? '\\' : '/', slashOrSeparatorIdx + 1) : idxNext;
            return idxNext == -1 ? ThreeState.YES : ThreeState.UNSURE;
        }
        else {
            return ThreeState.NO;
        }
    }

    private enum ThreeState {
        YES, UNSURE, NO
    }

    /**
     * <p>Gets the relative path from the {@code base} to the {@code file} regardless existence or the type of the {@code base}.</p>
     *
     * <p>NOTE: if a file (not a directory) is passed as the {@code base}, the result cannot be used as a relative path
     * from the {@code base} parent directory to the {@code file}.</p>
     *
     * @return the relative path from the {@code base} to the {@code file}, or {@code null}
     */
    public static @Nullable String getRelativePath(@Nullable File base, @Nullable File file) {
        if (base == null || file == null) return null;

        if (base.equals(file)) return ".";

        String filePath = file.getAbsolutePath();
        String basePath = base.getAbsolutePath();
        return getRelativePath(basePath, filePath, File.separatorChar);
    }

    private static @Nullable String getRelativePath(@NotNull String basePath, @NotNull String filePath, char separator) {
        return getRelativePath(basePath, filePath, separator, IS_FILE_SYSTEM_CASE_SENSITIVE);
    }

    private static @Nullable String getRelativePath(@NotNull String basePath, @NotNull String filePath, char separator, boolean caseSensitive) {
        basePath = ensureEnds(basePath, separator);

        if (caseSensitive ? basePath.equals(ensureEnds(filePath, separator)) : basePath.equalsIgnoreCase(ensureEnds(filePath, separator))) {
            return ".";
        }

        int len = 0;
        int lastSeparatorIndex = 0; // need this for cases like this: base="/temp/abc/base" and file="/temp/ab"
        CharComparingStrategy strategy = caseSensitive ? CharComparingStrategy.IDENTITY : CharComparingStrategy.CASE_INSENSITIVE;
        while (len < filePath.length() && len < basePath.length() && strategy.charsEqual(filePath.charAt(len), basePath.charAt(len))) {
            if (basePath.charAt(len) == separator) {
                lastSeparatorIndex = len;
            }
            len++;
        }

        if (len == 0) return null;

        StringBuilder relativePath = new StringBuilder();
        for (int i = len; i < basePath.length(); i++) {
            if (basePath.charAt(i) == separator) {
                relativePath.append("..");
                relativePath.append(separator);
            }
        }
        relativePath.append(filePath.substring(lastSeparatorIndex + 1));

        return relativePath.toString();
    }

    private static @NotNull String ensureEnds(@NotNull String s, char endsWith) {
        return endsWithChar(s, endsWith) ? s : s + endsWith;
    }

    private interface CharComparingStrategy {
        CharComparingStrategy IDENTITY = new CharComparingStrategy() {
            @Override
            public boolean charsEqual(char ch1, char ch2) {
                return ch1 == ch2;
            }
        };
        CharComparingStrategy CASE_INSENSITIVE = new CharComparingStrategy() {
            @Override
            public boolean charsEqual(char ch1, char ch2) {
                return charsEqualIgnoreCase(ch1, ch2);
            }
        };

        boolean charsEqual(char ch1, char ch2);
    }

    /*
     * Traversal.
     */

    public static boolean processFilesRecursively(@NotNull File root, @NotNull Predicate<? super File> processor) {
        if (root == null) return true;

        ArrayDeque<File> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            File file = queue.pollFirst();
            if (!processor.test(file)) return false;

            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (child != null) queue.add(child);
                }
            }
        }
        return true;
    }

    public static boolean visitFiles(@NotNull File root, @NotNull Predicate<? super File> processor) {
        if (!processor.test(root)) {
            return false;
        }

        File[] children = root.listFiles();
        if (children != null) {
            for (File child : children) {
                if (!visitFiles(child, processor)) {
                    return false;
                }
            }
        }

        return true;
    }

    public static @NotNull List<File> findFilesByMask(@NotNull Pattern pattern, @NotNull File dir) {
        List<File> found = new ArrayList<>();
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isDirectory()) {
                    found.addAll(findFilesByMask(pattern, file));
                }
                else if (pattern.matcher(file.getName()).matches()) {
                    found.add(file);
                }
            }
        }
        return found;
    }
}
