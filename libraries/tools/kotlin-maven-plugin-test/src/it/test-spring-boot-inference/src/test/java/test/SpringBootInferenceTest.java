/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test;

import org.junit.Test;

import static junit.framework.Assert.assertEquals;
import static junit.framework.Assert.assertFalse;
import java.lang.reflect.Modifier;

public class SpringBootInferenceTest {

    @Test
    public void springComponentClassIsOpen() {
        assertFalse(Modifier.isFinal(MyComponent.class.getModifiers()));
    }

    @Test
    public void jpaEntityClassIsOpen() {
        assertFalse(Modifier.isFinal(MyEntity.class.getModifiers()));
    }

    @Test
    public void jpaEntityHasNoArgConstructor() {
        assertEquals(2, MyEntity.class.getDeclaredConstructors().length);
    }

    @Test
    public void unannotatedClassStaysFinal() {
        assertEquals(true, Modifier.isFinal(ClosedClass.class.getModifiers()));
    }
}
