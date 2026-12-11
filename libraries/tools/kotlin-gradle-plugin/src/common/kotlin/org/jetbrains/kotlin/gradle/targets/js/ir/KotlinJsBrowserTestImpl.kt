/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.ir

import org.gradle.api.Action
import org.gradle.api.NamedDomainObjectSet
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.*
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.reportDiagnostic
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinBrowserTestRunnerDsl
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsBrowserTestDsl
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsTestsLocation
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinDefaultJsTestLocation
import org.jetbrains.kotlin.gradle.targets.js.testing.locateOrRegisterBrowserTestBundleTask
import org.jetbrains.kotlin.gradle.targets.js.testing.locateOrRegisterEsmBundleKotlinJsTestsTask
import org.jetbrains.kotlin.gradle.targets.wasm.internal.isWasm
import org.jetbrains.kotlin.gradle.utils.directoryProperty
import org.jetbrains.kotlin.gradle.utils.listProperty
import org.jetbrains.kotlin.gradle.utils.property
import org.jetbrains.kotlin.gradle.utils.propertyWithConvention
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal abstract class KotlinBrowserTestRunner(
    private val name: String,
    objects: ObjectFactory,
) : KotlinBrowserTestRunnerDsl {
    override fun getName(): String = name

    override val testsLocation: Property<KotlinJsTestsLocation> = objects.property()
    override val headless: Property<Boolean> = objects.property()
    override val timeout: Property<Duration> = objects.property()
    override val launchArgs: ListProperty<String> = objects.listProperty()
    override val customBrowserExecutable: RegularFileProperty = objects.fileProperty()
    override val launchEnvironmentVariables: MapProperty<String, String> = objects.mapProperty(String::class.java, String::class.java)
    override val browserDataDir: DirectoryProperty = objects.directoryProperty()
}

internal class KotlinChromiumTestRunner(
    name: String,
    objects: ObjectFactory,
) : KotlinBrowserTestRunner(name, objects), KotlinJsBrowserTestDsl.ChromiumTestRunnerDsl

internal class KotlinFirefoxTestRunner(
    name: String,
    objects: ObjectFactory,
) : KotlinBrowserTestRunner(name, objects), KotlinJsBrowserTestDsl.FirefoxTestRunnerDsl

internal class KotlinWebkitTestRunner(
    name: String,
    objects: ObjectFactory,
) : KotlinBrowserTestRunner(name, objects), KotlinJsBrowserTestDsl.WebkitTestRunnerDsl

internal fun ObjectFactory.createKotlinJsBrowserTestImpl(
    testCompilation: KotlinJsIrCompilation,
) = newInstance(KotlinJsBrowserTestImpl::class.java, testCompilation)

internal abstract class KotlinJsBrowserTestImpl
@Inject constructor(
    testCompilation: KotlinJsIrCompilation,
    private val objects: ObjectFactory,
    private val providers: ProviderFactory,
) : KotlinJsBrowserTestDsl {

    private val project = testCompilation.project

    internal fun setUpDefaultBrowserRunner() {
        chromium("chromium")
    }

    override val browserRunners: NamedDomainObjectSet<KotlinBrowserTestRunnerDsl> =
        objects.namedDomainObjectSet(KotlinBrowserTestRunnerDsl::class.java).apply {
            configureEach { runner ->
                reportIfUnknownType(runner)
                connectTopLevelConfigDslWithBrowserTestDsl(runner)
            }
        }

    private fun reportIfUnknownType(runner: KotlinBrowserTestRunnerDsl) {
        if (runner is KotlinBrowserTestRunner) return

        project.reportDiagnostic(
            KotlinToolingDiagnostics.UnsupportedJsBrowserTestRunnerType(
                runnerName = runner.name,
                runnerType = runner.javaClass.name,
            )
        )
    }

    @Deprecated(
        "Use 'browserRunners' instead.",
        replaceWith = ReplaceWith("browserRunners"),
    )
    override val allBrowserRunners: Provider<Map<String, KotlinBrowserTestRunnerDsl>> = providers.provider {
        browserRunners.asMap
    }

    override val defaultTestsLocationProvider: Provider<KotlinDefaultJsTestLocation> =
        testCompilation.registerTestLocations()

    val chromiumRunners: NamedDomainObjectSet<KotlinChromiumTestRunner> = browserRunners.withType(KotlinChromiumTestRunner::class.java)
    override fun chromium(
        name: String,
        body: Action<KotlinJsBrowserTestDsl.ChromiumTestRunnerDsl>,
    ) {
        getOrCreateRunner(name) { KotlinChromiumTestRunner(name, objects) }?.let(body::execute)
    }

    val firefoxRunners: NamedDomainObjectSet<KotlinFirefoxTestRunner> = browserRunners.withType(KotlinFirefoxTestRunner::class.java)
    override fun firefox(
        name: String,
        body: Action<KotlinJsBrowserTestDsl.FirefoxTestRunnerDsl>,
    ) {
        getOrCreateRunner(name) { KotlinFirefoxTestRunner(name, objects) }?.let(body::execute)
    }

    val webkitRunners: NamedDomainObjectSet<KotlinWebkitTestRunner> = browserRunners.withType(KotlinWebkitTestRunner::class.java)
    override fun webkit(
        name: String,
        body: Action<KotlinJsBrowserTestDsl.WebkitTestRunnerDsl>,
    ) {
        getOrCreateRunner(name) { KotlinWebkitTestRunner(name, objects) }?.let(body::execute)
    }

    private inline fun <reified T : KotlinBrowserTestRunner> getOrCreateRunner(
        name: String,
        create: () -> T,
    ): T? {
        val existing = browserRunners.findByName(name)
        if (existing != null) {
            if (existing is T) return existing
            project.reportDiagnostic(
                KotlinToolingDiagnostics.ConflictingJsBrowserTestRunnerName(
                    runnerName = name
                )
            )
            return null
        }
        val runner = create()
        browserRunners.add(runner)
        return runner
    }

    override val testsLocation: Property<KotlinJsTestsLocation> =
        objects.propertyWithConvention<KotlinJsTestsLocation>(defaultTestsLocationProvider)

    override val headless: Property<Boolean> = objects.propertyWithConvention<Boolean>(DEFAULT_HEADLESS)

    override val timeout: Property<Duration> = objects.propertyWithConvention<Duration>(30L.seconds)

    private fun connectTopLevelConfigDslWithBrowserTestDsl(browserLevelDsl: KotlinBrowserTestRunnerDsl) {
        browserLevelDsl.testsLocation.convention(testsLocation)
        browserLevelDsl.headless.convention(headless)
        browserLevelDsl.timeout.convention(timeout)
        browserLevelDsl.launchEnvironmentVariables.convention(launchEnvironmentVariables)
    }

    private fun KotlinJsIrCompilation.registerTestLocations(): Provider<KotlinDefaultJsTestLocation> {
        return when {
            target.isWasm -> locateOrRegisterEsmBundleKotlinJsTestsTask().map { it.kotlinJsTestLocation }
            else -> locateOrRegisterBrowserTestBundleTask {
                // enabled when at least one browser runner is enabled. So the user has an intention to test via the browser pipeline.
                browserRunnersDeclared.set(providers.provider { browserRunners.isNotEmpty() })
            }.map { it.kotlinJsTestLocation }
        }
    }

    internal companion object {
        internal const val DEFAULT_HEADLESS: Boolean = true
    }
}
