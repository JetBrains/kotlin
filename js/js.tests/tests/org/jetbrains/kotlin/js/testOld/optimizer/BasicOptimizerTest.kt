/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.testOld.optimizer

import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.js.backend.JsToStringGenerationVisitor
import org.jetbrains.kotlin.js.backend.ast.*
import org.jetbrains.kotlin.js.backend.ast.metadata.synthetic
import org.jetbrains.kotlin.js.engine.ScriptEngine
import org.jetbrains.kotlin.js.inline.clean.FunctionPostProcessor
import org.jetbrains.kotlin.js.parser.CodePosition
import org.jetbrains.kotlin.js.parser.ErrorReporter
import org.jetbrains.kotlin.js.parser.JsParser
import org.jetbrains.kotlin.js.testOld.TEST_DATA_DIR_PATH
import org.jetbrains.kotlin.js.testOld.createScriptEngine
import org.jetbrains.kotlin.js.translate.utils.JsAstUtils
import org.jetbrains.kotlin.js.util.TextOutputImpl
import org.jetbrains.kotlin.utils.FileUtilKt
import org.junit.jupiter.api.*

abstract class BasicOptimizerTest(private var basePath: String) {
    companion object {
        lateinit var engine: ScriptEngine

        @BeforeAll
        @JvmStatic
        fun create() {
            engine = createScriptEngine()
        }

        @AfterAll
        @JvmStatic
        fun release() {
            engine.release()
        }
    }

    private lateinit var testMethodName: String

    @BeforeEach
    fun captureTestName(testInfo: TestInfo) {
        testMethodName = testInfo.testMethod.get().name
    }

    protected fun box() {
        val methodName = testMethodName
        val baseName = "${TEST_DATA_DIR_PATH}/js-optimizer/$basePath"
        val unoptimizedName = ForTestCompileRuntime.transformTestDataPath("$baseName/$methodName.original.js")
        val optimizedName = ForTestCompileRuntime.transformTestDataPath("$baseName/$methodName.optimized.js")

        val unoptimizedCode = FileUtilKt.loadFile(unoptimizedName)
        val optimizedCode = FileUtilKt.loadFile(optimizedName)

        runScript(unoptimizedName.absolutePath, unoptimizedCode)
        runScript(optimizedName.absolutePath, optimizedCode)
        checkOptimizer(unoptimizedCode, optimizedCode)
    }

    private fun checkOptimizer(unoptimizedCode: String, optimizedCode: String) {
        val parserScope = JsFunctionScope(JsRootScope(JsProgram()), "<js fun>")
        val unoptimizedAst = JsParser.parse(unoptimizedCode, errorReporter, parserScope, "<unknown file>")

        updateMetadata(unoptimizedCode, unoptimizedAst)

        for (statement in unoptimizedAst) {
            process(statement)
        }

        val optimizedAst = JsParser.parse(optimizedCode, errorReporter, parserScope, "<unknown file>")
        Assertions.assertEquals(astToString(optimizedAst), astToString(unoptimizedAst))
    }

    protected open fun process(statement: JsStatement) {
        object : RecursiveJsVisitor() {
            override fun visitFunction(x: JsFunction) {
                FunctionPostProcessor(x).apply()
                super.visitFunction(x)
            }
        }.accept(statement)
    }

    private fun updateMetadata(code: String, ast: List<JsStatement>) {
        val comments = findSyntheticComments(code)

        for (stmt in ast) {
            object : RecursiveJsVisitor() {
                override fun visitVars(x: JsVars) {
                    x.synthetic = x.vars.flatMap { it.declarable.names }.any { isSyntheticId(it.ident) }
                    super.visitVars(x)
                }

                override fun visitExpressionStatement(x: JsExpressionStatement) {
                    val assignment = JsAstUtils.decomposeAssignmentToVariable(x.expression)
                    if (assignment != null) {
                        val name = assignment.first
                        x.synthetic = isSyntheticId(name.ident)
                    }
                    super.visitExpressionStatement(x)
                }

                override fun visitIf(x: JsIf) {
                    val line = (x.source as? JsLocation)?.startLine
                    if (line != null && line in comments.indices && comments[line]) {
                        x.synthetic = true
                    }
                    super.visitIf(x)
                }

                override fun visitLabel(x: JsLabel) {
                    x.synthetic = isSyntheticId(x.name.ident)
                    super.visitLabel(x)
                }
            }.accept(stmt)
        }
    }

    private fun findSyntheticComments(code: String): List<Boolean> {
        val parts = code.lines()
        return parts.map { it.contains("/*synthetic*/") }
    }

    private fun isSyntheticId(id: String) = id.startsWith("$")

    private fun astToString(ast: List<JsStatement>): String {
        val output = TextOutputImpl()
        val visitor = JsToStringGenerationVisitor(output)
        for (stmt in ast) {
            stmt.accept(visitor)
        }
        return output.toString()
    }

    private fun runScript(fileName: String, code: String) {
        engine.eval(code)
        val result = engine.eval("box()")

        Assertions.assertEquals("OK", result, "$fileName: box() function must return 'OK'")
    }

    private val errorReporter = object : ErrorReporter {
        override fun warning(message: String, startPosition: CodePosition, endPosition: CodePosition) { }

        override fun error(message: String, startPosition: CodePosition, endPosition: CodePosition) {
            Assertions.fail<Nothing>("Error parsing JS file: $message at $startPosition")
        }
    }
}
