/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target;

import kotlin.enums.EnumEntries;
import org.jetbrains.annotations.NotNull;

import java.io.Serializable;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The operating system family of a {@link KonanTarget}.
 * <p>
 * The constants are the families of the predefined targets. Any other target can bring its own.
 * <p>
 * This class and {@link Architecture} were enums, and existing code imports the constants: {@code import ...Family.*}. A Kotlin class
 * can't have such constants yet. Members of a companion object can't be imported that way, and nested objects would have different types.
 * A companion block is the right replacement for the static fields, as soon as the feature is stable (KT-11968) and all compilers
 * that read this class support it, including the ones in Gradle distributions.
 */
public final class Family implements Serializable, Comparable<Family> {
    @NotNull public static final Family OSX = new Family("OSX", BinaryFormat.MACH_O);
    @NotNull public static final Family IOS = new Family("IOS", BinaryFormat.MACH_O);
    @NotNull public static final Family TVOS = new Family("TVOS", BinaryFormat.MACH_O);
    @NotNull public static final Family WATCHOS = new Family("WATCHOS", BinaryFormat.MACH_O);
    @NotNull public static final Family LINUX = new Family("LINUX", BinaryFormat.ELF);
    @NotNull public static final Family MINGW = new Family("MINGW", BinaryFormat.PE_COFF);
    @NotNull public static final Family ANDROID = new Family("ANDROID", BinaryFormat.ELF);

    /** The families of the predefined targets. */
    @NotNull public static final List<Family> entries =
            Collections.unmodifiableList(Arrays.asList(OSX, IOS, TVOS, WATCHOS, LINUX, MINGW, ANDROID));

    private final String name;
    private final BinaryFormat binaryFormat;

    public Family(@NotNull String name, @NotNull BinaryFormat binaryFormat) {
        this.name = name;
        this.binaryFormat = binaryFormat;
    }

    @NotNull
    public String getName() {
        return name;
    }

    @NotNull
    public BinaryFormat getBinaryFormat() {
        return binaryFormat;
    }

    @NotNull
    public String getVisibleName() {
        return name.toLowerCase(Locale.ROOT);
    }

    public boolean isAppleFamily() {
        return equals(OSX) || equals(IOS) || equals(TVOS) || equals(WATCHOS);
    }

    @NotNull
    public String getExeSuffix() {
        return binaryFormat == BinaryFormat.PE_COFF ? "exe" : "kexe";
    }

    @NotNull
    public String getDynamicPrefix() {
        return binaryFormat == BinaryFormat.PE_COFF ? "" : "lib";
    }

    @NotNull
    public String getDynamicSuffix() {
        switch (binaryFormat) {
            case ELF:
                return "so";
            case PE_COFF:
                return "dll";
            default:
                return "dylib";
        }
    }

    @NotNull
    public String getStaticPrefix() {
        return "lib";
    }

    @NotNull
    public String getStaticSuffix() {
        return "a";
    }

    /**
     * The constants and a spare element. All other values have its {@link #ordinal}, so a compiled {@code when} takes the
     * {@code else} branch.
     *
     * @deprecated Use {@link #entries}, which contains only the constants.
     */
    @Deprecated
    @NotNull
    public static Family[] values() {
        Family[] result = entries.toArray(new Family[entries.size() + 1]);
        result[entries.size()] = new Family("UNKNOWN", BinaryFormat.ELF);
        return result;
    }

    @NotNull
    public static Family valueOf(@NotNull String name) {
        for (Family entry : entries) {
            if (entry.name.equals(name)) return entry;
        }
        throw new IllegalArgumentException("No predefined family " + name);
    }

    /**
     * For binaries compiled when this class was an enum.
     *
     * @deprecated Use the field {@link #entries}. The elements of this list only look like entries of an enum.
     */
    @Deprecated
    @NotNull
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static EnumEntries getEntries() {
        return new FormerEnumEntries(entries);
    }

    @NotNull
    public String name() {
        return name;
    }

    public int getOrdinal() {
        int index = entries.indexOf(this);
        return index >= 0 ? index : entries.size();
    }

    public int ordinal() {
        return getOrdinal();
    }

    @Override
    public int compareTo(@NotNull Family other) {
        int result = Integer.compare(getOrdinal(), other.getOrdinal());
        if (result == 0) result = name.compareTo(other.name);
        return result != 0 ? result : binaryFormat.compareTo(other.binaryFormat);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Family && ((Family) other).name.equals(name) && ((Family) other).binaryFormat == binaryFormat;
    }

    @Override
    public int hashCode() {
        return name.hashCode();
    }

    @Override
    public String toString() {
        return name;
    }

    /** Java code compares the constants with {@code ==}. */
    private Object readResolve() {
        int index = entries.indexOf(this);
        return index >= 0 ? entries.get(index) : this;
    }
}
