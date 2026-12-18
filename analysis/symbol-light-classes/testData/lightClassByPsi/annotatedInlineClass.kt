annotation class Anno

@Anno
inline class Annotated(val value: Int) {
    fun member(other: Annotated): Annotated = other
}

// DECLARATIONS_NO_LIGHT_ELEMENTS: Annotated.class[member]
// LIGHT_ELEMENTS_NO_DECLARATION: Annotated.class[constructor-impl;equals-impl;equals-impl0;hashCode-impl;member-6oQqlFc;toString-impl]
