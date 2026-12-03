/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.utils

import org.jetbrains.kotlin.codeMetaInfo.model.CodeMetaInfo
import org.jetbrains.kotlin.codeMetaInfo.model.ParsedCodeMetaInfo
import org.jetbrains.kotlin.test.model.TestFile
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.AdditionalMetaInfoProcessor
import org.jetbrains.kotlin.test.services.TestServices

/**
 * Maintains the attributes of meta infos that tell which of the three test modes (e.g., parse trees) report the meta info.
 * A meta info without such attributes is reported in all the modes.
 */
abstract class AbstractThreeAttributesMetaInfoProcessor(testServices: TestServices) : AdditionalMetaInfoProcessor(testServices) {
    protected abstract val firstAttribute: String
    protected abstract val secondAttribute: String
    protected abstract val thirdAttribute: String

    protected abstract fun processorEnabled(module: TestModule): Boolean

    /** The attribute of the mode the test is run in: one of [firstAttribute], [secondAttribute] and [thirdAttribute]. */
    protected abstract fun currentAttribute(module: TestModule): String

    override fun processMetaInfos(module: TestModule, file: TestFile) {
        /*
         * A meta info existed in the test data for the set of modes E (all the modes if it has no attributes).
         * The current mode is C:
         * ┌───────────────┬───────────────────────────┬─────────────────────────────┐
         * │               │ reported                  │ not reported                │
         * ├───────────────┼───────────────────────────┼─────────────────────────────┤
         * │ existed for E │ E + C                     │ E - C (removed if empty)    │
         * │ not existed   │ all the modes             │ nothing                     │
         * └───────────────┴───────────────────────────┴─────────────────────────────┘
         * The set of all the modes is rendered without attributes.
         */
        if (!processorEnabled(module)) return
        val allFlags = listOf(firstAttribute, secondAttribute, thirdAttribute)
        val currentFlag = currentAttribute(module)
        require(currentFlag in allFlags) { "Unknown attribute: $currentFlag" }

        val matchedExistedInfos = mutableSetOf<ParsedCodeMetaInfo>()
        val matchedReportedInfos = mutableSetOf<CodeMetaInfo>()
        val allReportedInfos = globalMetadataInfoHandler.getReportedMetaInfosForFile(file)
        for ([_, reportedInfos] in allReportedInfos.groupBy { Triple(it.start, it.end, it.tag) }) {
            val existedInfos = globalMetadataInfoHandler.getExistingMetaInfosForActualMetadata(file, reportedInfos.first())
            for ([reportedInfo, existedInfo] in reportedInfos.zip(existedInfos)) {
                matchedExistedInfos += existedInfo
                matchedReportedInfos += reportedInfo
                if (currentFlag !in reportedInfo.attributes) continue
                val existedFlags = allFlags.filter { it in existedInfo.attributes }
                // The meta info existed for all the modes, including the current one
                if (existedFlags.isEmpty()) {
                    reportedInfo.attributes.remove(currentFlag)
                    continue
                }
                val newFlags = allFlags.filter { it == currentFlag || it in existedFlags }
                reportedInfo.attributes.replaceFlags(allFlags, newFlags.takeIf { it.size < allFlags.size }.orEmpty())
            }
        }

        if (allReportedInfos.size != matchedReportedInfos.size) {
            for (info in allReportedInfos) {
                if (info !in matchedReportedInfos) {
                    info.attributes.remove(currentFlag)
                }
            }
        }

        val allExistedInfos = globalMetadataInfoHandler.getExistingMetaInfosForFile(file)
        if (allExistedInfos.size == matchedExistedInfos.size) return

        val newInfos = allExistedInfos.mapNotNull {
            if (it in matchedExistedInfos) return@mapNotNull null
            val existedFlags = allFlags.filter { flag -> flag in it.attributes }.ifEmpty { allFlags }
            val newFlags = existedFlags - currentFlag
            if (newFlags.isEmpty()) return@mapNotNull null
            it.copy().apply {
                if (newFlags.size != existedFlags.size) {
                    attributes.replaceFlags(allFlags, newFlags)
                }
            }
        }
        globalMetadataInfoHandler.addMetadataInfosForFile(file, newInfos)
    }

    /** Replaces the [allFlags] among the attributes with [newFlags], keeping the position of the first of them. */
    private fun MutableList<String>.replaceFlags(allFlags: List<String>, newFlags: List<String>) {
        val index = indexOfFirst { it in allFlags }.takeIf { it >= 0 } ?: size
        removeAll(allFlags)
        addAll(index.coerceAtMost(size), newFlags)
    }
}
