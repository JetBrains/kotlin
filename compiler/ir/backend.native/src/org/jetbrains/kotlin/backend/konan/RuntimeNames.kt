package org.jetbrains.kotlin.backend.konan

import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.NativeRuntimeNames

object RuntimeNames {
    val symbolNameAnnotation = NativeRuntimeNames.Annotations.symbolNameClassId.asSingleFqName()
    val definedInSdk = FqName("kotlin.native.DefinedInSdk")
    val providesSdkFunction = FqName("kotlin.native.ProvidesSdkFunction")
    val forceNativeThreadStateAnnotation = FqName("kotlin.native.ForceNativeThreadState")
    val cnameAnnotation = NativeRuntimeNames.Annotations.cNameClassId.asSingleFqName()
    val exportForCppRuntime = NativeRuntimeNames.Annotations.exportForCppRuntimeClassId.asSingleFqName()
    val exportedBridge = NativeRuntimeNames.Annotations.exportedBridgeClassId.asSingleFqName()
    val importedBridge = NativeRuntimeNames.Annotations.importedBridgeClassId.asSingleFqName()
    val exportTypeInfoAnnotation = NativeRuntimeNames.Annotations.exportTypeInfoClassId.asSingleFqName()
    val cCall = FqName("kotlinx.cinterop.internal.CCall")
    val cCallDirect = FqName("kotlinx.cinterop.internal.CCall.Direct")
    val cGlobalAccess = FqName("kotlinx.cinterop.internal.CGlobalAccess")
    val cGlobalAccessPointer = FqName("kotlinx.cinterop.internal.CGlobalAccess.Pointer")
    val cStructMemberAt = FqName("kotlinx.cinterop.internal.CStruct.MemberAt")
    val cStructArrayMemberAt = FqName("kotlinx.cinterop.internal.CStruct.ArrayMemberAt")
    val cStructBitField = FqName("kotlinx.cinterop.internal.CStruct.BitField")
    val objCMethodImp = FqName("kotlinx.cinterop.ObjCMethodImp")
    val independent = FqName("kotlin.native.internal.Independent")
    val filterExceptions = FqName("kotlin.native.internal.FilterExceptions")
    val kotlinNativeInternalPackageName = FqName.fromSegments(listOf("kotlin", "native", "internal"))
    val kotlinNativeInternalTestPackageName = FqName.fromSegments(listOf("kotlin", "native", "internal", "test"))
    val kotlinxCInteropInternalPackageName = FqName.fromSegments(listOf("kotlinx", "cinterop", "internal"))
    val kotlinNativeCoroutinesInternalPackageName = FqName.fromSegments(listOf("kotlin", "coroutines", "native", "internal"))
    val bindReverseBridgeToMethod = NativeRuntimeNames.Annotations.BindReverseBridgeToMethod.asSingleFqName()
    val associatedObjectKey = FqName("kotlin.reflect.AssociatedObjectKey")
    val typedIntrinsicAnnotation = FqName("kotlin.native.internal.TypedIntrinsic")
}
