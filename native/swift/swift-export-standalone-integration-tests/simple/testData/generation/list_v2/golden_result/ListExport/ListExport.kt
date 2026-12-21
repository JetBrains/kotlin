@file:kotlin.Suppress("DEPRECATION_ERROR")
@file:kotlin.native.internal.objc.BindClassToObjCName(Box::class, "10ListExport3BoxC")

import kotlin.native.internal.ExportedBridge
import kotlinx.cinterop.*

@ExportedBridge("Box_t_get")
public fun Box_t_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Box<kotlin.Any?>
    val _result = __self.t
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___Box_init_allocate")
public fun __root___Box_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<Box<kotlin.Any?>>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___Box_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___")
public fun __root___Box_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(__kt: kotlin.native.internal.NativePtr, t: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    val __t = if (t == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(t) as kotlin.Any
    kotlin.native.internal.initInstance(____kt, Box<kotlin.Any?>(__t))
    return true
}

@ExportedBridge("__root___foo")
public fun __root___foo(): kotlin.native.internal.NativePtr {
    val _result = foo()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___returnListOfUnit")
public fun __root___returnListOfUnit(): kotlin.native.internal.NativePtr {
    val _result = returnListOfUnit()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___takeMutableListOfStrings__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_MutableList_Typed_Swift_String___")
public fun __root___takeMutableListOfStrings__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_MutableList_Typed_Swift_String___(l: kotlin.native.internal.NativePtr): Boolean {
    val __l = kotlin.native.internal.ref.dereferenceExternalRCRef(l) as kotlin.collections.MutableList<kotlin.String>
    takeMutableListOfStrings(__l)
    return true
}

@ExportedBridge("__root___testListAny__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_anyU20KotlinRuntimeSupport__KotlinBridgeable___")
public fun __root___testListAny__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_anyU20KotlinRuntimeSupport__KotlinBridgeable___(l: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __l = kotlin.native.internal.ref.dereferenceExternalRCRef(l) as kotlin.collections.List<kotlin.Any>
    val _result = testListAny(__l)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___testListInt__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Int32___")
public fun __root___testListInt__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Int32___(l: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __l = kotlin.native.internal.ref.dereferenceExternalRCRef(l) as kotlin.collections.List<kotlin.Int>
    val _result = testListInt(__l)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___testListListInt__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Int32____")
public fun __root___testListListInt__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Int32____(l: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __l = kotlin.native.internal.ref.dereferenceExternalRCRef(l) as kotlin.collections.List<kotlin.collections.List<kotlin.Int>>
    val _result = testListListInt(__l)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___testListNothing__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Never___")
public fun __root___testListNothing__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Never___(l: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __l = kotlin.native.internal.ref.dereferenceExternalRCRef(l) as kotlin.collections.List<kotlin.Nothing>
    val _result = testListNothing(__l)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___testListOptAny__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable____")
public fun __root___testListOptAny__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable____(l: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __l = kotlin.native.internal.ref.dereferenceExternalRCRef(l) as kotlin.collections.List<kotlin.Any?>
    val _result = testListOptAny(__l)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___testListOptInt__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Optional_Swift_Int32____")
public fun __root___testListOptInt__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Optional_Swift_Int32____(l: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __l = kotlin.native.internal.ref.dereferenceExternalRCRef(l) as kotlin.collections.List<kotlin.Int?>
    val _result = testListOptInt(__l)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___testListOptListInt__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Optional_anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Int32_____")
public fun __root___testListOptListInt__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Optional_anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Int32_____(l: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __l = kotlin.native.internal.ref.dereferenceExternalRCRef(l) as kotlin.collections.List<kotlin.collections.List<kotlin.Int>?>
    val _result = testListOptListInt(__l)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___testListOptNothing__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Optional_Swift_Never____")
public fun __root___testListOptNothing__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Optional_Swift_Never____(l: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __l = kotlin.native.internal.ref.dereferenceExternalRCRef(l) as kotlin.collections.List<kotlin.Nothing?>
    val _result = testListOptNothing(__l)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___testListOptString__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Optional_Swift_String____")
public fun __root___testListOptString__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Optional_Swift_String____(l: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __l = kotlin.native.internal.ref.dereferenceExternalRCRef(l) as kotlin.collections.List<kotlin.String?>
    val _result = testListOptString(__l)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___testListShort__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Int16___")
public fun __root___testListShort__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Int16___(l: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __l = kotlin.native.internal.ref.dereferenceExternalRCRef(l) as kotlin.collections.List<kotlin.Short>
    val _result = testListShort(__l)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___testListString__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_String___")
public fun __root___testListString__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_String___(l: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __l = kotlin.native.internal.ref.dereferenceExternalRCRef(l) as kotlin.collections.List<kotlin.String>
    val _result = testListString(__l)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___testOptListInt__TypesOfArguments__Swift_Optional_anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Int32____")
public fun __root___testOptListInt__TypesOfArguments__Swift_Optional_anyU20ExportedKotlinPackages_kotlin_collections_List_Typed_Swift_Int32____(l: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __l = if (l == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(l) as kotlin.collections.List<kotlin.Int>
    val _result = testOptListInt(__l)
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___testStarList__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List__")
public fun __root___testStarList__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_List__(l: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __l = kotlin.native.internal.ref.dereferenceExternalRCRef(l) as kotlin.collections.List<kotlin.Any?>
    val _result = testStarList(__l)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}
