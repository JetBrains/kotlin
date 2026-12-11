/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.arch

import com.tngtech.archunit.base.DescribedPredicate
import com.tngtech.archunit.core.domain.Dependency
import com.tngtech.archunit.core.domain.JavaAccess
import com.tngtech.archunit.core.domain.JavaClass
import com.tngtech.archunit.lang.ArchCondition
import com.tngtech.archunit.lang.conditions.AnyDependencyCondition
import com.tngtech.archunit.lang.conditions.ArchConditions.dependOnClassesThat
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import com.tngtech.archunit.library.freeze.FreezingArchRule.freeze
import org.jetbrains.kotlin.gradle.arch.config.kgpClasses
import kotlin.test.Test

class GradleInternalApiArchTest {

    @Test
    fun noNewGradleInternalApiUsages() {
        freeze(
            noClasses()
                .should(dependOnGradleInternalApi())
                .because("Gradle internal API is not covered by Gradle compatibility guarantees and may break between Gradle versions.")
        ).check(kgpClasses)
    }
}

private val internalGradleApi = JavaClass.Predicates.resideInAPackage("org.gradle..internal..")

private fun dependOnGradleInternalApi(): ArchCondition<JavaClass> {
    // dependOnClassesThat() actually returns an AnyDependencyCondition
    val condition = dependOnClassesThat(internalGradleApi) as AnyDependencyCondition
    return condition.ignoreDependency(accessesMemberDeclaredInPublicGradleApi())
}

/**
 * Creates the predicate matching dependencies on internal Gradle types that are only accesses to members declared in
 * public Gradle API. Such dependencies do not really use internal API and should be ignored by the rule. Example:
 * `Task.getOutputs()` is redeclared in `org.gradle.api.internal.TaskInternal` with the return type
 * `org.gradle.api.internal.TaskOutputsInternal`, so `outputs.upToDateWhen { ... }` is compiled to a call to
 * `TaskOutputsInternal.upToDateWhen` even though `upToDateWhen` is declared in the public `org.gradle.api.tasks.TaskOutputs`.
 *
 * The Gradle API (including internal classes) must be on the `archTest` runtime classpath, so ArchUnit can resolve the
 * accesses to the declarations of their members.
 */
private fun accessesMemberDeclaredInPublicGradleApi(): DescribedPredicate<Dependency> =
    object : DescribedPredicate<Dependency>("accesses a member declared in public Gradle API") {
        override fun test(dependency: Dependency): Boolean {
            val access = dependency.convertTo(JavaAccess::class.java).firstOrNull() ?: return false
            val member = access.target.resolveMember().orElse(null) ?: return false
            return !internalGradleApi.test(member.owner)
        }
    }
