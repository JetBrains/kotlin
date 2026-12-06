// LANGUAGE: +InlineClasses

inline value class Foo(val x: Int?)

class SimpleClass
inline value class Bar(val x: SimpleClass)

object Test {
    fun asParam(a: Foo) {}
    fun asReturn(): Bar = TODO()
}

// method: Test::asParam-GWb7d6U
// jvm signature: (Ljava/lang/Integer;)V
// generic signature: null

// method: Test::asReturn-tzJxzxE
// jvm signature: ()LSimpleClass;
// generic signature: null
