// MODULE: main
// EXCLUDE_ANNOTATED_WITH: test.annotations.*, *.Internal???
// FILE: test/annotations/Annotations.kt
package test.annotations

annotation class Hidden

// FILE: test/annotations/nested/Nested.kt
package test.annotations.nested

annotation class NestedHidden

// FILE: other/Internal.kt
package other

annotation class InternalApi
annotation class InternalApiExtra

// FILE: test/Declarations.kt
package test

import test.annotations.Hidden
import test.annotations.nested.NestedHidden
import other.InternalApi
import other.InternalApiExtra

@Hidden
class HiddenClass

@NestedHidden
class NestedHiddenClass

@InternalApi
class InternalApiClass

@InternalApiExtra
class InternalApiExtraClass

class NotAnnotated
