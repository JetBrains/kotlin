// IGNORE_STANDALONE
// KT-91917
// `LLStandaloneFirElementByPsiElementChooser` doesn't match nullable flexible types
// MAIN_FILE_NAME: KotlinClass
// DECLARATION_TYPE: org.jetbrains.kotlin.psi.KtNamedFunction
// FILE: JavaClass.java
public final class JavaClass {
  public java.util.List<String> list() {
    return null;
  }
}

// FILE: KotlinClass.kt
class KotlinClass {
    fun functionWithNullableFlexibleImplicitType(javaClass: JavaClass?) = javaClass?.list()
}
