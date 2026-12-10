/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreApplicationEnvironment
import org.jetbrains.kotlin.test.services.ApplicationDisposableProvider
import org.junit.platform.launcher.LauncherSession
import org.junit.platform.launcher.LauncherSessionListener

/**
 * Disposes [ROOT_DISPOSABLE] and the shared application environment when the launcher session is closed.
 *
 * A session can execute several test plans, like the groups of the test data manager. [ROOT_DISPOSABLE] can't be
 * re-created, so it has to live until the last of them is over.
 */
class ApplicationEnvironmentDisposer : LauncherSessionListener {
    companion object {
        val ROOT_DISPOSABLE: Disposable = Disposer.newDisposable("${ApplicationEnvironmentDisposer::class.simpleName}.ROOT_DISPOSABLE")
    }

    @OptIn(CoreEnvironmentDeprecation::class)
    override fun launcherSessionClosed(session: LauncherSession) {
        KotlinCoreApplicationEnvironment.disposeApplicationEnvironment()
        Disposer.dispose(ROOT_DISPOSABLE)
        KotlinCoreApplicationEnvironment.resetApplicationManager()
    }
}

class ExecutionListenerBasedDisposableProvider : ApplicationDisposableProvider() {
    override fun getApplicationRootDisposable(): Disposable {
        return ApplicationEnvironmentDisposer.ROOT_DISPOSABLE
    }
}

/**
 * Keeps the shared application environment alive until [parentDisposable] is disposed.
 *
 * `KotlinCoreEnvironment` counts live projects and disposes the environment when the count drops to zero, see
 * `KotlinCoreEnvironment.getOrCreateApplicationEnvironment`. The pin counts as one more project, so the environment
 * survives while test projects come and go. `KotlinCoreEnvironment.disposeApplicationEnvironment()` still disposes it.
 *
 * The pin is not related to [ApplicationEnvironmentDisposer.ROOT_DISPOSABLE]. That disposable never holds the
 * environment. It only owns caches and services which live until the end of the launcher session.
 *
 * The pin creates the environment in the unit-test mode, like the test infrastructure does. The first creator fixes the
 * mode for as long as the environment lives.
 */
@OptIn(CoreEnvironmentDeprecation::class)
fun pinApplicationEnvironment(parentDisposable: Disposable) {
    KotlinCoreApplicationEnvironment.getOrCreateApplicationEnvironment(parentDisposable)
}
