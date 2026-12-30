/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.tasks.TaskDependency
import org.jetbrains.kotlin.gradle.utils.isProjectIsolationEnabled

// TaskDependency.getDependencies reports an Isolated Projects problem (https://github.com/gradle/gradle/pull/22433),
// so the tasks resolve through Gradle's internal entries, and the public call runs only with Isolated Projects off
internal fun Project.producingTasksOf(dependencies: TaskDependency): Set<Task>? =
    producingTasksOf(dependencies, isProjectIsolationEnabled)

internal fun producingTasksOf(dependencies: TaskDependency, isolatedProjects: Boolean): Set<Task>? {
    taskDependencyUtilClass?.let { utilClass ->
        resolveThroughUtil(utilClass, dependencies)?.let { return it }
        resolveThroughResolverContext(utilClass, dependencies)?.let { return it }
    }
    return if (isolatedProjects) null else dependencies.getDependencies(null)
}

private val taskDependencyUtilClass: Class<*>? =
    runCatching { Class.forName("org.gradle.api.internal.tasks.TaskDependencyUtil") }.getOrNull()

private fun invokeResolving(method: () -> Any?): Set<Task>? =
    runCatching { (method() as? Set<*>)?.filterIsInstance<Task>()?.toSet() }
        .getOrNull()

// Gradle 8.14 through 9.8
private fun resolveThroughUtil(utilClass: Class<*>, dependencies: TaskDependency): Set<Task>? =
    invokeResolving {
        utilClass
            .getMethod("getDependenciesForInternalUse", TaskDependency::class.java, Task::class.java)
            .invoke(null, dependencies, null)
    }

// Gradle 9.9 and later
private fun resolveThroughResolverContext(utilClass: Class<*>, dependencies: TaskDependency): Set<Task>? =
    invokeResolving {
        val resolver = utilClass.getMethod("newTaskResolver").invoke(null)
        val resolve = resolver.javaClass.methods
            .single { it.name == "getDependencies" && it.parameterCount == 2 }
        resolve.invoke(resolver, null, dependencies)
    }
