// ISSUE: KT-92258
// COMPILATION_ERRORS

contract fun function() {}

public contract class Class(contract val property: Int)

fun <contract T> typeParameter(contract parameter: Int) {}

// `contract` is not in a modifier position below

fun contractDescription() contract [returns()] {
    contract { }
}
