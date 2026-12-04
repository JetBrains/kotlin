/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlinx.serialization.compiler.fir

import org.jetbrains.kotlin.fir.extensions.predicate.*
import org.jetbrains.kotlinx.serialization.compiler.resolve.SerializationAnnotations

object FirSerializationPredicates {
    internal val serializerFor: org.jetbrains.kotlin.fir.extensions.predicate.DeclarationPredicate = DeclarationPredicate.create {
        annotated(setOf(SerializationAnnotations.serializerAnnotationFqName)) // @Serializer(for=...)
    }
    internal val hasMetaAnnotation: org.jetbrains.kotlin.fir.extensions.predicate.DeclarationPredicate = DeclarationPredicate.create {
        metaAnnotated(SerializationAnnotations.metaSerializableAnnotationFqName, includeItself = false)
    }
    internal val annotatedWithSerializableOrMeta: org.jetbrains.kotlin.fir.extensions.predicate.DeclarationPredicate = DeclarationPredicate.create {
        annotated(setOf(SerializationAnnotations.serializableAnnotationFqName)) or
                metaAnnotated(SerializationAnnotations.metaSerializableAnnotationFqName, includeItself = false)
    }
    internal val annotatedWithKeepSerializer: org.jetbrains.kotlin.fir.extensions.predicate.DeclarationPredicate = DeclarationPredicate.create {
        annotated(setOf(SerializationAnnotations.keepGeneratedSerializerAnnotationFqName))
    }
}
