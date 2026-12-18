// DUMP_DEFAULT_PARAMETER_VALUES
// SKIP_CLASSFILE_APT: testParameterNames: DUMP_DEFAULT_PARAMETER_VALUES is not supported yet

package test

@Anno
class User(val name: String = "John", age: Int = 18)

internal annotation class Anno
