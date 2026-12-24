/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property

/**
 * The `testDataManager { ... }` extension of the `test-data-manager` plugin.
 */
abstract class TestDataManagerExtension {
    /**
     * Paths of projects whose `test` and test data manager tasks must run before this project's ones,
     * e.g., `:analysis:analysis-api-fir` to run golden tests first.
     *
     * Declared here rather than as `test.mustRunAfter`: reading task dependencies is prohibited with isolated
     * projects, so the manager tasks couldn't inherit it.
     */
    abstract val mustRunAfterProjects: ListProperty<String>

    /**
     * The regex for the names of the classes discovered as managed tests.
     * If it is not set, the runner discovers only the generated classes (`.*Generated`),
     * which keeps the discovery fast in modules with many other tests.
     *
     * Set it in a module whose managed tests are written by hand, e.g., one whose `test-data-manager` mirrors a dedicated test task
     * (see `mirroredByTestDataManager` of `projectTests { testTask(...) }`).
     */
    abstract val candidateClassPattern: Property<String>
}
