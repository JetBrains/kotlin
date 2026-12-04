/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("unused")

package kotlin.script.experimental.jvm

import kotlin.reflect.KClass
import kotlin.script.experimental.api.EvaluationResult
import kotlin.script.experimental.api.ScriptEvaluationConfiguration
import kotlin.script.experimental.api.ScriptEvaluationConfigurationKeys
import kotlin.script.experimental.api.hostConfiguration
import kotlin.script.experimental.host.ScriptingHostConfiguration
import kotlin.script.experimental.util.PropertiesCollection

interface JvmScriptEvaluationConfigurationKeys

open class JvmScriptEvaluationConfigurationBuilder : PropertiesCollection.Builder(), JvmScriptEvaluationConfigurationKeys {

    companion object : JvmScriptEvaluationConfigurationBuilder()
}

/**
 * The base classloader to use for script classes loading
 */
val JvmScriptEvaluationConfigurationKeys.baseClassLoader: PropertiesCollection.Key<ClassLoader?> by PropertiesCollection.key<ClassLoader?>(
    {
        get(ScriptEvaluationConfiguration.hostConfiguration)?.get(ScriptingHostConfiguration.jvm.baseClassLoader)
            ?: Thread.currentThread().contextClassLoader
    },
    isTransient = true
)

/**
 * Classloader of the last snippet (supposed to be used in REPL)
 */
val JvmScriptEvaluationConfigurationKeys.lastSnippetClassLoader: PropertiesCollection.Key<ClassLoader?> by PropertiesCollection.key<ClassLoader?>(isTransient = true)

/**
 * Load script dependencies before evaluation, true by default
 * If false, it is assumed that the all dependencies will be provided via baseClassLoader
 */
val JvmScriptEvaluationConfigurationKeys.loadDependencies: PropertiesCollection.Key<Boolean> by PropertiesCollection.key<Boolean>(true)

/**
 * Arguments of the main call, if script is executed via its main method
 */
val JvmScriptEvaluationConfigurationKeys.mainArguments: PropertiesCollection.Key<Array<out String>> by PropertiesCollection.key<Array<out String>>()

internal val JvmScriptEvaluationConfigurationKeys.actualClassLoader: PropertiesCollection.Key<ClassLoader?> by PropertiesCollection.key<ClassLoader?>(isTransient = true)

internal val JvmScriptEvaluationConfigurationKeys.scriptsInstancesSharingMap: PropertiesCollection.Key<MutableMap<KClass<*>, EvaluationResult>> by PropertiesCollection.key<MutableMap<KClass<*>, EvaluationResult>>(
    isTransient = true
)

val ScriptEvaluationConfigurationKeys.jvm get() = JvmScriptEvaluationConfigurationBuilder()
