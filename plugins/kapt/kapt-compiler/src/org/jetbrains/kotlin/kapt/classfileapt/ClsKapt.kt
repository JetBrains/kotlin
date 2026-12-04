/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import org.jetbrains.kotlin.kapt.base.KaptFlag
import org.jetbrains.kotlin.kapt.base.KaptOptions
import org.jetbrains.kotlin.kapt.base.ProcessorLoaderImpl
import org.jetbrains.kotlin.kapt.base.incremental.IncrementalProcessor
import org.jetbrains.kotlin.kapt.base.logString
import org.jetbrains.kotlin.kapt.base.util.KaptBaseError
import org.jetbrains.kotlin.kapt.base.util.KaptLogger
import org.jetbrains.kotlin.kapt.base.util.WriterBackedKaptLogger
import org.jetbrains.kotlin.kapt.base.util.doOpenInternalPackagesIfRequired
import org.jetbrains.kotlin.kapt.base.util.findClassLoaderWithJavac
import org.jetbrains.kotlin.kapt.base.util.info
import org.jetbrains.kotlin.kapt.base.util.runMemoryLeakDetection
import java.io.File

/**
 * Annotation processing over the stub task's classfiles and origin files, without javac. [kapt] is the kapt task's entry, called by the
 * Gradle worker instead of `org.jetbrains.kotlin.kapt.base.Kapt.kapt` when the classfile flag is set; it loads the processors as that
 * entry does. The compiler's apt mode calls [process].
 */
object ClsKapt {
    @JvmStatic
    @Suppress("unused")
    fun kapt(options: KaptOptions): Boolean {
        // As `Kapt.kapt`: the processors' parent class loader is javac's, and processors run in a JVM with javac's packages opened.
        doOpenInternalPackagesIfRequired()
        val logger = WriterBackedKaptLogger(options[KaptFlag.VERBOSE])
        logger.info { options.logString("annotation processing over classfiles") }

        ProcessorLoaderImpl(options, logger).use { processorLoader ->
            val processors = processorLoader.loadProcessors(findClassLoaderWithJavac())
            process(options, logger, processors.processors, jdkHome = null)
            runMemoryLeakDetection(options, processors, logger)
        }
        return true
    }

    /**
     * Runs [processors] over the model of the classfiles in [KaptOptions.incrementalDataOutputDir], the origin files in
     * [KaptOptions.stubsOutputDir], the compile classpath and the JDK of [jdkHome] (the running JVM's if null). Throws [KaptBaseError] as
     * javac's processing does: [KaptBaseError.Kind.ERROR_RAISED] if a processor reported an error, [KaptBaseError.Kind.EXCEPTION] if one
     * threw.
     */
    fun process(options: KaptOptions, logger: KaptLogger, processors: List<IncrementalProcessor>, jdkHome: File?) {
        if (processors.isEmpty()) return
        val start = System.currentTimeMillis()
        val succeeded = ClsEnv(options, jdkHome).use { env ->
            try {
                ClsRunner(options, logger, env).run(processors, env.sourceRoots)
            } catch (e: Throwable) {
                throw KaptBaseError(KaptBaseError.Kind.EXCEPTION, e)
            }
        }
        logger.info { "Classfile annotation processing took ${System.currentTimeMillis() - start} ms" }
        if (!succeeded) throw KaptBaseError(KaptBaseError.Kind.ERROR_RAISED)
    }
}
