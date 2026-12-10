// RUN_PIPELINE_TILL: CODEGEN
// LANGUAGE: +CompanionBlocks

@Target(AnnotationTarget.PROPERTY)
annotation class Mark

<!CONFLICTING_JVM_DECLARATIONS!>annotation class A(@Mark val getX: Int) {
    companion {
        @Mark
        const val X = 42
    }
}<!>

<!CONFLICTING_JVM_DECLARATIONS!>annotation class B {
    companion {
        @Mark
        const val x = 1

        @Mark
        const val X = 2
    }
}<!>

annotation class C(@Mark val getX: Int) {
    companion {
        const val X = 42
    }
}

annotation class D {
    companion {
        @Mark
        const val x = 1

        const val X = 2
    }
}

/* GENERATED_FIR_TAGS: annotationDeclaration, integerLiteral, primaryConstructor, propertyDeclaration */
