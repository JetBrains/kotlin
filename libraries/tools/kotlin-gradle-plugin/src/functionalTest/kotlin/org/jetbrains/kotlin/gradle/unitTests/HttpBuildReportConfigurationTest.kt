/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.jetbrains.kotlin.build.report.statistics.HttpReportParameters
import org.jetbrains.kotlin.gradle.plugin.extraProperties
import org.jetbrains.kotlin.gradle.report.BuildMetricsService
import org.jetbrains.kotlin.gradle.util.buildProjectWithJvm
import kotlin.test.Test
import kotlin.test.assertEquals

class HttpBuildReportConfigurationTest {
    @Test
    fun `user and password are not mixed up`() {
        val project = buildProjectWithJvm(preApplyCode = {
            extraProperties.set("kotlin.build.report.output", "http")
            extraProperties.set("kotlin.build.report.http.url", "http://localhost")
            extraProperties.set("kotlin.build.report.http.user", "test-user")
            extraProperties.set("kotlin.build.report.http.password", "test-password")
        })

        val parameters = project.gradle.sharedServices.registrations
            .map { it.parameters }
            .filterIsInstance<BuildMetricsService.Parameters>()
            .single()

        assertEquals(
            HttpReportParameters(url = "http://localhost", user = "test-user", password = "test-password"),
            parameters.httpParameters.get(),
        )
    }
}
