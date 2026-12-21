plugins {
    id("java-flight-recorder")
}

val pluginBuildDir = "test-inputs-check"
val testInputsCheck = extensions.create<TestInputsCheckExtension>("testInputsCheck")
val checkEnabled = kotlinBuildProperties.booleanProperty("test.instrumenter.inputs.check.enabled", defaultValue = true)

tasks.withType<Test>().configureEach {
    val test = this
    configureTestTask(test)
}

afterEvaluate {
    tasks.withType<Test>().names.forEach { testName ->
        val test = tasks.named<Test>(testName)
        configureCheckTestInputsTask(test)
    }
}

fun configureTestTask(test: Test) {
    val checkEnabled = checkEnabled
    val declaredInputsFile = layout.buildDirectory.file("$pluginBuildDir/declared-inputs-for-${test.name}.txt")

    test.addLazyBooleanSystemProperty(checkEnabled, "test.instrumenter.inputs.check.enabled")
    test.addAbsoluteFileProperty(declaredInputsFile, "test.instrumenter.declared.inputs.file")
    test.addAbsoluteDirectoryProperty(layout.settingsDirectory, "test.instrumenter.root.dir")
    test.addAbsoluteDirectoryProperty(layout.buildDirectory, "test.instrumenter.build.dir")
    test.addLazyBooleanSystemProperty(testInputsCheck.failFast, "test.instrumenter.fail.fast")

    test.doFirst {
        if (checkEnabled.get()) {
            declaredInputsFile.get().asFile.apply {
                parentFile.mkdirs()
                writeText(expandSymlinks(inputs.files.asFileTree).joinToString("\n"))
            }
        }
    }
}

fun configureCheckTestInputsTask(test: TaskProvider<Test>) {
    val checkEnabled = checkEnabled
    val undeclaredInputsFile = layout.buildDirectory.file("$pluginBuildDir/undeclared-inputs-for-${test.name}.txt")
    val verificationTasksDisabled = kotlinBuildProperties.verificationTasksDisabled

    val checkTestInputs = tasks.register<CheckTestInputs>("checkInputsFor${test.name.capitalize()}") {
        this.group = "verification"
        this.description = "Check undeclared inputs from task ${test.name}"
        this.jfrFile.from(test.map { it.javaFlightRecorder.jfrFile })
        this.undeclaredInputsFile.set(undeclaredInputsFile)
        this.teamcityBuild.value(kotlinBuildProperties.isTeamcityBuild).finalizeValue()

        onlyIf("test.instrumenter.inputs.check.enabled == true") { checkEnabled.get() }
        onlyIf("kotlin.build.disable.verification.tasks == false") { !verificationTasksDisabled.get() }
        onlyIf("JFR file exists") { this.jfrFile.singleFile.exists() }
    }

    test.configure {
        if (enabled && !inputs.sourceFiles.isEmpty) {
            finalizedBy(checkTestInputs)
        }
    }
}
