/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.code.review

class AgentInfo(val name: String, val model: String, val effort: String)

interface Agent {
    sealed class AuthMethod {
        /**
         * Use the authentication configured for the agent locally.
         */
        object LocalConfiguration : AuthMethod()

        /**
         * Run the agent with `air agents run`, which provides the authentication.
         * See https://www.jetbrains.com/help/air/cli-agents.html.
         */
        class JetBrainsAirRun(val binary: String) : AuthMethod()

        /**
         * Run the agent with `central run`, which provides the authentication.
         * See https://www.jetbrains.com/help/central-cli/cli-agents.html.
         *
         * The Central CLI has been replaced by the Air CLI (see [JetBrainsAirRun]);
         * this method is kept for compatibility with the older setups.
         */
        class JetBrainsCentralRun(val binary: String) : AuthMethod()
    }

    val info: AgentInfo

    suspend fun checkRule(
        rule: CodeRule,
        changedFiles: List<GitDiff.ChangedFile>,
        diffOrigin: GitDiff.Origin,
    ): AgentResult
}

class AgentConfiguration(
    val authMethod: Agent.AuthMethod = Agent.AuthMethod.LocalConfiguration,
    val model: String? = null,
    val effort: String? = null,
) {
    companion object {

        fun fromSystemProperties(): AgentConfiguration {
            val jetbrainsAirBinary = System.getProperty("kotlin.autoCodeReview.useJetBrainsAirCLI")
            val jetbrainsCentralBinary = System.getProperty("kotlin.autoCodeReview.useJetBrainsCentralCLI")

            return AgentConfiguration(
                authMethod = when {
                    jetbrainsAirBinary != null -> Agent.AuthMethod.JetBrainsAirRun(jetbrainsAirBinary)
                    jetbrainsCentralBinary != null -> Agent.AuthMethod.JetBrainsCentralRun(jetbrainsCentralBinary)
                    else -> Agent.AuthMethod.LocalConfiguration
                },
                model = System.getProperty("kotlin.autoCodeReview.model"),
                effort = System.getProperty("kotlin.autoCodeReview.effort"),
            )
        }
    }
}
