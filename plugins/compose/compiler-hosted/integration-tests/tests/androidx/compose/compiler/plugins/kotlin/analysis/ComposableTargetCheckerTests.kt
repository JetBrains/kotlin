/*
 * Copyright 2021 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package androidx.compose.compiler.plugins.kotlin.analysis

import androidx.compose.compiler.plugins.kotlin.AbstractComposeDiagnosticsTest
import androidx.compose.compiler.plugins.kotlin.Classpath
import androidx.compose.compiler.plugins.kotlin.facade.SourceFile
import org.intellij.lang.annotations.Language
import org.jetbrains.kotlin.backend.common.output.OutputFile
import org.jetbrains.kotlin.utils.FileUtilKt
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ComposableTargetCheckerTests : AbstractComposeDiagnosticsTest() {
    @Test
    fun testExplicitTargetAnnotations() = check(
        """
        import androidx.compose.runtime.*

        @Composable
        @ComposableTarget("a")
        fun A() {
          B()
        }

        @Composable
        @ComposableTarget("a")
        fun B() { }

        @Composable
        @ComposableTarget("a")
        fun C() {
          B()
        }
        """
    )

    @Test
    fun testInferredTargets() = check(
        """
        import androidx.compose.runtime.*

        @Composable
        fun A() {
          N()
        }

        @Composable
        fun B() {
          N()
        }

        @Composable
        fun C() {
          A()
          B()
        }

        @Composable
        @ComposableTarget("N")
        fun N() { }
        """
    )

    @Test
    fun testInferBoundContainer() = check(
        """
        import androidx.compose.runtime.*

        @Composable
        fun Wrapper(content: @Composable ()->Unit) {
            N()
            content()
        }

        @Composable
        fun A() {
          Wrapper {
              B()
          }
        }

        @Composable
        fun B() {
           N()
        }

        @Composable
        @ComposableTarget("N")
        fun N() {}
        """
    )

    @Test
    fun testInferGenericContainer() = check(
        """
        import androidx.compose.runtime.*

        @Composable
        fun Wrapper(content: @Composable () -> Unit) {
            content()
        }

        @Composable
        fun WI(content: @Composable () -> Unit) {
            Wrapper(content)
        }

        @Composable
        fun ANW() {
          Wrapper {
              BN()
          }
        }

        @Composable
        fun ANW_I() {
          WI {
            BN()
          }
        }

        @Composable
        fun BN() {
           N()
        }

        @Composable
        @ComposableTarget("N")
        fun N() {}

        @Composable
        fun AMW() {
          Wrapper {
              BM()
          }
        }

        @Composable
        fun AMW_I() {
          WI {
            BM()
          }
        }

        @Composable
        fun BM() {
           M()
        }

        @Composable
        @ComposableTarget("M")
        fun M() {}
        """
    )

    @Test
    fun testReportExplicitFailure() = check(
        """
        import androidx.compose.runtime.*

        @Composable
        @ComposableTarget("N")
        fun T() {
            <!COMPOSE_APPLIER_CALL_MISMATCH!>M<!>()
        }

        @Composable
        @ComposableTarget("M")
        fun M() {}
        """
    )

    @Test
    fun testReportDisagreementFailure() = check(
        """
        import androidx.compose.runtime.*

        @Composable
        fun T() {
            N()
            <!COMPOSE_APPLIER_CALL_MISMATCH!>M<!>()
        }

        @Composable
        @ComposableTarget("N")
        fun N() {}

        @Composable
        @ComposableTarget("M")
        fun M() {}
        """
    )

    @Test
    fun testReportFailureOnGenericAndQualifiedCalls() = check(
        """
        import androidx.compose.runtime.*

        @Composable
        @ComposableTarget("N")
        fun T() {
            <!COMPOSE_APPLIER_CALL_MISMATCH!>G<!><Int>()
            O.<!COMPOSE_APPLIER_CALL_MISMATCH!>M<!>()
        }

        @Composable
        @ComposableTarget("M")
        fun <X> G() {}

        object O {
            @Composable
            @ComposableTarget("M")
            fun M() {}
        }
        """
    )

    @Test
    fun testGenericDisagreement() = check(
        """
        import androidx.compose.runtime.*

        @Composable
        fun W(content: @Composable () -> Unit) { content() }

        @Composable
        @ComposableTarget("N")
        fun N() {}

        @Composable
        @ComposableTarget("M")
        fun M() {}

        @Composable
        fun T() {
            W {
                N()
            }
            W {
                ${"<!COMPOSE_APPLIER_CALL_MISMATCH!>"}M${"<!>"}()
            }
        }
        """
    )

    @Test
    fun testFunInterfaceInference() = check(
        """
        import androidx.compose.runtime.*

        @Composable
        fun W(content: @Composable () -> Unit) { content() }

        @Composable
        @ComposableTarget("N")
        fun N() {}

        @Composable
        @ComposableTarget("M")
        fun M() {}

        fun interface CustomComposable {
          @Composable
          fun call()
        }

        @Composable
        fun OpenCustom(content: CustomComposable) {
          content.call()
        }

        @Composable
        fun ClosedCustom(content: CustomComposable) {
          N()
          content.call()
        }

        @Composable
        fun UseOpen() {
          N()
          OpenCustom {
            N()
          }
        }

        @Composable
        fun UseClosed() {
          N()
          ClosedCustom {
            N()
          }
        }

        @Composable
        fun OpenDisagree() {
          OpenCustom {
            N()
          }
          <!COMPOSE_APPLIER_CALL_MISMATCH!>M<!>()
        }

        @Composable
        fun ClosedDisagree() {
          ClosedCustom {
            N()
            <!COMPOSE_APPLIER_CALL_MISMATCH!>M<!>()
          }
          <!COMPOSE_APPLIER_CALL_MISMATCH!>M<!>()
        }
        """
    )

    @Test
    fun testFileScopeTargetDeclaration() = check(
        """
        @file:ComposableTarget("N")

        import androidx.compose.runtime.Composable
        import androidx.compose.runtime.ComposableTarget

        @Composable @ComposableTarget("N") fun N() {}
        @Composable @ComposableTarget("M") fun M() {}

        @Composable
        fun AssumesN() {
            <!COMPOSE_APPLIER_CALL_MISMATCH!>M<!>()
        }
        """
    )

    @Test
    fun testTargetMarker() = check(
        """
        import androidx.compose.runtime.Composable
        import androidx.compose.runtime.ComposableTarget
        import androidx.compose.runtime.ComposableTargetMarker

        @Retention(AnnotationRetention.BINARY)
        @ComposableTargetMarker(description = "N")
        @Target(
            AnnotationTarget.FILE,
            AnnotationTarget.FUNCTION,
            AnnotationTarget.PROPERTY_GETTER,
            AnnotationTarget.TYPE,
            AnnotationTarget.TYPE_PARAMETER,
        )
        annotation class NComposable()

        @Composable @ComposableTarget("M") fun M() {}

        @Composable
        @NComposable
        fun AssumesN() {
            <!COMPOSE_APPLIER_CALL_MISMATCH!>M<!>()
        }
        """
    )

    @Test
    fun testFileScopeTargetMarker() = check(
        """
        @file: NComposable

        import androidx.compose.runtime.Composable
        import androidx.compose.runtime.ComposableTarget
        import androidx.compose.runtime.ComposableTargetMarker

        @Retention(AnnotationRetention.BINARY)
        @ComposableTargetMarker(description = "An N Composable")
        @Target(
            AnnotationTarget.FILE,
            AnnotationTarget.FUNCTION,
            AnnotationTarget.PROPERTY_GETTER,
            AnnotationTarget.TYPE,
            AnnotationTarget.TYPE_PARAMETER,
        )
        annotation class NComposable()

        @Composable @ComposableTarget("M") fun M() {}

        @Composable
        fun AssumesN() {
            <!COMPOSE_APPLIER_CALL_MISMATCH!>M<!>()
        }
        """
    )

    @Test
    fun testUiTextAndInvalid() = check(
        """
        import androidx.compose.runtime.Composable
        import androidx.compose.runtime.ComposableTarget
        import androidx.compose.foundation.text.BasicText

        @Composable @ComposableTarget("N")
        fun Invalid() { }

        @Composable
        fun UseText() {
           BasicText("Some text")
           <!COMPOSE_APPLIER_CALL_MISMATCH!>Invalid<!>()
        }
        """,
        additionalPaths = listOf(
            Classpath.composeUiJar(),
            Classpath.composeUiGraphicsJar(),
            Classpath.composeUiTextJar(),
            Classpath.composeFoundationTextJar()
        )
    )

    @Test
    fun testOpenOverrideAttributesInheritTarget() = check(
        """
        import androidx.compose.runtime.Composable
        import androidx.compose.runtime.ComposableTarget

        @Composable @ComposableTarget("N") fun N() { }
        @Composable @ComposableTarget("M") fun M() { }

        abstract class Base {
          @Composable @ComposableTarget("N") abstract fun Compose()
        }

        class Invalid : Base() {
          @Composable override fun Compose() {
            <!COMPOSE_APPLIER_CALL_MISMATCH!>M<!>()
          }
        }

        class Valid : Base () {
          @Composable override fun Compose() {
            N()
          }
        }
        """
    )

    @Test
    fun testOpenOverrideTargetsMustAgree() = check(
        """
        import androidx.compose.runtime.Composable
        import androidx.compose.runtime.ComposableTarget

        @Composable @ComposableTarget("N") fun N() { }
        @Composable @ComposableTarget("M") fun M() { }

        abstract class Base {
          @Composable @ComposableTarget("N") abstract fun Compose()
        }

        class Invalid : Base() {
          @Composable @ComposableTarget("M") override fun ${"<!COMPOSE_APPLIER_DECLARATION_MISMATCH!>"}Compose${"<!>"}() { }
        }

        class Valid : Base () {
          @Composable override fun Compose() {
            N()
          }
        }
        """
    )

    @Test
    fun testOpenOverrideAccessorTargetsMustAgree() = check(
        """
        import androidx.compose.runtime.Composable
        import androidx.compose.runtime.ComposableTarget

        abstract class Base {
          abstract val p: Int
            @Composable @ComposableTarget("N") get
        }

        class Invalid : Base() {
          override val p: Int
            @Composable @ComposableTarget("M") <!COMPOSE_APPLIER_DECLARATION_MISMATCH!>get<!>() = 1
        }
        """
    )

    @Test
    fun testOpenOverrideInferredToAgree() = check(
        """
        import androidx.compose.runtime.Composable
        import androidx.compose.runtime.ComposableTarget

        @Composable @ComposableTarget("N") fun N() { }
        @Composable @ComposableTarget("M") fun M() { }

        abstract class Base {
          @Composable @ComposableTarget("N") abstract fun Compose()
        }

        class Invalid : Base() {
          @Composable override fun Compose() {
            N()
          }
        }
        """
    )

    @Test
    fun testIndirectRecursiveCall() = check(
        """
             import androidx.compose.runtime.*

             @Composable @ComposableTarget("N") fun N() { }

             @Composable
             fun T() {
               A(10) { N() }
             }

             @Composable
             fun A(level: Int, content: @Composable () -> Unit) {
                if (level > 0) B(level - 1) { content() }
             }

             @Composable
             fun B(level: Int, content: @Composable () -> Unit) {
               A(level) {
                 content()
                 B(level - 1) { content() }
               }
               N()
             }
        """
    )

    @Test
    fun testDifferentWrapperTypes() {
        check(
            """
            import androidx.compose.runtime.*
             
            @Retention(AnnotationRetention.BINARY)
            @ComposableTargetMarker(description = "An N Composable")
            @Target(
                AnnotationTarget.FILE,
                AnnotationTarget.FUNCTION,
                AnnotationTarget.PROPERTY_GETTER,
                AnnotationTarget.TYPE,
                AnnotationTarget.TYPE_PARAMETER,
            )
            annotation class NComposable()
            
            @Retention(AnnotationRetention.BINARY)
            @ComposableTargetMarker(description = "An M Composable")
            @Target(
                AnnotationTarget.FILE,
                AnnotationTarget.FUNCTION,
                AnnotationTarget.PROPERTY_GETTER,
                AnnotationTarget.TYPE,
                AnnotationTarget.TYPE_PARAMETER,
            )
            annotation class MComposable()

            @Composable @NComposable fun N() { }
            @Composable @MComposable fun M() { }

            @Composable fun NWrapper(content: @NComposable @Composable () -> Unit) {
                 content()
            }

            @Composable fun MWrapper(content: @MComposable @Composable () -> Unit) {
                 content()
            }
             
            @Composable fun T() {
                MWrapper {
                    ${"<!COMPOSE_APPLIER_CALL_MISMATCH!>"}NWrapper${"<!>"} {
                        ${"<!COMPOSE_APPLIER_CALL_MISMATCH!>"}N${"<!>"}()
                    }
                }
            }
        """
        )
    }

    @Test
    fun differentApplierInContainingFunction() = check(
        """
        import androidx.compose.runtime.*

        @Composable @ComposableTarget("Ui") fun Ui() {}

        interface View {
            fun setContent(content: @Composable () -> Unit) {}
        }

        @Composable
        @ComposableTarget("NotUi")
        fun Test(view: View) {
            view.setContent { Ui() }
        }
        """
    )

    @Test
    fun testDeserializeRepeatedComposableTarget() {
        checkCrossModule(
            dependencySource = """
            import androidx.compose.runtime.*

            @Retention(AnnotationRetention.BINARY)
            @ComposableTargetMarker(description = "A W Composable")
            @Target(AnnotationTarget.FUNCTION)
            annotation class WComposable

            @Retention(AnnotationRetention.BINARY)
            @ComposableTargetMarker(description = "An X Composable")
            @Target(AnnotationTarget.FUNCTION)
            annotation class XComposable

            @Composable @WComposable @XComposable fun WX() { }

            @Composable
            fun CallWX() {
                WX()
            }
        """,
            expectedText = """
                import androidx.compose.runtime.*

                @Composable
                @ComposableTarget("z")
                fun WXInZ() {
                    <!COMPOSE_APPLIER_CALL_MISMATCH!>CallWX<!>()
                }
            """.trimIndent()
        )
    }

    @Test
    fun testDeserializePositionalComposableInferredTargetConstraints() {
        checkCrossModule(
            dependencySource = """
            import androidx.compose.runtime.*

            @Retention(AnnotationRetention.BINARY)
            @ComposableTargetMarker(description = "A W Composable")
            @Target(
                AnnotationTarget.FUNCTION,
                AnnotationTarget.TYPE,
            )
            annotation class WComposable

            @Retention(AnnotationRetention.BINARY)
            @ComposableTargetMarker(description = "An X Composable")
            @Target(
                AnnotationTarget.FUNCTION,
                AnnotationTarget.TYPE,
            )
            annotation class XComposable

            @Retention(AnnotationRetention.BINARY)
            @ComposableTargetMarker(description = "A Y Composable")
            @Target(
                AnnotationTarget.FUNCTION,
                AnnotationTarget.TYPE,
            )
            annotation class YComposable

            @Retention(AnnotationRetention.BINARY)
            @ComposableTargetMarker(description = "A Z Composable")
            @Target(
                AnnotationTarget.FUNCTION,
                AnnotationTarget.TYPE,
            )
            annotation class ZComposable

            @Composable @WComposable @XComposable fun WX() { }

            @Composable
            fun CallWX(content: @Composable @YComposable @ZComposable () -> Unit):
                    @Composable @WComposable @XComposable (
                        content: @Composable @YComposable @ZComposable () -> Unit,
                    ) -> Unit 
            {
                WX()
                return {}
            }
        """,
            expectedText = """
                import androidx.compose.runtime.*

                @Composable
                @ZComposable
                fun WXInZ() {
                    <!COMPOSE_APPLIER_CALL_MISMATCH!>CallWX<!> {}
                }

                @Composable
                fun WXInYZ() {
                    CallWX { <!COMPOSE_APPLIER_CALL_MISMATCH!>WX<!>() }
                }
            """.trimIndent()
        )
    }

    @Test
    fun testDeserializeIndexedComposableInferredTargetConstraints() {
        checkCrossModule(
            dependencySource = """
            import androidx.compose.runtime.*

            @Retention(AnnotationRetention.BINARY)
            @ComposableTargetMarker(description = "A W Composable")
            @Target(
                AnnotationTarget.FUNCTION,
                AnnotationTarget.TYPE,
            )
            annotation class WComposable

            @Retention(AnnotationRetention.BINARY)
            @ComposableTargetMarker(description = "An X Composable")
            @Target(
                AnnotationTarget.FUNCTION,
                AnnotationTarget.TYPE,
            )
            annotation class XComposable

            @Retention(AnnotationRetention.BINARY)
            @ComposableTargetMarker(description = "A Y Composable")
            @Target(
                AnnotationTarget.FUNCTION,
                AnnotationTarget.TYPE,
            )
            annotation class YComposable

            @Retention(AnnotationRetention.BINARY)
            @ComposableTargetMarker(description = "A Z Composable")
            @Target(
                AnnotationTarget.FUNCTION,
                AnnotationTarget.TYPE,
            )
            annotation class ZComposable

            @Composable @YComposable fun Y() { }

            @Composable
            fun CallContent(content: @Composable @WComposable @XComposable () -> Unit):
                    @Composable @ComposableOpenTarget(1) @YComposable @ZComposable (
                        content: @Composable @ComposableOpenTarget(1) @YComposable @ZComposable () -> Unit,
                    ) -> Unit 
            {
                content()
                return {}
            }
        """,
            expectedText = """
                import androidx.compose.runtime.*
                
                @Composable
                @ZComposable
                fun WXInZ() {
                    <!COMPOSE_APPLIER_CALL_MISMATCH!>CallContent<!> {}
                }

                @Composable
                fun YInWX() {
                    CallContent { <!COMPOSE_APPLIER_CALL_MISMATCH!>Y<!>() }
                }
            """.trimIndent()
        )
    }

    @Test
    fun testFileScopeTargetConstraints() = check(
        """
        @file:ComposableTarget("Y")
        @file:ComposableTarget("Z")

        import androidx.compose.runtime.Composable
        import androidx.compose.runtime.ComposableTarget

        @Composable @ComposableTarget("X") fun X() {}

        @Composable
        fun AssumesYZ() {
            <!COMPOSE_APPLIER_CALL_MISMATCH!>X<!>()
        }
        """
    )

    /**
     * Confirms that when the source code in [expectedText] is analyzed, the diagnostics specified
     * in [expectedText] are found as expected.
     *
     * @param dependencySource Source compiled as a different module than [expectedText], that
     * [expectedText] may depend on. This source will not be analyzed.
     */
    private fun checkCrossModule(
        @Language("kotlin")
        dependencySource: String,
        @Language("kotlin")
        expectedText: String,
        ignoreParseErrors: Boolean = false,
    ) {
        createClassLoader(
            platformSourceFiles = listOf(SourceFile("extra.kt", dependencySource)),
        ).allGeneratedFiles.writeToDir(classesDirectory)

        check(
            expectedText = expectedText,
            ignoreParseErrors = ignoreParseErrors,
            additionalPaths = listOf(classesDirectory)
        )
    }

    @field:TempDir
    lateinit var classesDirectory: File
}

private fun OutputFile.writeToDir(directory: File) =
    FileUtilKt.writeToFile(File(directory, relativePath), asByteArray())

private fun Collection<OutputFile>.writeToDir(directory: File) = forEach { it.writeToDir(directory) }

