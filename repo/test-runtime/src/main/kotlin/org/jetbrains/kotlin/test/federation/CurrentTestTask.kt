/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.testFederation

import org.junit.platform.engine.TestDescriptor
import org.junit.platform.launcher.PostDiscoveryFilter
import org.junit.platform.launcher.TagFilter

internal const val TEST_FEDERATION_TASK_DECLARED_SUBSETS_KEY = "test.federation.task.declared.subsets"
internal const val TEST_FEDERATION_TASK_DECLARED_SUBSETS_ENV_KEY = "TEST_FEDERATION_TASK_DECLARED_SUBSETS"

internal const val TEST_FEDERATION_TASK_PATH_KEY = "test.federation.task.path"
internal const val TEST_FEDERATION_TASK_PATH_ENV_KEY = "TEST_FEDERATION_TASK_PATH"

internal const val TEST_FEDERATION_TASK_INCLUDE_TAGS_KEY = "test.federation.task.include.tags"
internal const val TEST_FEDERATION_TASK_INCLUDE_TAGS_ENV_KEY = "TEST_FEDERATION_TASK_INCLUDE_TAGS"

internal const val TEST_FEDERATION_TASK_EXCLUDE_TAGS_KEY = "test.federation.task.exclude.tags"
internal const val TEST_FEDERATION_TASK_EXCLUDE_TAGS_ENV_KEY = "TEST_FEDERATION_TASK_EXCLUDE_TAGS"

/**
 * Contains information about Gradle test task currently being executed
 */
internal object CurrentTestTask {
    val path: String = resolve(TEST_FEDERATION_TASK_PATH_KEY, TEST_FEDERATION_TASK_PATH_ENV_KEY) ?: "<unknown>"

    val declaredSubsets: Set<TestSubset> =
        resolve(TEST_FEDERATION_TASK_DECLARED_SUBSETS_KEY, TEST_FEDERATION_TASK_DECLARED_SUBSETS_ENV_KEY)
            ?.toTestSubsets()
            .orEmpty()

    fun includesTest(descriptor: TestDescriptor): Boolean {
        if (includeTagsFilter?.apply(descriptor)?.excluded() == true) {
            return false
        }
        if (excludeTagsFilter?.apply(descriptor)?.excluded() == true) {
            return false
        }
        return true
    }

    private val includeTagsFilter: PostDiscoveryFilter? =
        tagExpressions(TEST_FEDERATION_TASK_INCLUDE_TAGS_KEY, TEST_FEDERATION_TASK_INCLUDE_TAGS_ENV_KEY)
            ?.let(TagFilter::includeTags)

    private val excludeTagsFilter: PostDiscoveryFilter? =
        tagExpressions(TEST_FEDERATION_TASK_EXCLUDE_TAGS_KEY, TEST_FEDERATION_TASK_EXCLUDE_TAGS_ENV_KEY)
            ?.let(TagFilter::excludeTags)

    private fun tagExpressions(key: String, envKey: String): List<String>? =
        resolve(key, envKey)
            ?.split(",")
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            ?.takeIf(List<String>::isNotEmpty)
}
