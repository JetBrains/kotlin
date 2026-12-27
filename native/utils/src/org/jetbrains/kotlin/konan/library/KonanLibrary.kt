package org.jetbrains.kotlin.konan.library

import org.jetbrains.kotlin.io.propertyList
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.commonizerNativeTargets
import org.jetbrains.kotlin.library.nativeTargets

const val KLIB_PROPERTY_LINKED_OPTS = "linkerOpts"
const val KLIB_PROPERTY_INCLUDED_HEADERS = "includedHeaders"
const val KLIB_PROPERTY_SDK_REQUIREMENTS = "sdk_requirements"
const val KLIB_PROPERTY_SDK_PROVIDERS = "sdk_providers"

val KotlinLibrary.includedHeaders
    get() = manifestProperties.propertyList(KLIB_PROPERTY_INCLUDED_HEADERS, escapeInQuotes = true)

val KotlinLibrary.supportedTargetList: List<String>
    get() = commonizerNativeTargets?.takeIf(Collection<String>::isNotEmpty) ?: nativeTargets

val KotlinLibrary.linkerOpts: List<String>
    get() = manifestProperties.propertyList(KLIB_PROPERTY_LINKED_OPTS, escapeInQuotes = true)
