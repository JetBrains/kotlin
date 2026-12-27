/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target;

import kotlin.enums.EnumEntries;

import java.io.Serializable;
import java.util.AbstractList;
import java.util.List;

/**
 * The result of {@code Family.entries} in binaries compiled when {@link Family} and {@link Architecture} were enums.
 * <p>
 * {@link EnumEntries} is a sealed interface. The JVM doesn't check it, as long as the standard library is compiled for a JVM below 17.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
final class FormerEnumEntries extends AbstractList implements EnumEntries, Serializable {
    private final List entries;

    FormerEnumEntries(List entries) {
        this.entries = entries;
    }

    @Override
    public Object get(int index) {
        return entries.get(index);
    }

    @Override
    public int size() {
        return entries.size();
    }
}
