// Contract calls that are not the first statement are regular calls
fun test_1() {
    test_1()
    contract {
        callsInPlace()
    }
}

class MyClass {
    constructor(x: Boolean) {
        test_1()
        contract {
            returns(true) implies (x)
        }
    }
}
