/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test;

import org.junit.Test;

import java.lang.reflect.Modifier;

import static junit.framework.Assert.assertEquals;

public class LegacyCompilerPluginsTest {

    @Test
    public void allOpenIsApplied() {
        assertEquals(false, Modifier.isFinal(OpenClass.class.getModifiers()));
        assertEquals(true, Modifier.isFinal(ClosedClass.class.getModifiers()));
    }
}
