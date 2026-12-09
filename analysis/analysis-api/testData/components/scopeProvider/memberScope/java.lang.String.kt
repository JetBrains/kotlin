// ISSUE: KT-92425
// class: java/lang/String
// DO_NOT_REQUIRE_SYMBOL_RESTORATION
// DO_NOT_REQUIRE_NON_PSI_SYMBOL_RESTORATION
// The pointer of 'length()' isn't restored: the method implements 'CharSequence.length', but it doesn't have the name of a getter
