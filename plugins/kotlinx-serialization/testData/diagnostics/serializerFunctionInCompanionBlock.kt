// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +CompanionBlocks
// ISSUE: KT-89411
import kotlinx.serialization.*

@Serializable
class Unsupported {
    companion { <!COMPANION_BLOCK_SERIALIZER_PROVIDER_UNSUPPORTED!>fun serializer(): KSerializer<Unsupported> = TODO()<!> }
}

/* GENERATED_FIR_TAGS: classDeclaration, functionDeclaration */
