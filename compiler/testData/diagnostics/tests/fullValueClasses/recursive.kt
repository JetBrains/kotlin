// LANGUAGE: +FullValueClasses
// LANGUAGE_FEATURE_TOGGLED: ExplicitInlineValueClassesSyntaxRequiredOnAllPlatforms
// RUN_PIPELINE_TILL: FRONTEND
// WITH_STDLIB

value class A(val y: Int, val z: A)
value class B(val y: Int, val z: B?)

value class C(val a: C?, val b: C, val c: C, val d: C?, val e: D)

value class D(val a: C)

<!INLINE_CLASS_DEPRECATED_ERROR!>inline<!> class Inline1(val x: <!VALUE_CLASS_CANNOT_BE_RECURSIVE!>Inline1<!>)
<!INLINE_CLASS_DEPRECATED_ERROR!>inline<!> class Inline2(val x: <!VALUE_CLASS_CANNOT_BE_RECURSIVE!>Inline2?<!>)
<!INLINE_CLASS_DEPRECATED_ERROR!>inline<!> class Inline3(val x: <!VALUE_CLASS_CANNOT_BE_RECURSIVE!>Inline4<!>)
<!INLINE_CLASS_DEPRECATED_ERROR!>inline<!> class Inline4(val x: <!VALUE_CLASS_CANNOT_BE_RECURSIVE!>Inline3?<!>)

inline value class Inline5<T>(val x: <!VALUE_CLASS_CANNOT_BE_RECURSIVE!>Inline5<String><!>)
inline value class Inline6<T>(val x: <!VALUE_CLASS_CANNOT_BE_RECURSIVE!>Inline6<String>?<!>)

@JvmInline
value class Old1(val x: New1)

value class New1(val x: Old1)

@JvmInline
value class Old2(val x: New2)

value class New2(val x: New2)

@JvmInline
value class Old3(val x: <!VALUE_CLASS_CANNOT_BE_RECURSIVE!>Old3<!>)

@JvmInline
value class Old4(val x: <!VALUE_CLASS_CANNOT_BE_RECURSIVE!>Old4_<!>)

@JvmInline
value class Old4_(val x: <!VALUE_CLASS_CANNOT_BE_RECURSIVE!>Old4<!>)

@JvmInline
value class Old5(val x: New5)

value class New5(val x: Old5, val y: Old5)

@JvmInline
value class Old6(val x: New6)

value class New6(val x: New6, val y: New6)

value class New7(val x: New7_)

value class New7_(val x: New7, val y: New7)

value class Bounded1<T: Bounded1<T>>(val x: T)
value class Bounded2<T: Bounded2<T>>(val x: T?)
value class Bounded3<T: Bounded3<T>>(val x: T, val y: T)
value class Bounded4<T: Bounded4<T>>(val x: T?, val y: T?)
value class Bounded5<T: Bounded5<T>?>(val x: T)
value class Bounded6<T: Bounded6<T>?>(val x: T?)
value class Bounded7<T: Bounded7<T>?>(val x: T, val y: T)
value class Bounded8<T: Bounded8<T>?>(val x: T?, val y: T?)

/* GENERATED_FIR_TAGS: classDeclaration, nullableType, primaryConstructor, propertyDeclaration, value */
