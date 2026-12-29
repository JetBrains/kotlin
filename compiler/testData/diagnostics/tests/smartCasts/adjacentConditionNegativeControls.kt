// RUN_PIPELINE_TILL: FRONTEND
// LANGUAGE_FEATURE_TOGGLED: SmartCastsFromAdjacentWhenConditions

data class Cat(val name: String?)
class MutableCat(var name: String?)

fun falseConjunction(cat: Cat?, flag: Boolean) {
    if (cat != null && cat.name != null && flag) return
    if (cat != null) cat.name<!UNSAFE_CALL!>.<!>length // expect UNSAFE_CALL
}

fun reassignment(input: Cat) {
    var cat = input
    if (cat.name != null) {
        cat = Cat(null)
        cat.name<!UNSAFE_CALL!>.<!>length // expect UNSAFE_CALL
    }
}

fun mutableMember(cat: MutableCat) {
    if (cat.name != null) <!SMARTCAST_IMPOSSIBLE!>cat.name<!>.length // expect SMARTCAST_IMPOSSIBLE
}

fun positive(cat: Cat, flag: Boolean) {
    if (cat.name != null) cat.name.length
    if (flag) {
        if (cat.name != null) cat.name.length
    }
}

/* GENERATED_FIR_TAGS: andExpression, assignment, classDeclaration, equalityExpression, functionDeclaration,
ifExpression, localProperty, nullableType, primaryConstructor, propertyDeclaration, smartcast */
