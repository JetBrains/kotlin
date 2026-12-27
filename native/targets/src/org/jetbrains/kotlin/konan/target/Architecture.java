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
 * The CPU architecture of a {@link KonanTarget}.
 * <p>
 * The constants are the architectures of the predefined targets. Any other target can bring its own.
 * See {@link Family} for the reason why this is a Java class.
 */
public final class Architecture implements Serializable, Comparable<Architecture> {
    @NotNull public static final Architecture X64 = new Architecture("X64", 64);
    @NotNull public static final Architecture X86 = new Architecture("X86", 32);
    @NotNull public static final Architecture ARM64 = new Architecture("ARM64", 64);
    @NotNull public static final Architecture ARM32 = new Architecture("ARM32", 32);

    /** The architectures of the predefined targets. */
    @NotNull public static final List<Architecture> entries = Collections.unmodifiableList(Arrays.asList(X64, X86, ARM64, ARM32));

    private final String name;
    private final int bitness;

    public Architecture(@NotNull String name, int bitness) {
        this.name = name;
        this.bitness = bitness;
    }

    @NotNull
    public String getName() {
        return name;
    }

    /** @deprecated Compare the constants instead. */
    @Deprecated
    public int getBitness() {
        return bitness;
    }

    @NotNull
    public String getVisibleName() {
        return name.toLowerCase(Locale.ROOT);
    }

    /**
     * The constants and a spare element. All other values have its {@link #ordinal}, so a compiled {@code when} takes the
     * {@code else} branch.
     *
     * @deprecated Use {@link #entries}, which contains only the constants.
     */
    @Deprecated
    @NotNull
    public static Architecture[] values() {
        Architecture[] result = entries.toArray(new Architecture[entries.size() + 1]);
        result[entries.size()] = new Architecture("UNKNOWN", 64);
        return result;
    }

    @NotNull
    public static Architecture valueOf(@NotNull String name) {
        for (Architecture entry : entries) {
            if (entry.name.equals(name)) return entry;
        }
        throw new IllegalArgumentException("No predefined architecture " + name);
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
    public int compareTo(@NotNull Architecture other) {
        int result = Integer.compare(getOrdinal(), other.getOrdinal());
        if (result == 0) result = name.compareTo(other.name);
        return result != 0 ? result : Integer.compare(bitness, other.bitness);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Architecture && ((Architecture) other).name.equals(name) && ((Architecture) other).bitness == bitness;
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
