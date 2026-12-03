@file:kotlin.Suppress("DEPRECATION_ERROR")
@file:kotlin.native.internal.objc.BindClassToObjCName(AnyConsumer::class, "4main11AnyConsumerC")
@file:kotlin.native.internal.objc.BindClassToObjCName(ArrayBox::class, "4main8ArrayBoxC")
@file:kotlin.native.internal.objc.BindClassToObjCName(Bar::class, "4main3BarC")
@file:kotlin.native.internal.objc.BindClassToObjCName(Box::class, "4main3BoxC")
@file:kotlin.native.internal.objc.BindClassToObjCName(CPImpl::class, "4main6CPImplC")
@file:kotlin.native.internal.objc.BindClassToObjCName(DefaultBox::class, "4main10DefaultBoxC")
@file:kotlin.native.internal.objc.BindClassToObjCName(Demo::class, "4main4DemoC")
@file:kotlin.native.internal.objc.BindClassToObjCName(FunctionalBox::class, "4main13FunctionalBoxC")
@file:kotlin.native.internal.objc.BindClassToObjCName(GenericWithComparableUpperBound::class, "4main31GenericWithComparableUpperBoundC")
@file:kotlin.native.internal.objc.BindClassToObjCName(Holder::class, "4main6HolderC")
@file:kotlin.native.internal.objc.BindClassToObjCName(HolderConstrained::class, "4main17HolderConstrainedC")
@file:kotlin.native.internal.objc.BindClassToObjCName(IdentityProcessor::class, "4main17IdentityProcessorC")
@file:kotlin.native.internal.objc.BindClassToObjCName(OpenRegistry::class, "4main12OpenRegistryC")
@file:kotlin.native.internal.objc.BindClassToObjCName(Pair::class, "4main4PairC")
@file:kotlin.native.internal.objc.BindClassToObjCName(SimpleClass::class, "4main11SimpleClassC")
@file:kotlin.native.internal.objc.BindClassToObjCName(StringProducer::class, "4main14StringProducerC")
@file:kotlin.native.internal.objc.BindClassToObjCName(TripleBox::class, "4main9TripleBoxC")
@file:kotlin.native.internal.objc.BindClassToObjCName(A::class, "_main_A")
@file:kotlin.native.internal.objc.BindClassToObjCName(AFactory::class, "_main_AFactory")
@file:kotlin.native.internal.objc.BindClassToObjCName(B::class, "_main_B")
@file:kotlin.native.internal.objc.BindClassToObjCName(BoxSource::class, "_main_BoxSource")
@file:kotlin.native.internal.objc.BindClassToObjCName(Consumer::class, "_main_Consumer")
@file:kotlin.native.internal.objc.BindClassToObjCName(ConsumerProducer::class, "_main_ConsumerProducer")
@file:kotlin.native.internal.objc.BindClassToObjCName(Foo::class, "_main_Foo")
@file:kotlin.native.internal.objc.BindClassToObjCName(Processor::class, "_main_Processor")
@file:kotlin.native.internal.objc.BindClassToObjCName(Producer::class, "_main_Producer")
@file:kotlin.native.internal.objc.BindClassToObjCName(Registry::class, "_main_Registry")

import kotlin.native.internal.objc.BindReverseBridgeToMethod
import kotlin.native.internal.ImportedBridge
import kotlinx.cinterop.*
import kotlin.native.internal.ExportedBridge

@ImportedBridge("AFactory_create__reverse_swift")
internal external fun AFactory_create__reverse_swift(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(AFactory::class, "create")
public fun AFactory_create__reverse(self: AFactory<A<kotlin.Unit>>): A<kotlin.Any?> {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = AFactory_create__reverse_swift(__self)
    return kotlin.native.internal.ref.dereferenceExternalRCRef(_result) as A<kotlin.Any?>
}

@ImportedBridge("A_foo_get__reverse_swift")
internal external fun A_foo_get__reverse_swift(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(A::class, "<get-foo>")
public fun A_foo_get__reverse(self: A<kotlin.Any?>): kotlin.Any? {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = A_foo_get__reverse_swift(__self)
    return if (_result == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(_result) as kotlin.Any
}

@ImportedBridge("B_foo_get__reverse_swift")
internal external fun B_foo_get__reverse_swift(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(B::class, "<get-foo>")
public fun B_foo_get__reverse(self: B<kotlin.Any?>): kotlin.Any? {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = B_foo_get__reverse_swift(__self)
    return if (_result == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(_result) as kotlin.Any
}

@ImportedBridge("BoxSource_box__reverse_swift")
internal external fun BoxSource_box__reverse_swift(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(BoxSource::class, "box")
public fun BoxSource_box__reverse(self: BoxSource): Box<kotlin.Any?> {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = BoxSource_box__reverse_swift(__self)
    return kotlin.native.internal.ref.dereferenceExternalRCRef(_result) as Box<kotlin.Any?>
}

@ImportedBridge("Consumer_consume__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift")
internal external fun Consumer_consume__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift(self: kotlin.native.internal.NativePtr, item: kotlin.native.internal.NativePtr): Boolean

@BindReverseBridgeToMethod(Consumer::class, "consume")
public fun Consumer_consume__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse(self: Consumer<kotlin.Any?>, item: kotlin.Any?): Unit {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val __item = if (item == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(item)
    val _result = Consumer_consume__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift(__self, __item)
    return run<Unit> { _result }
}

@ImportedBridge("Processor_process__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift")
internal external fun Processor_process__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift(self: kotlin.native.internal.NativePtr, input: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(Processor::class, "process")
public fun Processor_process__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse(self: Processor<kotlin.Any?, kotlin.Any?>, input: kotlin.Any?): kotlin.Any? {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val __input = if (input == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(input)
    val _result = Processor_process__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_____reverse_swift(__self, __input)
    return if (_result == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(_result) as kotlin.Any
}

@ImportedBridge("Producer_produce__reverse_swift")
internal external fun Producer_produce__reverse_swift(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(Producer::class, "produce")
public fun Producer_produce__reverse(self: Producer<kotlin.Any?>): kotlin.Any? {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = Producer_produce__reverse_swift(__self)
    return if (_result == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(_result) as kotlin.Any
}

@ImportedBridge("Registry_callbackUpperBound_get__reverse_swift")
internal external fun Registry_callbackUpperBound_get__reverse_swift(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(Registry::class, "<get-callbackUpperBound>")
public fun Registry_callbackUpperBound_get__reverse(self: Registry): Function1<Box<*>, Unit> {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = Registry_callbackUpperBound_get__reverse_swift(__self)
    return run {
        val closurePtr = _result;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { arg0: Box<*> ->
            val _arg0 = kotlin.native.internal.ref.createRetainedExternalRCRef(arg0)
            val _result = main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(closureBox.objcPtr(), _arg0)
            run<Unit> { _result }
        }
    }
}

@ImportedBridge("Registry_callbackUpperBound_set__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void____reverse_swift")
internal external fun Registry_callbackUpperBound_set__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void____reverse_swift(self: kotlin.native.internal.NativePtr, newValue: kotlin.native.internal.NativePtr): Boolean

@BindReverseBridgeToMethod(Registry::class, "<set-callbackUpperBound>")
public fun Registry_callbackUpperBound_set__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void____reverse(self: Registry, newValue: Function1<Box<*>, Unit>): Unit {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val __newValue = kotlin.native.internal.ref.createRetainedExternalRCRef(newValue)
    val _result = Registry_callbackUpperBound_set__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void____reverse_swift(__self, __newValue)
    return run<Unit> { _result }
}

@ImportedBridge("Registry_registerUpperBound__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void____reverse_swift")
internal external fun Registry_registerUpperBound__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void____reverse_swift(self: kotlin.native.internal.NativePtr, callback: kotlin.native.internal.NativePtr): Boolean

@BindReverseBridgeToMethod(Registry::class, "registerUpperBound")
public fun Registry_registerUpperBound__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void____reverse(self: Registry, callback: Function1<Box<*>, Unit>): Unit {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val __callback = kotlin.native.internal.ref.createRetainedExternalRCRef(callback)
    val _result = Registry_registerUpperBound__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void____reverse_swift(__self, __callback)
    return run<Unit> { _result }
}

@ImportedBridge("StringProducer_produce__reverse_swift")
internal external fun StringProducer_produce__reverse_swift(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr

@BindReverseBridgeToMethod(StringProducer::class, "produce")
public fun StringProducer_produce__reverse(self: StringProducer): kotlin.String {
    val __self = kotlin.native.internal.ref.createRetainedExternalRCRef(self)
    val _result = StringProducer_produce__reverse_swift(__self)
    return interpretObjCPointer<kotlin.String>(_result)
}

@ImportedBridge("main_internal_functional_type_callee_SwiftU2EArrayU3CSwiftU2EStringU3E__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
internal external fun main_internal_functional_type_callee_SwiftU2EArrayU3CSwiftU2EStringU3E__TypesOfArguments__Swift_UnsafeMutableRawPointer__(pointerToClosure: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr

@ImportedBridge("main_internal_functional_type_callee_SwiftU2EBool__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___")
internal external fun main_internal_functional_type_callee_SwiftU2EBool__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(pointerToClosure: kotlin.native.internal.NativePtr, _1: kotlin.native.internal.NativePtr): Boolean

@ImportedBridge("main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Array_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable____")
internal external fun main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Array_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable____(pointerToClosure: kotlin.native.internal.NativePtr, _1: kotlin.native.internal.NativePtr): Boolean

@ImportedBridge("main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__")
internal external fun main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(pointerToClosure: kotlin.native.internal.NativePtr, _1: kotlin.native.internal.NativePtr): Boolean

@ImportedBridge("main_internal_functional_type_callee_context1_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__")
internal external fun main_internal_functional_type_callee_context1_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(pointerToClosure: kotlin.native.internal.NativePtr, ctx0: kotlin.native.internal.NativePtr): Boolean

@ImportedBridge("main_internal_functional_type_callee_mainU2EBox__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
internal external fun main_internal_functional_type_callee_mainU2EBox__TypesOfArguments__Swift_UnsafeMutableRawPointer__(pointerToClosure: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr

@ExportedBridge("AFactory_create")
public fun AFactory_create(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as AFactory<A<kotlin.Unit>>
    val _result = __self.create()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("A_foo_get")
public fun A_foo_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as A<kotlin.Any?>
    val _result = __self.foo
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("AnyConsumer_consume__TypesOfArguments__anyU20KotlinRuntimeSupport__KotlinBridgeable__")
public fun AnyConsumer_consume__TypesOfArguments__anyU20KotlinRuntimeSupport__KotlinBridgeable__(self: kotlin.native.internal.NativePtr, item: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as AnyConsumer
    val __item = kotlin.native.internal.ref.dereferenceExternalRCRef(item) as kotlin.Any
    __self.consume(__item)
    return true
}

@ExportedBridge("ArrayBox_ints_get")
public fun ArrayBox_ints_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as ArrayBox
    val _result = __self.ints
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("B_foo_get")
public fun B_foo_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as B<kotlin.Any?>
    val _result = __self.foo
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("BoxSource_box")
public fun BoxSource_box(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as BoxSource
    val _result = __self.box()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("Box_t_get")
public fun Box_t_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Box<kotlin.Any?>
    val _result = __self.t
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("CPImpl_consume__TypesOfArguments__Swift_String__")
public fun CPImpl_consume__TypesOfArguments__Swift_String__(self: kotlin.native.internal.NativePtr, item: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as CPImpl
    val __item = interpretObjCPointer<kotlin.String>(item)
    __self.consume(__item)
    return true
}

@ExportedBridge("Consumer_consume__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___")
public fun Consumer_consume__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(self: kotlin.native.internal.NativePtr, item: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Consumer<kotlin.Any?>
    val __item = if (item == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(item) as kotlin.Any
    __self.consume(__item)
    return true
}

@ExportedBridge("Demo_foo_get")
public fun Demo_foo_get(self: kotlin.native.internal.NativePtr): Int {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Demo
    val _result = __self.foo
    return _result
}

@ExportedBridge("GenericWithComparableUpperBound_t_get")
public fun GenericWithComparableUpperBound_t_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as GenericWithComparableUpperBound<kotlin.Comparable<kotlin.Any?>>
    val _result = __self.t
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("HolderConstrained_xs_get")
public fun HolderConstrained_xs_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as HolderConstrained<kotlin.Any>
    val _result = __self.xs
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("Holder_headOrNull")
public fun Holder_headOrNull(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Holder<kotlin.Any?>
    val _result = __self.headOrNull()
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("Holder_xs_get")
public fun Holder_xs_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Holder<kotlin.Any?>
    val _result = __self.xs
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("IdentityProcessor_process__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___")
public fun IdentityProcessor_process__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(self: kotlin.native.internal.NativePtr, input: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as IdentityProcessor<kotlin.Any?>
    val __input = if (input == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(input) as kotlin.Any
    val _result = __self.process(__input)
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("OpenRegistry_registerFinal__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__")
public fun OpenRegistry_registerFinal__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(self: kotlin.native.internal.NativePtr, callback: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as OpenRegistry
    val __callback = run {
        val closurePtr = callback;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { arg0: Box<*> ->
            val _arg0 = kotlin.native.internal.ref.createRetainedExternalRCRef(arg0)
            val _result = main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(closureBox.objcPtr(), _arg0)
            run<Unit> { _result }
        }
    }
    __self.registerFinal(__callback)
    return true
}

@ExportedBridge("Pair_first_get")
public fun Pair_first_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Pair<kotlin.Any?, kotlin.Any?>
    val _result = __self.first
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("Pair_second_get")
public fun Pair_second_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Pair<kotlin.Any?, kotlin.Any?>
    val _result = __self.second
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("Processor_process__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___")
public fun Processor_process__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(self: kotlin.native.internal.NativePtr, input: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Processor<kotlin.Any?, kotlin.Any?>
    val __input = if (input == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(input) as kotlin.Any
    val _result = __self.process(__input)
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("Producer_produce")
public fun Producer_produce(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Producer<kotlin.Any?>
    val _result = __self.produce()
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("Registry_callbackUpperBound_get")
public fun Registry_callbackUpperBound_get(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Registry
    val _result = __self.callbackUpperBound
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("Registry_callbackUpperBound_set__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__")
public fun Registry_callbackUpperBound_set__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(self: kotlin.native.internal.NativePtr, newValue: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Registry
    val __newValue = run {
        val closurePtr = newValue;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { arg0: Box<*> ->
            val _arg0 = kotlin.native.internal.ref.createRetainedExternalRCRef(arg0)
            val _result = main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(closureBox.objcPtr(), _arg0)
            run<Unit> { _result }
        }
    }
    __self.callbackUpperBound = __newValue
    return true
}

@ExportedBridge("Registry_registerUpperBound__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__")
public fun Registry_registerUpperBound__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(self: kotlin.native.internal.NativePtr, callback: kotlin.native.internal.NativePtr): Boolean {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as Registry
    val __callback = run {
        val closurePtr = callback;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { arg0: Box<*> ->
            val _arg0 = kotlin.native.internal.ref.createRetainedExternalRCRef(arg0)
            val _result = main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(closureBox.objcPtr(), _arg0)
            run<Unit> { _result }
        }
    }
    __self.registerUpperBound(__callback)
    return true
}

@ExportedBridge("StringProducer_produce")
public fun StringProducer_produce(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as StringProducer
    val _result = __self.produce()
    return _result.objcPtr()
}

@ExportedBridge("StringProducer_produce_direct", nonVirtualTargetMethod = "produce")
public fun StringProducer_produce_direct(self: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __self = kotlin.native.internal.ref.dereferenceExternalRCRef(self) as StringProducer
    val _result = __self.produce()
    return _result.objcPtr()
}

@ExportedBridge("__root___A")
public fun __root___A(): kotlin.native.internal.NativePtr {
    val _result = A<kotlin.Any?>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___AnyConsumer_init_allocate")
public fun __root___AnyConsumer_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<AnyConsumer>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___AnyConsumer_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___AnyConsumer_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, AnyConsumer())
    return true
}

@ExportedBridge("__root___ArrayBox_init_allocate")
public fun __root___ArrayBox_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<ArrayBox>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___ArrayBox_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___ArrayBox_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, ArrayBox())
    return true
}

@ExportedBridge("__root___Bar_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__", nonVirtualTargetMethod = "<init>")
public fun __root___Bar_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, Bar<Foo, Foo>())
    return true
}

@ExportedBridge("__root___Box_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___", nonVirtualTargetMethod = "<init>")
public fun __root___Box_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(__kt: kotlin.native.internal.NativePtr, t: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    val __t = if (t == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(t) as kotlin.Any
    kotlin.native.internal.initInstance(____kt, Box<kotlin.Any?>(__t))
    return true
}

@ExportedBridge("__root___CPImpl_init_allocate")
public fun __root___CPImpl_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<CPImpl>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___CPImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___CPImpl_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, CPImpl())
    return true
}

@ExportedBridge("__root___DefaultBox_init_allocate")
public fun __root___DefaultBox_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<DefaultBox<kotlin.Any?>>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___DefaultBox_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___")
public fun __root___DefaultBox_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(__kt: kotlin.native.internal.NativePtr, t: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    val __t = if (t == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(t) as kotlin.Any
    kotlin.native.internal.initInstance(____kt, DefaultBox<kotlin.Any?>(__t))
    return true
}

@ExportedBridge("__root___Demo_init_allocate")
public fun __root___Demo_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<Demo>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___Demo_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___Demo_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, Demo())
    return true
}

@ExportedBridge("__root___FunctionalBox_init_allocate")
public fun __root___FunctionalBox_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<FunctionalBox>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___FunctionalBox_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___FunctionalBox_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, FunctionalBox())
    return true
}

@ExportedBridge("__root___Holder_init_allocate")
public fun __root___Holder_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<Holder<kotlin.Any?>>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___Holder_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_ExportedKotlinPackages_kotlin_Array__")
public fun __root___Holder_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_ExportedKotlinPackages_kotlin_Array__(__kt: kotlin.native.internal.NativePtr, xs: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    val __xs = kotlin.native.internal.ref.dereferenceExternalRCRef(xs) as kotlin.Array<kotlin.Any?>
    kotlin.native.internal.initInstance(____kt, Holder<kotlin.Any?>(__xs))
    return true
}

@ExportedBridge("__root___IdentityProcessor_init_allocate")
public fun __root___IdentityProcessor_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<IdentityProcessor<kotlin.Any?>>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___IdentityProcessor_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___IdentityProcessor_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, IdentityProcessor<kotlin.Any?>())
    return true
}

@ExportedBridge("__root___OpenRegistry_init_allocate")
public fun __root___OpenRegistry_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<OpenRegistry>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___OpenRegistry_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___OpenRegistry_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, OpenRegistry())
    return true
}

@ExportedBridge("__root___Pair_init_allocate")
public fun __root___Pair_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<Pair<kotlin.Any?, kotlin.Any?>>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___Pair_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___")
public fun __root___Pair_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(__kt: kotlin.native.internal.NativePtr, first: kotlin.native.internal.NativePtr, second: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    val __first = if (first == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(first) as kotlin.Any
    val __second = if (second == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(second) as kotlin.Any
    kotlin.native.internal.initInstance(____kt, Pair<kotlin.Any?, kotlin.Any?>(__first, __second))
    return true
}

@ExportedBridge("__root___SimpleClass_init_allocate")
public fun __root___SimpleClass_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<SimpleClass>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___SimpleClass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___SimpleClass_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, SimpleClass())
    return true
}

@ExportedBridge("__root___StringProducer_init_allocate")
public fun __root___StringProducer_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<StringProducer>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___StringProducer_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___StringProducer_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, StringProducer())
    return true
}

@ExportedBridge("__root___TripleBox_init_allocate")
public fun __root___TripleBox_init_allocate(): kotlin.native.internal.NativePtr {
    val _result = kotlin.native.internal.createUninitializedInstance<TripleBox>()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___TripleBox_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun __root___TripleBox_init_initialize__TypesOfArguments__Swift_UnsafeMutableRawPointer__(__kt: kotlin.native.internal.NativePtr): Boolean {
    val ____kt = kotlin.native.internal.ref.dereferenceExternalRCRef(__kt)!!
    kotlin.native.internal.initInstance(____kt, TripleBox())
    return true
}

@ExportedBridge("__root___bar__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___")
public fun __root___bar__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(param1: kotlin.native.internal.NativePtr, param2: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __param1 = if (param1 == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(param1) as kotlin.Any
    val __param2 = if (param2 == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(param2) as kotlin.Any
    val _result = bar<kotlin.Any?>(__param1, __param2)
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___bar_get")
public fun __root___bar_get(): kotlin.native.internal.NativePtr {
    val _result = bar
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___baz_get")
public fun __root___baz_get(): kotlin.native.internal.NativePtr {
    val _result = baz
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___createMap__TypesOfArguments__Swift_Array_main_Pair___")
public fun __root___createMap__TypesOfArguments__Swift_Array_main_Pair___(pairs: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __pairs = interpretObjCPointer<kotlin.collections.List<Pair<kotlin.Any?, kotlin.Any?>>>(pairs)
    val _result = createMap<kotlin.Any?, kotlin.Any?>(__pairs)
    return _result.objcPtr()
}

@ExportedBridge("__root___customFilter__TypesOfArgumentsE__Swift_Array_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___U28Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_U29202D_U20Swift_Bool__")
public fun __root___customFilter__TypesOfArgumentsE__Swift_Array_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___U28Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable_U29202D_U20Swift_Bool__(`receiver`: kotlin.native.internal.NativePtr, predicate: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __receiver = interpretObjCPointer<kotlin.collections.List<kotlin.Any?>>(`receiver`)
    val __predicate = run {
        val closurePtr = predicate;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { arg0: kotlin.Any? ->
            val _arg0 = if (arg0 == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(arg0)
            val _result = main_internal_functional_type_callee_SwiftU2EBool__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(closureBox.objcPtr(), _arg0)
            _result
        }
    }
    val _result = __receiver.customFilter<kotlin.Any?>(__predicate)
    return _result.objcPtr()
}

@ExportedBridge("__root___foo__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___")
public fun __root___foo__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(param1: kotlin.native.internal.NativePtr, param2: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __param1 = if (param1 == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(param1) as kotlin.Any
    val __param2 = if (param2 == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(param2) as kotlin.Any
    val _result = foo<kotlin.Any?>(__param1, __param2)
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___produceBox__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__")
public fun __root___produceBox__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(box: kotlin.native.internal.NativePtr): Boolean {
    val __box = run {
        val closurePtr = box;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { arg0: Box<*> ->
            val _arg0 = kotlin.native.internal.ref.createRetainedExternalRCRef(arg0)
            val _result = main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(closureBox.objcPtr(), _arg0)
            run<Unit> { _result }
        }
    }
    produceBox(__box)
    return true
}

@ExportedBridge("__root___produceBoxStar__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__")
public fun __root___produceBoxStar__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(box: kotlin.native.internal.NativePtr): Boolean {
    val __box = run {
        val closurePtr = box;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { arg0: Box<*> ->
            val _arg0 = kotlin.native.internal.ref.createRetainedExternalRCRef(arg0)
            val _result = main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(closureBox.objcPtr(), _arg0)
            run<Unit> { _result }
        }
    }
    produceBoxStar(__box)
    return true
}

@ExportedBridge("__root___produceBoxUpperBound__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__")
public fun __root___produceBoxUpperBound__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(box: kotlin.native.internal.NativePtr): Boolean {
    val __box = run {
        val closurePtr = box;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { arg0: Box<*> ->
            val _arg0 = kotlin.native.internal.ref.createRetainedExternalRCRef(arg0)
            val _result = main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(closureBox.objcPtr(), _arg0)
            run<Unit> { _result }
        }
    }
    produceBoxUpperBound(__box)
    return true
}

@ExportedBridge("__root___produceCtxBox__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__")
public fun __root___produceCtxBox__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(box: kotlin.native.internal.NativePtr): Boolean {
    val __box = run {
        val closurePtr = box;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { ctx0: Box<*> ->
            val _ctx0 = kotlin.native.internal.ref.createRetainedExternalRCRef(ctx0)
            val _result = main_internal_functional_type_callee_context1_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(closureBox.objcPtr(), _ctx0)
            run<Unit> { _result }
        }
    }
    produceCtxBox(__box)
    return true
}

@ExportedBridge("__root___produceExtBox__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__")
public fun __root___produceExtBox__TypesOfArguments__U28main_BoxU29202D_U20Swift_Void__(box: kotlin.native.internal.NativePtr): Boolean {
    val __box = run {
        val closurePtr = box;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { arg0: Box<*> ->
            val _arg0 = kotlin.native.internal.ref.createRetainedExternalRCRef(arg0)
            val _result = main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(closureBox.objcPtr(), _arg0)
            run<Unit> { _result }
        }
    }
    produceExtBox(__box)
    return true
}

@ExportedBridge("__root___returnBFun")
public fun __root___returnBFun(): kotlin.native.internal.NativePtr {
    val _result = returnBFun()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___returnBoxFun")
public fun __root___returnBoxFun(): kotlin.native.internal.NativePtr {
    val _result = returnBoxFun()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___returnGenericConstraintToGeneric__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___")
public fun __root___returnGenericConstraintToGeneric__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(arg1: kotlin.native.internal.NativePtr, arg2: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __arg1 = if (arg1 == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(arg1) as kotlin.Any
    val __arg2 = if (arg2 == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(arg2) as kotlin.Any
    val _result = returnGenericConstraintToGeneric<kotlin.Any?, kotlin.Any?>(__arg1, __arg2)
    return if (_result == null) kotlin.native.internal.NativePtr.NULL else kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___returnListAlias")
public fun __root___returnListAlias(): kotlin.native.internal.NativePtr {
    val _result = returnListAlias()
    return _result.objcPtr()
}

@ExportedBridge("__root___returnMutableList")
public fun __root___returnMutableList(): kotlin.native.internal.NativePtr {
    val _result = returnMutableList()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___returnProduceBoxToCallback")
public fun __root___returnProduceBoxToCallback(): kotlin.native.internal.NativePtr {
    val _result = returnProduceBoxToCallback()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___returnRetListAlias")
public fun __root___returnRetListAlias(): kotlin.native.internal.NativePtr {
    val _result = returnRetListAlias()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___returnSomeBoxForArg__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___")
public fun __root___returnSomeBoxForArg__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(arg: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __arg = if (arg == kotlin.native.internal.NativePtr.NULL) null else kotlin.native.internal.ref.dereferenceExternalRCRef(arg) as kotlin.Any
    val _result = returnSomeBoxForArg<kotlin.Any?, Box<kotlin.Any?>>(__arg)
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___returnTakeList")
public fun __root___returnTakeList(): kotlin.native.internal.NativePtr {
    val _result = returnTakeList()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}

@ExportedBridge("__root___takeBoxStarProjection__TypesOfArguments__main_Box__")
public fun __root___takeBoxStarProjection__TypesOfArguments__main_Box__(box: kotlin.native.internal.NativePtr): Boolean {
    val __box = kotlin.native.internal.ref.dereferenceExternalRCRef(box) as Box<kotlin.Any?>
    takeBoxStarProjection(__box)
    return true
}

@ExportedBridge("__root___takeBoxUpperBound__TypesOfArguments__main_Box__")
public fun __root___takeBoxUpperBound__TypesOfArguments__main_Box__(box: kotlin.native.internal.NativePtr): Boolean {
    val __box = kotlin.native.internal.ref.dereferenceExternalRCRef(box) as Box<kotlin.Any?>
    takeBoxUpperBound(__box)
    return true
}

@ExportedBridge("__root___takeBoxUpperBoundClosure__TypesOfArguments__U2829202D_U20main_Box__")
public fun __root___takeBoxUpperBoundClosure__TypesOfArguments__U2829202D_U20main_Box__(box: kotlin.native.internal.NativePtr): Boolean {
    val __box = run {
        val closurePtr = box;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        {
            val _result = main_internal_functional_type_callee_mainU2EBox__TypesOfArguments__Swift_UnsafeMutableRawPointer__(closureBox.objcPtr())
            kotlin.native.internal.ref.dereferenceExternalRCRef(_result) as Box<kotlin.Any?>
        }
    }
    takeBoxUpperBoundClosure(__box)
    return true
}

@ExportedBridge("__root___takeConsumerUpperBound__TypesOfArguments__anyU20main_Consumer__")
public fun __root___takeConsumerUpperBound__TypesOfArguments__anyU20main_Consumer__(consumer: kotlin.native.internal.NativePtr): Boolean {
    val __consumer = kotlin.native.internal.ref.dereferenceExternalRCRef(consumer) as Consumer<kotlin.Any?>
    takeConsumerUpperBound(__consumer)
    return true
}

@ExportedBridge("__root___takeListAliasUpperBound__TypesOfArguments__Swift_Array_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable____")
public fun __root___takeListAliasUpperBound__TypesOfArguments__Swift_Array_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable____(list: kotlin.native.internal.NativePtr): Boolean {
    val __list = interpretObjCPointer<kotlin.collections.List<kotlin.Any?>>(list)
    takeListAliasUpperBound(__list)
    return true
}

@ExportedBridge("__root___takeListOfStrings__TypesOfArguments__Swift_Array_Swift_String___")
public fun __root___takeListOfStrings__TypesOfArguments__Swift_Array_Swift_String___(list: kotlin.native.internal.NativePtr): Boolean {
    val __list = interpretObjCPointer<kotlin.collections.List<kotlin.String>>(list)
    takeListOfStrings(__list)
    return true
}

@ExportedBridge("__root___takeMutableListStarProjection__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_MutableList__")
public fun __root___takeMutableListStarProjection__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_MutableList__(list: kotlin.native.internal.NativePtr): Boolean {
    val __list = kotlin.native.internal.ref.dereferenceExternalRCRef(list) as kotlin.collections.MutableList<kotlin.Any?>
    takeMutableListStarProjection(__list)
    return true
}

@ExportedBridge("__root___takeMutableListUpperBound__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_MutableList__")
public fun __root___takeMutableListUpperBound__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_MutableList__(list: kotlin.native.internal.NativePtr): Boolean {
    val __list = kotlin.native.internal.ref.dereferenceExternalRCRef(list) as kotlin.collections.MutableList<kotlin.Any?>
    takeMutableListUpperBound(__list)
    return true
}

@ExportedBridge("__root___takeRetList__TypesOfArguments__U2829202D_U20Swift_Array_Swift_String___")
public fun __root___takeRetList__TypesOfArguments__U2829202D_U20Swift_Array_Swift_String___(f: kotlin.native.internal.NativePtr): Boolean {
    val __f = run {
        val closurePtr = f;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        {
            val _result = main_internal_functional_type_callee_SwiftU2EArrayU3CSwiftU2EStringU3E__TypesOfArguments__Swift_UnsafeMutableRawPointer__(closureBox.objcPtr())
            interpretObjCPointer<kotlin.collections.List<kotlin.String>>(_result)
        }
    }
    takeRetList(__f)
    return true
}

@ExportedBridge("__root___takeTakeListAlias__TypesOfArguments__U28Swift_Array_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable__U29202D_U20Swift_Void__")
public fun __root___takeTakeListAlias__TypesOfArguments__U28Swift_Array_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable__U29202D_U20Swift_Void__(f: kotlin.native.internal.NativePtr): Boolean {
    val __f = run {
        val closurePtr = f;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { arg0: kotlin.collections.List<kotlin.Any?> ->
            val _arg0 = arg0.objcPtr()
            val _result = main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Array_Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable____(closureBox.objcPtr(), _arg0)
            run<Unit> { _result }
        }
    }
    takeTakeListAlias(__f)
    return true
}

@ExportedBridge("main_internal_functional_type_caller_SwiftU2EArrayU3CSwiftU2EOptionalU3CanyU20KotlinRuntimeSupportU2E_KotlinBridgeableU3E3E__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun main_internal_functional_type_caller_SwiftU2EArrayU3CSwiftU2EOptionalU3CanyU20KotlinRuntimeSupportU2E_KotlinBridgeableU3E3E__TypesOfArguments__Swift_UnsafeMutableRawPointer__(pointerToBlock: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __pointerToBlock = kotlin.native.internal.ref.dereferenceExternalRCRef(pointerToBlock)!!
    val _result = (__pointerToBlock as Function0<kotlin.collections.List<kotlin.Any?>>).invoke()
    return _result.objcPtr()
}

@ExportedBridge("main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_anyU20main_B__")
public fun main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_anyU20main_B__(pointerToBlock: kotlin.native.internal.NativePtr, _1: kotlin.native.internal.NativePtr): Boolean {
    val __pointerToBlock = kotlin.native.internal.ref.dereferenceExternalRCRef(pointerToBlock)!!
    val ___1 = kotlin.native.internal.ref.dereferenceExternalRCRef(_1) as B<kotlin.Any?>
    (__pointerToBlock as Function1<B<*>, Unit>).invoke(___1)
    return true
}

@ExportedBridge("main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Array_Swift_String___")
public fun main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_Swift_Array_Swift_String___(pointerToBlock: kotlin.native.internal.NativePtr, _1: kotlin.native.internal.NativePtr): Boolean {
    val __pointerToBlock = kotlin.native.internal.ref.dereferenceExternalRCRef(pointerToBlock)!!
    val ___1 = interpretObjCPointer<kotlin.collections.List<kotlin.String>>(_1)
    (__pointerToBlock as Function1<kotlin.collections.List<kotlin.String>, Unit>).invoke(___1)
    return true
}

@ExportedBridge("main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_U28main_BoxU29202D_U20Swift_Void__")
public fun main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_U28main_BoxU29202D_U20Swift_Void__(pointerToBlock: kotlin.native.internal.NativePtr, _1: kotlin.native.internal.NativePtr): Boolean {
    val __pointerToBlock = kotlin.native.internal.ref.dereferenceExternalRCRef(pointerToBlock)!!
    val ___1 = run {
        val closurePtr = _1;
        val closureBox = interpretObjCPointer<kotlin.Any>(closurePtr).also { objc_release(closurePtr) };
        { arg0: Box<*> ->
            val _arg0 = kotlin.native.internal.ref.createRetainedExternalRCRef(arg0)
            val _result = main_internal_functional_type_callee_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(closureBox.objcPtr(), _arg0)
            run<Unit> { _result }
        }
    }
    (__pointerToBlock as Function1<Function1<Box<*>, Unit>, Unit>).invoke(___1)
    return true
}

@ExportedBridge("main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__")
public fun main_internal_functional_type_caller_SwiftU2EVoid__TypesOfArguments__Swift_UnsafeMutableRawPointer_main_Box__(pointerToBlock: kotlin.native.internal.NativePtr, _1: kotlin.native.internal.NativePtr): Boolean {
    val __pointerToBlock = kotlin.native.internal.ref.dereferenceExternalRCRef(pointerToBlock)!!
    val ___1 = kotlin.native.internal.ref.dereferenceExternalRCRef(_1) as Box<kotlin.Any?>
    (__pointerToBlock as Function1<Box<*>, Unit>).invoke(___1)
    return true
}

@ExportedBridge("main_internal_functional_type_caller_mainU2EBox__TypesOfArguments__Swift_UnsafeMutableRawPointer__")
public fun main_internal_functional_type_caller_mainU2EBox__TypesOfArguments__Swift_UnsafeMutableRawPointer__(pointerToBlock: kotlin.native.internal.NativePtr): kotlin.native.internal.NativePtr {
    val __pointerToBlock = kotlin.native.internal.ref.dereferenceExternalRCRef(pointerToBlock)!!
    val _result = (__pointerToBlock as Function0<Box<*>>).invoke()
    return kotlin.native.internal.ref.createRetainedExternalRCRef(_result)
}
