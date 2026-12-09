/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test;

import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class DslOptionsTest {

    @Test
    public void generatedNoArgConstructorInvokesInitializers() throws Exception {
        Initialized instance = Initialized.class.getDeclaredConstructor().newInstance();
        assertTrue(instance.getInitializedInInit());
    }
}
