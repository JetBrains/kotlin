/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.asJava

import com.intellij.openapi.util.io.FileUtil
import com.intellij.psi.PsiClass
import org.jetbrains.kotlin.asJava.classes.KtLightClass
import org.jetbrains.kotlin.utils.FileUtilKt
import org.junit.jupiter.api.Assertions
import java.io.File
import java.util.regex.Pattern

object LightClassTestCommon {
    private val SUBJECT_FQ_NAME_PATTERN = Pattern.compile("^//\\s*(.*)$", Pattern.MULTILINE)
    const val NOT_GENERATED_DIRECTIVE = "// NOT_GENERATED"

    fun fqNameInTestDataFile(
        testDataFile: File,
    ): String {
        val text = FileUtilKt.loadFile(testDataFile, true)
        val matcher = SUBJECT_FQ_NAME_PATTERN.matcher(text)
        Assertions.assertTrue(matcher.find(), "No FqName specified. First line of the form '// f.q.Name' expected")
        return matcher.group(1)
    }

    fun getActualLightClassText(
        testDataFile: File,
        findLightClass: (String) -> PsiClass?,
        normalizeText: (String) -> String,
        membersFilter: PsiClassRenderer.MembersFilter = PsiClassRenderer.MembersFilter.DEFAULT
    ): String {
        val fqName = fqNameInTestDataFile(testDataFile)

        val lightClass = findLightClass(fqName)

        return actualText(fqName, lightClass, normalizeText, membersFilter)
    }

    private fun actualText(
        fqName: String?,
        lightClass: PsiClass?,
        normalizeText: (String) -> String,
        membersFilter: PsiClassRenderer.MembersFilter
    ): String {
        if (lightClass == null) {
            return NOT_GENERATED_DIRECTIVE
        }
        Assertions.assertTrue(lightClass is KtLightClass, "Not a light class: $lightClass ($fqName)")
        return normalizeText(PsiClassRenderer.renderClass(lightClass, renderInner = true, membersFilter = membersFilter))
    }

    // Actual text for light class is generated with ClsElementImpl.appendMirrorText() that can find empty DefaultImpl inner class in stubs
    // for all interfaces. This inner class can't be used in Java as it generally is not seen from light classes built from Kotlin sources.
    // It is also omitted during classes generation in backend so it also absent in light classes built from compiled code.
    fun removeEmptyDefaultImpls(text: String): String = text.replace("\n    static final class DefaultImpls {\n    }\n", "")
}
