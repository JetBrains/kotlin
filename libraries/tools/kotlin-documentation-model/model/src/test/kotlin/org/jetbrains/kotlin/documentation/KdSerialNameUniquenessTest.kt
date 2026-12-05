/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation

import kotlinx.serialization.serializer
import kotlin.reflect.KClass
import kotlin.reflect.full.createType
import kotlin.test.Test
import kotlin.test.fail



/**
 * Every polymorphic hierarchy in this model (declarations, types, documentation nodes, ...) is serialized using
 * the same `kind` discriminator (see [KdJson]), so every `@SerialName` in the whole model shares one single,
 * global namespace, not just the namespace of its own sealed hierarchy. Two unrelated types that happen to pick
 * the same `kind` value still (de)serialize correctly at runtime, since polymorphism is resolved per declared
 * property type - but schema generators and other tools that key definitions by `kind` alone see a collision and
 * silently merge the two types into one. This test guards against that.
 */
class KdSerialNameUniquenessTest {
    @Test
    fun `no two polymorphic model types share a 'kind' discriminator value`() {
        val roots: List<KClass<*>> = listOf(
            KdElement::class,
            KdType::class,
            KdTypeProjection::class,
            KdAnnotationArgumentValue::class,
            KdConstValue::class,
            KdDefaultValueExpression::class,
            KdDocNode::class,
        )

        val classesByKind = roots
            .flatMap { it.allConcreteSealedSubclasses() }
            .groupBy(
                keySelector = { serializer(it.createType()).descriptor.serialName },
                valueTransform = { it.simpleName },
            )

        val collisions = classesByKind.filterValues { it.size > 1 }
        if (collisions.isNotEmpty()) {
            fail(
                "Multiple model types share the same 'kind' discriminator value (@SerialName). All polymorphic " +
                        "types in this model share one global 'kind' namespace, so these must be given distinct " +
                        "names:\n" +
                        collisions.entries.joinToString("\n") { entry -> "  \"${entry.key}\": ${entry.value}" }
            )
        }
    }
}

private fun KClass<*>.allConcreteSealedSubclasses(): List<KClass<*>> =
    sealedSubclasses.flatMap { if (it.isSealed) it.allConcreteSealedSubclasses() else listOf(it) }
