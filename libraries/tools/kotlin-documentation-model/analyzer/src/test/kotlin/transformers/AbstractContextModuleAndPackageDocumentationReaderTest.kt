/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package transformers

import org.jetbrains.dokka.analysis.kotlin.symbols.kdoc.KdParsedDocumentation
import org.jetbrains.dokka.model.SourceSetDependent
import utils.text
import org.jetbrains.dokka.model.doc.DocumentationNode
import org.jetbrains.dokka.model.doc.Text
import org.jetbrains.dokka.model.withDescendants
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

abstract class AbstractContextModuleAndPackageDocumentationReaderTest {
    @TempDir
    protected lateinit var temporaryDirectory: Path


    companion object {
        internal val SourceSetDependent<DocumentationNode>.texts: List<String>
            get() = values.flatMap { it.withDescendants() }
                .flatMap { it.children }
                .flatMap { it.children }
                .mapNotNull { it as? Text }
                .map { it.body }

        @get:JvmName("kdTexts")
        internal val SourceSetDependent<KdParsedDocumentation>.texts: List<String>
            get() = values.map { doc -> doc.content.joinToString("") { it.text() }.trim() }
    }
}
