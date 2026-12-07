/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.mpp

import org.gradle.jvm.tasks.Jar
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.testbase.GradleTest
import org.jetbrains.kotlin.gradle.testbase.KGPBaseTest
import org.jetbrains.kotlin.gradle.testbase.MppGradlePluginTests
import org.jetbrains.kotlin.gradle.testbase.addKgpToBuildScriptCompilationClasspath
import org.jetbrains.kotlin.gradle.testbase.addPublishedProjectToRepositories
import org.jetbrains.kotlin.gradle.testbase.applyMultiplatform
import org.jetbrains.kotlin.gradle.testbase.build
import org.jetbrains.kotlin.gradle.testbase.buildScriptInjection
import org.jetbrains.kotlin.gradle.testbase.compileSource
import org.jetbrains.kotlin.gradle.testbase.project
import org.jetbrains.kotlin.gradle.testbase.publish
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle

@MppGradlePluginTests
@MustRunOnChangesInGradle
class MppJvmMultiReleaseJarIT : KGPBaseTest() {

    @GradleTest
    fun `jvm consumption - MR jar`(version: GradleVersion) {
        val producer = project(
            "empty",
            version,
        ) {
            addKgpToBuildScriptCompilationClasspath()
            buildScriptInjection {
                project.applyMultiplatform {
                    jvm {
                        project.tasks.named(artifactsTaskName, Jar::class.java) {
                            it.manifest {
                                it.attributes(mapOf("Multi-Release" to true))
                            }
                            it.rename(".*module-info.class.*", "META-INF/versions/9/module-info.class")
                        }
                        compilations.getByName("main").compileJavaTaskProvider?.configure {
                            it.sourceCompatibility = "9"
                            it.targetCompatibility = "9"
                        }
                        compilerOptions {
                            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_9)
                        }
                    }
                    val jvmSources = project.layout.projectDirectory.file("src/jvmMain/java").asFile
                    jvmSources.mkdirs()
                    val producer = jvmSources.resolve("producer/Producer.java")
                    producer.parentFile.mkdirs()
                    producer.writeText(
                        """
                        package producer;
                        
                        public class Producer { }
                    """.trimIndent()
                    )
                    val moduleInfo = jvmSources.resolve("module-info.java")
                    moduleInfo.parentFile.mkdirs()
                    moduleInfo.writeText(
                        """
                            module producer {
                                requires transitive kotlin.stdlib;
                                
                                exports producer;
                            }
                        """.trimIndent()
                    )
                }
            }
        }.publish()

        project("empty", version) {
            addKgpToBuildScriptCompilationClasspath()
            addPublishedProjectToRepositories(producer)
            buildScriptInjection {
                project.applyMultiplatform {
                    jvm {
                        compilations.getByName("main").compileJavaTaskProvider?.configure {
                            it.sourceCompatibility = "9"
                            it.targetCompatibility = "9"
                        }
                        compilerOptions {
                            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_9)
                        }
                    }
                    val jvmSources = project.layout.projectDirectory.file("src/jvmMain/kotlin").asFile
                    jvmSources.mkdirs()

                    val moduleInfo = jvmSources.resolve("module-info.java")
                    moduleInfo.parentFile.mkdirs()
                    moduleInfo.writeText(
                        """
                            module consumer {
                                requires transitive kotlin.stdlib;
                                requires producer;
                            }
                        """.trimIndent()
                    )

                    sourceSets.jvmMain.get().compileSource(
                        """
                        fun consume() {
                            producer.Producer()
                        }
                    """.trimIndent()
                    )

                    sourceSets.commonMain.get().dependencies {
                        implementation(producer.rootCoordinate)
                    }
                }
            }

            build("assemble")
        }
    }
}
