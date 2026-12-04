/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.name

@Suppress("ConstPropertyName")
object NativeStandardInteropNames {
    val cInteropPackage = FqName("kotlinx.cinterop")

    internal val COpaque: Name = Name.identifier("COpaque")
    internal val CStructVar: Name = Name.identifier("CStructVar")
    internal val ObjCObjectBase: Name = Name.identifier("ObjCObjectBase")
    internal val ObjCObject: Name = Name.identifier("ObjCObject")
    val ExperimentalForeignApi: Name = Name.identifier("ExperimentalForeignApi")

    val objCDirectClassId = ClassId(cInteropPackage, Name.identifier("ObjCDirect"))
    val objCMethodClassId = ClassId(cInteropPackage, Name.identifier("ObjCMethod"))
    val objCObjectClassId = ClassId(cInteropPackage, Name.identifier("ObjCObject"))
    val objCFactoryClassId = ClassId(cInteropPackage, Name.identifier("ObjCFactory"))
    val objCConstructorClassId = ClassId(cInteropPackage, Name.identifier("ObjCConstructor"))
    val externalObjCClassClassId = ClassId(cInteropPackage, Name.identifier("ExternalObjCClass"))
    val objCActionClassId = ClassId(cInteropPackage, Name.identifier("ObjCAction"))
    val objCOutletClassId = ClassId(cInteropPackage, Name.identifier("ObjCOutlet"))
    val objCOverrideInitClassId = ClassId(cInteropPackage, Name.identifier("ObjCObjectBase.OverrideInit"))
    val objCUnavailableClassId = ClassId(cInteropPackage, Name.identifier("ObjCUnavailable"))

    val CStructVarClassId = ClassId(cInteropPackage, CStructVar)
    val CEnumClassId = ClassId(cInteropPackage, Name.identifier("CEnum"))

    object Annotations {
        val objCSignatureOverrideClassId = ClassId(cInteropPackage, Name.identifier("ObjCSignatureOverride"))
    }

    object ForwardDeclarations {
        private val cNamesPackage = FqName("cnames")
        val cNamesStructsPackage: FqName = cNamesPackage.child(Name.identifier("structs"))

        private val objCNamesPackage = FqName("objcnames")
        val objCNamesClassesPackage: FqName = objCNamesPackage.child(Name.identifier("classes"))
        val objCNamesProtocolsPackage: FqName = objCNamesPackage.child(Name.identifier("protocols"))

        val syntheticPackages = setOf(cNamesPackage, objCNamesPackage)
    }

    const val cTypeDefinitionsFileName = "CTypeDefinitions"

    const val nativePointed = "NativePointed"
    const val cPointer = "CPointer"
    const val cValue = "CValue"
    const val cValuesRef = "CValuesRef"
    const val cEnumVar = "CEnumVar"
}
