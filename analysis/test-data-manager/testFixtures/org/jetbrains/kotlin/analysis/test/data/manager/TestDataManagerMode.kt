/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.test.data.manager

import org.jetbrains.annotations.TestOnly

/**
 * Mode for the test data manager.
 *
 * This enum is duplicated from the convention plugin to avoid dependencies.
 */
enum class TestDataManagerMode {
    CHECK,
    UPDATE,
    ;

    companion object {
        val currentMode: TestDataManagerMode
            get() = currentModeOrNull ?: CHECK

        /**
         * The mode requested by `checkTestData` or `updateTestData`, or `null` in a plain test run (`test` task, IDE gutter).
         */
        val currentModeOrNull: TestDataManagerMode?
            get() = when (System.getProperty(TEST_DATA_MANAGER_OPTIONS_MODE)?.lowercase()) {
                "check" -> CHECK
                "update" -> UPDATE
                else -> null
            }

        val isUnderTeamCity: Boolean
            get() = isUnderTeamCityOverride ?: (System.getenv("TEAMCITY_VERSION") != null)

        @get:TestOnly
        @set:TestOnly
        internal var isUnderTeamCityOverride: Boolean?
            get() = isUnderTeamCityOverrideThreadLocal.get()
            set(value) = isUnderTeamCityOverrideThreadLocal.set(value)

        private val isUnderTeamCityOverrideThreadLocal = ThreadLocal<Boolean?>()

        /**
         * Whether [CHECK] was requested explicitly (by `checkTestData`), as opposed to the [CHECK] fallback
         * of [currentMode] in plain test runs, where the mode is not set at all.
         */
        internal val isExplicitCheck: Boolean
            get() = isExplicitCheckOverride ?: (currentModeOrNull == CHECK)

        @get:TestOnly
        @set:TestOnly
        internal var isExplicitCheckOverride: Boolean?
            get() = isExplicitCheckOverrideThreadLocal.get()
            set(value) = isExplicitCheckOverrideThreadLocal.set(value)

        private val isExplicitCheckOverrideThreadLocal = ThreadLocal<Boolean?>()

        /**
         * Whether [UPDATE] was requested explicitly (by `updateTestData`). An assertion it makes in [CHECK] mode, e.g., of a muted test,
         * is read-only, as under `checkTestData`.
         */
        internal val isExplicitUpdate: Boolean
            get() = isExplicitUpdateOverride ?: (currentModeOrNull == UPDATE)

        @get:TestOnly
        @set:TestOnly
        internal var isExplicitUpdateOverride: Boolean?
            get() = isExplicitUpdateOverrideThreadLocal.get()
            set(value) = isExplicitUpdateOverrideThreadLocal.set(value)

        private val isExplicitUpdateOverrideThreadLocal = ThreadLocal<Boolean?>()

        val isUnderIde: Boolean
            get() = System.getProperty("idea.active") != null
    }
}
