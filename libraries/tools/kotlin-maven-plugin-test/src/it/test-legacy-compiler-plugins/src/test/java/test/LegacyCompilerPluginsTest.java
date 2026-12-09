/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test;

import org.junit.Test;

import java.lang.reflect.Modifier;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LegacyCompilerPluginsTest {

    @Test
    public void allOpenMakesAnnotatedClassesNonFinal() {
        assertFalse(Modifier.isFinal(OpenClass.class.getModifiers()));
        assertTrue(Modifier.isFinal(ClosedClass.class.getModifiers()));
    }

    @Test
    public void noArgGeneratesNoArgConstructor() throws Exception {
        NoArgClass instance = NoArgClass.class.getDeclaredConstructor().newInstance();
        assertTrue(instance instanceof NoArgClass);
    }
}
