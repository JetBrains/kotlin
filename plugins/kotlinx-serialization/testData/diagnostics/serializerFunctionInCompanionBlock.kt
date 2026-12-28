// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +CompanionBlocks
// ISSUE: KT-89411

import kotlinx.serialization.*

@Serializable
class Unsupported {
    companion { fun serializer(): KSerializer<Unsupported> = TODO() }
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration */
