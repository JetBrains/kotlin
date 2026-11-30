// LANGUAGE: +LateinitVals
package test

annotation class A(val value: String)
annotation class B(val value: Array<String>)

class C {
    @A("property")
    @set:B(["setter"])
    lateinit val propertyAndSetter: String

    @A("property")
    @setparam:B(["parameter"])
    lateinit val propertyAndSetterParameter: String

    lateinit val noAnnotations: String
}
