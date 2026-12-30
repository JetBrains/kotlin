/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SerializationFormatsTest {

    @Test
    public void personIsEncodedToJson() {
        assertEquals("{\"name\":\"Alice\"}", SerializationFormatsKt.encodePerson(new Person("Alice")));
    }
}
