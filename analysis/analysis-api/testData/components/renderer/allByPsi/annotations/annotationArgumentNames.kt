annotation class Tag(val `when`: Int, val `class`: String, val `with space`: Boolean, val plain: Int)

annotation class Nested(val `in`: Int)

annotation class Container(val `object`: Nested, val `fun`: Array<Nested>)

@Target(AnnotationTarget.TYPE)
annotation class TypeTag(val `is`: Int)

@Tag(`when` = 1, `class` = "text", `with space` = true, plain = 2)
class Annotated

// The names are rendered even when the arguments are passed by position.
@Tag(3, "positional", false, 4)
class AnnotatedByPosition

@Container(`object` = Nested(`in` = 1), `fun` = [Nested(`in` = 2), Nested(3)])
class WithNestedAnnotations

fun annotatedType(value: @TypeTag(`is` = 5) String) {}

@get:Tag(`when` = 6, `class` = "getter", `with space` = false, plain = 7)
val annotatedGetter: Int = 0
