// MODULE: commonMain
// PLATFORM: COMMON
// FILE: example/Common.kt
package example

class Common

// MODULE: jvmAndJsMain()()(commonMain)
// PLATFORM: COMMON
// FILE: greeter/Greeter.kt
package greeter

class Greeter

// MODULE: jvmMain()()(jvmAndJsMain)
// FILE: example/Jvm.kt
package example

class JvmClock

// FILE: include1.md
// SKIP_FILE_NAME_VALIDATION
# Module includeModuleAndPackageDocumentation

This is JVM documentation for module includeModuleAndPackageDocumentation

# Package example

This is JVM documentation for package example

// MODULE: jsMain()()(jvmAndJsMain)
// PLATFORM: JS
// FILE: example/Js.kt
package example

class JsClock

// FILE: include2.md
// SKIP_FILE_NAME_VALIDATION
# Module includeModuleAndPackageDocumentation

This is JS documentation for module includeModuleAndPackageDocumentation

# Package greeter

This is JS documentation for package greeter
