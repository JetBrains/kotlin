/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.generators.frontend;

import org.jetbrains.kotlin.utils.FileUtilKt;
import org.jetbrains.kotlin.utils.StringUtilsKt;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class GenerateKeywordStringsTest {
    @Test
    public void testGeneratedDataIsUpToDate() throws IOException {
        String text = GenerateKeywordStrings.generate();
        assertEquals(StringUtilsKt.convertLineSeparators(text),
                     FileUtilKt.loadFile(GenerateKeywordStrings.DEST_FILE, true),
                     "Contents differ. Regenerate " + GenerateKeywordStrings.class.getName());
    }
}
