@file:JvmName("clang")
@file:Suppress("UNUSED_VARIABLE", "UNUSED_EXPRESSION", "INVISIBLE_REFERENCE", "INVISIBLE_MEMBER", "DEPRECATION", "DEPRECATION_ERROR")
@file:OptIn(ExperimentalForeignApi::class)
package clang

import kotlinx.cinterop.*

// NOTE THIS FILE IS AUTO-GENERATED

@ExperimentalForeignApi
class CXOpaqueError(rawPtr: NativePtr) : COpaque(rawPtr) {
}

@CNaturalStruct("data", "private_flags")
@ExperimentalForeignApi
class CXString(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(16, 8)
    
    var data: COpaquePointer?
        get() = memberAt<COpaquePointerVar>(0).value
        set(value) { memberAt<COpaquePointerVar>(0).value = value }
    
    var private_flags: Int
        get() = memberAt<IntVar>(8).value
        set(value) { memberAt<IntVar>(8).value = value }
}

@CNaturalStruct("Strings", "Count")
@ExperimentalForeignApi
class CXStringSet(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(16, 8)
    
    var Strings: CPointer<CXString>?
        get() = memberAt<CPointerVar<CXString>>(0).value
        set(value) { memberAt<CPointerVar<CXString>>(0).value = value }
    
    var Count: Int
        get() = memberAt<IntVar>(8).value
        set(value) { memberAt<IntVar>(8).value = value }
}

@CNaturalStruct("Strings", "Count")
@ExperimentalForeignApi
class CXCStringArray(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(16, 8)
    
    var Strings: CPointer<CPointerVar<ByteVar>>?
        get() = memberAt<CPointerVar<CPointerVar<ByteVar>>>(0).value
        set(value) { memberAt<CPointerVar<CPointerVar<ByteVar>>>(0).value = value }
    
    var Count: size_t
        get() = memberAt<size_tVar>(8).value
        set(value) { memberAt<size_tVar>(8).value = value }
}

@ExperimentalForeignApi
class CXVirtualFileOverlayImpl(rawPtr: NativePtr) : COpaque(rawPtr) {
}

@ExperimentalForeignApi
class CXModuleMapDescriptorImpl(rawPtr: NativePtr) : COpaque(rawPtr) {
}

@CNaturalStruct("data")
@ExperimentalForeignApi
class CXFileUniqueID(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(24, 8)
    
    @CLength(3)
    val data: CArrayPointer<LongVar>
        get() = arrayMemberAt(0)
}

@CNaturalStruct("ptr_data", "int_data")
@ExperimentalForeignApi
class CXSourceLocation(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(24, 8)
    
    @CLength(2)
    val ptr_data: CArrayPointer<COpaquePointerVar>
        get() = arrayMemberAt(0)
    
    var int_data: Int
        get() = memberAt<IntVar>(16).value
        set(value) { memberAt<IntVar>(16).value = value }
}

@CNaturalStruct("ptr_data", "begin_int_data", "end_int_data")
@ExperimentalForeignApi
class CXSourceRange(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(24, 8)
    
    @CLength(2)
    val ptr_data: CArrayPointer<COpaquePointerVar>
        get() = arrayMemberAt(0)
    
    var begin_int_data: Int
        get() = memberAt<IntVar>(16).value
        set(value) { memberAt<IntVar>(16).value = value }
    
    var end_int_data: Int
        get() = memberAt<IntVar>(20).value
        set(value) { memberAt<IntVar>(20).value = value }
}

@CNaturalStruct("count", "ranges")
@ExperimentalForeignApi
class CXSourceRangeList(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(16, 8)
    
    var count: Int
        get() = memberAt<IntVar>(0).value
        set(value) { memberAt<IntVar>(0).value = value }
    
    var ranges: CPointer<CXSourceRange>?
        get() = memberAt<CPointerVar<CXSourceRange>>(8).value
        set(value) { memberAt<CPointerVar<CXSourceRange>>(8).value = value }
}

@ExperimentalForeignApi
class CXTargetInfoImpl(rawPtr: NativePtr) : COpaque(rawPtr) {
}

@ExperimentalForeignApi
class CXTranslationUnitImpl(rawPtr: NativePtr) : COpaque(rawPtr) {
}

@CNaturalStruct("Filename", "Contents", "Length")
@ExperimentalForeignApi
class CXUnsavedFile(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(24, 8)
    
    var Filename: CPointer<ByteVar>?
        get() = memberAt<CPointerVar<ByteVar>>(0).value
        set(value) { memberAt<CPointerVar<ByteVar>>(0).value = value }
    
    var Contents: CPointer<ByteVar>?
        get() = memberAt<CPointerVar<ByteVar>>(8).value
        set(value) { memberAt<CPointerVar<ByteVar>>(8).value = value }
    
    var Length: Long
        get() = memberAt<LongVar>(16).value
        set(value) { memberAt<LongVar>(16).value = value }
}

@CNaturalStruct("Major", "Minor", "Subminor")
@ExperimentalForeignApi
class CXVersion(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(12, 4)
    
    var Major: Int
        get() = memberAt<IntVar>(0).value
        set(value) { memberAt<IntVar>(0).value = value }
    
    var Minor: Int
        get() = memberAt<IntVar>(4).value
        set(value) { memberAt<IntVar>(4).value = value }
    
    var Subminor: Int
        get() = memberAt<IntVar>(8).value
        set(value) { memberAt<IntVar>(8).value = value }
}

@ExperimentalForeignApi
class CXIndexOptions(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(24, 8)
    
    var Size: Int
        get() = memberAt<IntVar>(0).value
        set(value) { memberAt<IntVar>(0).value = value }
    
    var ThreadBackgroundPriorityForIndexing: Byte
        get() = memberAt<ByteVar>(4).value
        set(value) { memberAt<ByteVar>(4).value = value }
    
    var ThreadBackgroundPriorityForEditing: Byte
        get() = memberAt<ByteVar>(5).value
        set(value) { memberAt<ByteVar>(5).value = value }
    
    var PreambleStoragePath: CPointer<ByteVar>?
        get() = memberAt<CPointerVar<ByteVar>>(8).value
        set(value) { memberAt<CPointerVar<ByteVar>>(8).value = value }
    
    var InvocationEmissionPath: CPointer<ByteVar>?
        get() = memberAt<CPointerVar<ByteVar>>(16).value
        set(value) { memberAt<CPointerVar<ByteVar>>(16).value = value }
}

@CNaturalStruct("kind", "amount")
@ExperimentalForeignApi
class CXTUResourceUsageEntry(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(16, 8)
    
    var kind: CXTUResourceUsageKind
        get() = memberAt<CXTUResourceUsageKind.Var>(0).value
        set(value) { memberAt<CXTUResourceUsageKind.Var>(0).value = value }
    
    var amount: Long
        get() = memberAt<LongVar>(8).value
        set(value) { memberAt<LongVar>(8).value = value }
}

@CNaturalStruct("data", "numEntries", "entries")
@ExperimentalForeignApi
class CXTUResourceUsage(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(24, 8)
    
    var data: COpaquePointer?
        get() = memberAt<COpaquePointerVar>(0).value
        set(value) { memberAt<COpaquePointerVar>(0).value = value }
    
    var numEntries: Int
        get() = memberAt<IntVar>(8).value
        set(value) { memberAt<IntVar>(8).value = value }
    
    var entries: CPointer<CXTUResourceUsageEntry>?
        get() = memberAt<CPointerVar<CXTUResourceUsageEntry>>(16).value
        set(value) { memberAt<CPointerVar<CXTUResourceUsageEntry>>(16).value = value }
}

@CNaturalStruct("kind", "xdata", "data")
@ExperimentalForeignApi
class CXCursor(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(32, 8)
    
    var kind: CXCursorKind
        get() = memberAt<CXCursorKind.Var>(0).value
        set(value) { memberAt<CXCursorKind.Var>(0).value = value }
    
    var xdata: Int
        get() = memberAt<IntVar>(4).value
        set(value) { memberAt<IntVar>(4).value = value }
    
    @CLength(3)
    val data: CArrayPointer<COpaquePointerVar>
        get() = arrayMemberAt(8)
}

@CNaturalStruct("Platform", "Introduced", "Deprecated", "Obsoleted", "Unavailable", "Message")
@ExperimentalForeignApi
class CXPlatformAvailability(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(72, 8)
    
    val Platform: CXString
        get() = memberAt(0)
    
    val Introduced: CXVersion
        get() = memberAt(16)
    
    val Deprecated: CXVersion
        get() = memberAt(28)
    
    val Obsoleted: CXVersion
        get() = memberAt(40)
    
    var Unavailable: Int
        get() = memberAt<IntVar>(52).value
        set(value) { memberAt<IntVar>(52).value = value }
    
    val Message: CXString
        get() = memberAt(56)
}

@ExperimentalForeignApi
class CXCursorSetImpl(rawPtr: NativePtr) : COpaque(rawPtr) {
}

@CNaturalStruct("kind", "data")
@ExperimentalForeignApi
class CXType(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(24, 8)
    
    var kind: CXTypeKind
        get() = memberAt<CXTypeKind.Var>(0).value
        set(value) { memberAt<CXTypeKind.Var>(0).value = value }
    
    @CLength(2)
    val data: CArrayPointer<COpaquePointerVar>
        get() = arrayMemberAt(8)
}

@ExperimentalForeignApi
class _CXChildVisitResult(rawPtr: NativePtr) : COpaque(rawPtr) {
}

@CNaturalStruct("int_data", "ptr_data")
@ExperimentalForeignApi
class CXToken(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(24, 8)
    
    @CLength(4)
    val int_data: CArrayPointer<IntVar>
        get() = arrayMemberAt(0)
    
    var ptr_data: COpaquePointer?
        get() = memberAt<COpaquePointerVar>(16).value
        set(value) { memberAt<COpaquePointerVar>(16).value = value }
}

@CNaturalStruct("CursorKind", "CompletionString")
@ExperimentalForeignApi
class CXCompletionResult(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(16, 8)
    
    var CursorKind: CXCursorKind
        get() = memberAt<CXCursorKind.Var>(0).value
        set(value) { memberAt<CXCursorKind.Var>(0).value = value }
    
    var CompletionString: CXCompletionString?
        get() = memberAt<CXCompletionStringVar>(8).value
        set(value) { memberAt<CXCompletionStringVar>(8).value = value }
}

@CNaturalStruct("Results", "NumResults")
@ExperimentalForeignApi
class CXCodeCompleteResults(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(16, 8)
    
    var Results: CPointer<CXCompletionResult>?
        get() = memberAt<CPointerVar<CXCompletionResult>>(0).value
        set(value) { memberAt<CPointerVar<CXCompletionResult>>(0).value = value }
    
    var NumResults: Int
        get() = memberAt<IntVar>(8).value
        set(value) { memberAt<IntVar>(8).value = value }
}

@CNaturalStruct("context", "visit")
@ExperimentalForeignApi
class CXCursorAndRangeVisitor(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(16, 8)
    
    var context: COpaquePointer?
        get() = memberAt<COpaquePointerVar>(0).value
        set(value) { memberAt<COpaquePointerVar>(0).value = value }
    
    var visit: CPointer<CFunction<(COpaquePointer?, CValue<CXCursor>, CValue<CXSourceRange>) -> CXVisitorResult>>?
        get() = memberAt<CPointerVar<CFunction<(COpaquePointer?, CValue<CXCursor>, CValue<CXSourceRange>) -> CXVisitorResult>>>(8).value
        set(value) { memberAt<CPointerVar<CFunction<(COpaquePointer?, CValue<CXCursor>, CValue<CXSourceRange>) -> CXVisitorResult>>>(8).value = value }
}

@ExperimentalForeignApi
class _CXCursorAndRangeVisitorBlock(rawPtr: NativePtr) : COpaque(rawPtr) {
}

@CNaturalStruct("ptr_data", "int_data")
@ExperimentalForeignApi
class CXIdxLoc(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(24, 8)
    
    @CLength(2)
    val ptr_data: CArrayPointer<COpaquePointerVar>
        get() = arrayMemberAt(0)
    
    var int_data: Int
        get() = memberAt<IntVar>(16).value
        set(value) { memberAt<IntVar>(16).value = value }
}

@CNaturalStruct("hashLoc", "filename", "file", "isImport", "isAngled", "isModuleImport")
@ExperimentalForeignApi
class CXIdxIncludedFileInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(56, 8)
    
    val hashLoc: CXIdxLoc
        get() = memberAt(0)
    
    var filename: CPointer<ByteVar>?
        get() = memberAt<CPointerVar<ByteVar>>(24).value
        set(value) { memberAt<CPointerVar<ByteVar>>(24).value = value }
    
    var file: CXFile?
        get() = memberAt<CXFileVar>(32).value
        set(value) { memberAt<CXFileVar>(32).value = value }
    
    var isImport: Int
        get() = memberAt<IntVar>(40).value
        set(value) { memberAt<IntVar>(40).value = value }
    
    var isAngled: Int
        get() = memberAt<IntVar>(44).value
        set(value) { memberAt<IntVar>(44).value = value }
    
    var isModuleImport: Int
        get() = memberAt<IntVar>(48).value
        set(value) { memberAt<IntVar>(48).value = value }
}

@CNaturalStruct("file", "module", "loc", "isImplicit")
@ExperimentalForeignApi
class CXIdxImportedASTFileInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(48, 8)
    
    var file: CXFile?
        get() = memberAt<CXFileVar>(0).value
        set(value) { memberAt<CXFileVar>(0).value = value }
    
    var module: CXModule?
        get() = memberAt<CXModuleVar>(8).value
        set(value) { memberAt<CXModuleVar>(8).value = value }
    
    val loc: CXIdxLoc
        get() = memberAt(16)
    
    var isImplicit: Int
        get() = memberAt<IntVar>(40).value
        set(value) { memberAt<IntVar>(40).value = value }
}

@CNaturalStruct("kind", "cursor", "loc")
@ExperimentalForeignApi
class CXIdxAttrInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(64, 8)
    
    var kind: CXIdxAttrKind
        get() = memberAt<CXIdxAttrKindVar>(0).value
        set(value) { memberAt<CXIdxAttrKindVar>(0).value = value }
    
    val cursor: CXCursor
        get() = memberAt(8)
    
    val loc: CXIdxLoc
        get() = memberAt(40)
}

@CNaturalStruct("kind", "templateKind", "lang", "name", "USR", "cursor", "attributes", "numAttributes")
@ExperimentalForeignApi
class CXIdxEntityInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(80, 8)
    
    var kind: CXIdxEntityKind
        get() = memberAt<CXIdxEntityKind.Var>(0).value
        set(value) { memberAt<CXIdxEntityKind.Var>(0).value = value }
    
    var templateKind: CXIdxEntityCXXTemplateKind
        get() = memberAt<CXIdxEntityCXXTemplateKindVar>(4).value
        set(value) { memberAt<CXIdxEntityCXXTemplateKindVar>(4).value = value }
    
    var lang: CXIdxEntityLanguage
        get() = memberAt<CXIdxEntityLanguageVar>(8).value
        set(value) { memberAt<CXIdxEntityLanguageVar>(8).value = value }
    
    var name: CPointer<ByteVar>?
        get() = memberAt<CPointerVar<ByteVar>>(16).value
        set(value) { memberAt<CPointerVar<ByteVar>>(16).value = value }
    
    var USR: CPointer<ByteVar>?
        get() = memberAt<CPointerVar<ByteVar>>(24).value
        set(value) { memberAt<CPointerVar<ByteVar>>(24).value = value }
    
    val cursor: CXCursor
        get() = memberAt(32)
    
    var attributes: CPointer<CPointerVar<CXIdxAttrInfo>>?
        get() = memberAt<CPointerVar<CPointerVar<CXIdxAttrInfo>>>(64).value
        set(value) { memberAt<CPointerVar<CPointerVar<CXIdxAttrInfo>>>(64).value = value }
    
    var numAttributes: Int
        get() = memberAt<IntVar>(72).value
        set(value) { memberAt<IntVar>(72).value = value }
}

@CNaturalStruct("cursor")
@ExperimentalForeignApi
class CXIdxContainerInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(32, 8)
    
    val cursor: CXCursor
        get() = memberAt(0)
}

@CNaturalStruct("attrInfo", "objcClass", "classCursor", "classLoc")
@ExperimentalForeignApi
class CXIdxIBOutletCollectionAttrInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(72, 8)
    
    var attrInfo: CPointer<CXIdxAttrInfo>?
        get() = memberAt<CPointerVar<CXIdxAttrInfo>>(0).value
        set(value) { memberAt<CPointerVar<CXIdxAttrInfo>>(0).value = value }
    
    var objcClass: CPointer<CXIdxEntityInfo>?
        get() = memberAt<CPointerVar<CXIdxEntityInfo>>(8).value
        set(value) { memberAt<CPointerVar<CXIdxEntityInfo>>(8).value = value }
    
    val classCursor: CXCursor
        get() = memberAt(16)
    
    val classLoc: CXIdxLoc
        get() = memberAt(48)
}

@CNaturalStruct("entityInfo", "cursor", "loc", "semanticContainer", "lexicalContainer", "isRedeclaration", "isDefinition", "isContainer", "declAsContainer", "isImplicit", "attributes", "numAttributes", "flags")
@ExperimentalForeignApi
class CXIdxDeclInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(128, 8)
    
    var entityInfo: CPointer<CXIdxEntityInfo>?
        get() = memberAt<CPointerVar<CXIdxEntityInfo>>(0).value
        set(value) { memberAt<CPointerVar<CXIdxEntityInfo>>(0).value = value }
    
    val cursor: CXCursor
        get() = memberAt(8)
    
    val loc: CXIdxLoc
        get() = memberAt(40)
    
    var semanticContainer: CPointer<CXIdxContainerInfo>?
        get() = memberAt<CPointerVar<CXIdxContainerInfo>>(64).value
        set(value) { memberAt<CPointerVar<CXIdxContainerInfo>>(64).value = value }
    
    var lexicalContainer: CPointer<CXIdxContainerInfo>?
        get() = memberAt<CPointerVar<CXIdxContainerInfo>>(72).value
        set(value) { memberAt<CPointerVar<CXIdxContainerInfo>>(72).value = value }
    
    var isRedeclaration: Int
        get() = memberAt<IntVar>(80).value
        set(value) { memberAt<IntVar>(80).value = value }
    
    var isDefinition: Int
        get() = memberAt<IntVar>(84).value
        set(value) { memberAt<IntVar>(84).value = value }
    
    var isContainer: Int
        get() = memberAt<IntVar>(88).value
        set(value) { memberAt<IntVar>(88).value = value }
    
    var declAsContainer: CPointer<CXIdxContainerInfo>?
        get() = memberAt<CPointerVar<CXIdxContainerInfo>>(96).value
        set(value) { memberAt<CPointerVar<CXIdxContainerInfo>>(96).value = value }
    
    var isImplicit: Int
        get() = memberAt<IntVar>(104).value
        set(value) { memberAt<IntVar>(104).value = value }
    
    var attributes: CPointer<CPointerVar<CXIdxAttrInfo>>?
        get() = memberAt<CPointerVar<CPointerVar<CXIdxAttrInfo>>>(112).value
        set(value) { memberAt<CPointerVar<CPointerVar<CXIdxAttrInfo>>>(112).value = value }
    
    var numAttributes: Int
        get() = memberAt<IntVar>(120).value
        set(value) { memberAt<IntVar>(120).value = value }
    
    var flags: Int
        get() = memberAt<IntVar>(124).value
        set(value) { memberAt<IntVar>(124).value = value }
}

@CNaturalStruct("declInfo", "kind")
@ExperimentalForeignApi
class CXIdxObjCContainerDeclInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(16, 8)
    
    var declInfo: CPointer<CXIdxDeclInfo>?
        get() = memberAt<CPointerVar<CXIdxDeclInfo>>(0).value
        set(value) { memberAt<CPointerVar<CXIdxDeclInfo>>(0).value = value }
    
    var kind: CXIdxObjCContainerKind
        get() = memberAt<CXIdxObjCContainerKindVar>(8).value
        set(value) { memberAt<CXIdxObjCContainerKindVar>(8).value = value }
}

@CNaturalStruct("base", "cursor", "loc")
@ExperimentalForeignApi
class CXIdxBaseClassInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(64, 8)
    
    var base: CPointer<CXIdxEntityInfo>?
        get() = memberAt<CPointerVar<CXIdxEntityInfo>>(0).value
        set(value) { memberAt<CPointerVar<CXIdxEntityInfo>>(0).value = value }
    
    val cursor: CXCursor
        get() = memberAt(8)
    
    val loc: CXIdxLoc
        get() = memberAt(40)
}

@CNaturalStruct("protocol", "cursor", "loc")
@ExperimentalForeignApi
class CXIdxObjCProtocolRefInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(64, 8)
    
    var protocol: CPointer<CXIdxEntityInfo>?
        get() = memberAt<CPointerVar<CXIdxEntityInfo>>(0).value
        set(value) { memberAt<CPointerVar<CXIdxEntityInfo>>(0).value = value }
    
    val cursor: CXCursor
        get() = memberAt(8)
    
    val loc: CXIdxLoc
        get() = memberAt(40)
}

@CNaturalStruct("protocols", "numProtocols")
@ExperimentalForeignApi
class CXIdxObjCProtocolRefListInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(16, 8)
    
    var protocols: CPointer<CPointerVar<CXIdxObjCProtocolRefInfo>>?
        get() = memberAt<CPointerVar<CPointerVar<CXIdxObjCProtocolRefInfo>>>(0).value
        set(value) { memberAt<CPointerVar<CPointerVar<CXIdxObjCProtocolRefInfo>>>(0).value = value }
    
    var numProtocols: Int
        get() = memberAt<IntVar>(8).value
        set(value) { memberAt<IntVar>(8).value = value }
}

@CNaturalStruct("containerInfo", "superInfo", "protocols")
@ExperimentalForeignApi
class CXIdxObjCInterfaceDeclInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(24, 8)
    
    var containerInfo: CPointer<CXIdxObjCContainerDeclInfo>?
        get() = memberAt<CPointerVar<CXIdxObjCContainerDeclInfo>>(0).value
        set(value) { memberAt<CPointerVar<CXIdxObjCContainerDeclInfo>>(0).value = value }
    
    var superInfo: CPointer<CXIdxBaseClassInfo>?
        get() = memberAt<CPointerVar<CXIdxBaseClassInfo>>(8).value
        set(value) { memberAt<CPointerVar<CXIdxBaseClassInfo>>(8).value = value }
    
    var protocols: CPointer<CXIdxObjCProtocolRefListInfo>?
        get() = memberAt<CPointerVar<CXIdxObjCProtocolRefListInfo>>(16).value
        set(value) { memberAt<CPointerVar<CXIdxObjCProtocolRefListInfo>>(16).value = value }
}

@CNaturalStruct("containerInfo", "objcClass", "classCursor", "classLoc", "protocols")
@ExperimentalForeignApi
class CXIdxObjCCategoryDeclInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(80, 8)
    
    var containerInfo: CPointer<CXIdxObjCContainerDeclInfo>?
        get() = memberAt<CPointerVar<CXIdxObjCContainerDeclInfo>>(0).value
        set(value) { memberAt<CPointerVar<CXIdxObjCContainerDeclInfo>>(0).value = value }
    
    var objcClass: CPointer<CXIdxEntityInfo>?
        get() = memberAt<CPointerVar<CXIdxEntityInfo>>(8).value
        set(value) { memberAt<CPointerVar<CXIdxEntityInfo>>(8).value = value }
    
    val classCursor: CXCursor
        get() = memberAt(16)
    
    val classLoc: CXIdxLoc
        get() = memberAt(48)
    
    var protocols: CPointer<CXIdxObjCProtocolRefListInfo>?
        get() = memberAt<CPointerVar<CXIdxObjCProtocolRefListInfo>>(72).value
        set(value) { memberAt<CPointerVar<CXIdxObjCProtocolRefListInfo>>(72).value = value }
}

@CNaturalStruct("declInfo", "getter", "setter")
@ExperimentalForeignApi
class CXIdxObjCPropertyDeclInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(24, 8)
    
    var declInfo: CPointer<CXIdxDeclInfo>?
        get() = memberAt<CPointerVar<CXIdxDeclInfo>>(0).value
        set(value) { memberAt<CPointerVar<CXIdxDeclInfo>>(0).value = value }
    
    var getter: CPointer<CXIdxEntityInfo>?
        get() = memberAt<CPointerVar<CXIdxEntityInfo>>(8).value
        set(value) { memberAt<CPointerVar<CXIdxEntityInfo>>(8).value = value }
    
    var setter: CPointer<CXIdxEntityInfo>?
        get() = memberAt<CPointerVar<CXIdxEntityInfo>>(16).value
        set(value) { memberAt<CPointerVar<CXIdxEntityInfo>>(16).value = value }
}

@CNaturalStruct("declInfo", "bases", "numBases")
@ExperimentalForeignApi
class CXIdxCXXClassDeclInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(24, 8)
    
    var declInfo: CPointer<CXIdxDeclInfo>?
        get() = memberAt<CPointerVar<CXIdxDeclInfo>>(0).value
        set(value) { memberAt<CPointerVar<CXIdxDeclInfo>>(0).value = value }
    
    var bases: CPointer<CPointerVar<CXIdxBaseClassInfo>>?
        get() = memberAt<CPointerVar<CPointerVar<CXIdxBaseClassInfo>>>(8).value
        set(value) { memberAt<CPointerVar<CPointerVar<CXIdxBaseClassInfo>>>(8).value = value }
    
    var numBases: Int
        get() = memberAt<IntVar>(16).value
        set(value) { memberAt<IntVar>(16).value = value }
}

@CNaturalStruct("kind", "cursor", "loc", "referencedEntity", "parentEntity", "container", "role")
@ExperimentalForeignApi
class CXIdxEntityRefInfo(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(96, 8)
    
    var kind: CXIdxEntityRefKind
        get() = memberAt<CXIdxEntityRefKindVar>(0).value
        set(value) { memberAt<CXIdxEntityRefKindVar>(0).value = value }
    
    val cursor: CXCursor
        get() = memberAt(8)
    
    val loc: CXIdxLoc
        get() = memberAt(40)
    
    var referencedEntity: CPointer<CXIdxEntityInfo>?
        get() = memberAt<CPointerVar<CXIdxEntityInfo>>(64).value
        set(value) { memberAt<CPointerVar<CXIdxEntityInfo>>(64).value = value }
    
    var parentEntity: CPointer<CXIdxEntityInfo>?
        get() = memberAt<CPointerVar<CXIdxEntityInfo>>(72).value
        set(value) { memberAt<CPointerVar<CXIdxEntityInfo>>(72).value = value }
    
    var container: CPointer<CXIdxContainerInfo>?
        get() = memberAt<CPointerVar<CXIdxContainerInfo>>(80).value
        set(value) { memberAt<CPointerVar<CXIdxContainerInfo>>(80).value = value }
    
    var role: CXSymbolRole
        get() = memberAt<CXSymbolRoleVar>(88).value
        set(value) { memberAt<CXSymbolRoleVar>(88).value = value }
}

@CNaturalStruct("abortQuery", "diagnostic", "enteredMainFile", "ppIncludedFile", "importedASTFile", "startedTranslationUnit", "indexDeclaration", "indexEntityReference")
@ExperimentalForeignApi
class IndexerCallbacks(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(64, 8)
    
    var abortQuery: CPointer<CFunction<(CXClientData?, COpaquePointer?) -> Int>>?
        get() = memberAt<CPointerVar<CFunction<(CXClientData?, COpaquePointer?) -> Int>>>(0).value
        set(value) { memberAt<CPointerVar<CFunction<(CXClientData?, COpaquePointer?) -> Int>>>(0).value = value }
    
    var diagnostic: CPointer<CFunction<(CXClientData?, CXDiagnosticSet?, COpaquePointer?) -> Unit>>?
        get() = memberAt<CPointerVar<CFunction<(CXClientData?, CXDiagnosticSet?, COpaquePointer?) -> Unit>>>(8).value
        set(value) { memberAt<CPointerVar<CFunction<(CXClientData?, CXDiagnosticSet?, COpaquePointer?) -> Unit>>>(8).value = value }
    
    var enteredMainFile: CPointer<CFunction<(CXClientData?, CXFile?, COpaquePointer?) -> CXIdxClientFile?>>?
        get() = memberAt<CPointerVar<CFunction<(CXClientData?, CXFile?, COpaquePointer?) -> CXIdxClientFile?>>>(16).value
        set(value) { memberAt<CPointerVar<CFunction<(CXClientData?, CXFile?, COpaquePointer?) -> CXIdxClientFile?>>>(16).value = value }
    
    var ppIncludedFile: CPointer<CFunction<(CXClientData?, CPointer<CXIdxIncludedFileInfo>?) -> CXIdxClientFile?>>?
        get() = memberAt<CPointerVar<CFunction<(CXClientData?, CPointer<CXIdxIncludedFileInfo>?) -> CXIdxClientFile?>>>(24).value
        set(value) { memberAt<CPointerVar<CFunction<(CXClientData?, CPointer<CXIdxIncludedFileInfo>?) -> CXIdxClientFile?>>>(24).value = value }
    
    var importedASTFile: CPointer<CFunction<(CXClientData?, CPointer<CXIdxImportedASTFileInfo>?) -> CXIdxClientASTFile?>>?
        get() = memberAt<CPointerVar<CFunction<(CXClientData?, CPointer<CXIdxImportedASTFileInfo>?) -> CXIdxClientASTFile?>>>(32).value
        set(value) { memberAt<CPointerVar<CFunction<(CXClientData?, CPointer<CXIdxImportedASTFileInfo>?) -> CXIdxClientASTFile?>>>(32).value = value }
    
    var startedTranslationUnit: CPointer<CFunction<(CXClientData?, COpaquePointer?) -> CXIdxClientContainer?>>?
        get() = memberAt<CPointerVar<CFunction<(CXClientData?, COpaquePointer?) -> CXIdxClientContainer?>>>(40).value
        set(value) { memberAt<CPointerVar<CFunction<(CXClientData?, COpaquePointer?) -> CXIdxClientContainer?>>>(40).value = value }
    
    var indexDeclaration: CPointer<CFunction<(CXClientData?, CPointer<CXIdxDeclInfo>?) -> Unit>>?
        get() = memberAt<CPointerVar<CFunction<(CXClientData?, CPointer<CXIdxDeclInfo>?) -> Unit>>>(48).value
        set(value) { memberAt<CPointerVar<CFunction<(CXClientData?, CPointer<CXIdxDeclInfo>?) -> Unit>>>(48).value = value }
    
    var indexEntityReference: CPointer<CFunction<(CXClientData?, CPointer<CXIdxEntityRefInfo>?) -> Unit>>?
        get() = memberAt<CPointerVar<CFunction<(CXClientData?, CPointer<CXIdxEntityRefInfo>?) -> Unit>>>(56).value
        set(value) { memberAt<CPointerVar<CFunction<(CXClientData?, CPointer<CXIdxEntityRefInfo>?) -> Unit>>>(56).value = value }
}

@CNaturalStruct("typeOpaquePtr")
@ExperimentalForeignApi
class CXTypeAttributes(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(8, 8)
    
    var typeOpaquePtr: COpaquePointer?
        get() = memberAt<COpaquePointerVar>(0).value
        set(value) { memberAt<COpaquePointerVar>(0).value = value }
}

@CNaturalStruct("data")
@ExperimentalForeignApi
class CString(rawPtr: NativePtr) : CStructVar(rawPtr) {
    
    @Deprecated("Use sizeOf\u003CT\u003E() or alignOf\u003CT\u003E() instead.", ReplaceWith(""), DeprecationLevel.ERROR)
    companion object : CStructVar.Type(8, 8)
    
    var data: CPointer<ByteVar>?
        get() = memberAt<CPointerVar<ByteVar>>(0).value
        set(value) { memberAt<CPointerVar<ByteVar>>(0).value = value }
}

@ExperimentalForeignApi
enum class CXErrorCode(value: Int) : CEnum {
    CXError_Success(0),
    CXError_Failure(1),
    CXError_Crashed(2),
    CXError_InvalidArguments(3),
    CXError_ASTReadError(4),
    CXError_RefactoringActionUnavailable(5),
    CXError_RefactoringNameSizeMismatch(6),
    CXError_RefactoringNameInvalid(7),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXErrorCode = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXErrorCode
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXDiagnosticSeverity(value: Int) : CEnum {
    CXDiagnostic_Ignored(0),
    CXDiagnostic_Note(1),
    CXDiagnostic_Warning(2),
    CXDiagnostic_Error(3),
    CXDiagnostic_Fatal(4),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXDiagnosticSeverity = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXDiagnosticSeverity
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXLoadDiag_Error(value: Int) : CEnum {
    CXLoadDiag_None(0),
    CXLoadDiag_Unknown(1),
    CXLoadDiag_CannotLoad(2),
    CXLoadDiag_InvalidFile(3),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXLoadDiag_Error = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXLoadDiag_Error
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXAvailabilityKind(value: Int) : CEnum {
    CXAvailability_Available(0),
    CXAvailability_Deprecated(1),
    CXAvailability_NotAvailable(2),
    CXAvailability_NotAccessible(3),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXAvailabilityKind = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXAvailabilityKind
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXCursor_ExceptionSpecificationKind(value: Int) : CEnum {
    CXCursor_ExceptionSpecificationKind_None(0),
    CXCursor_ExceptionSpecificationKind_DynamicNone(1),
    CXCursor_ExceptionSpecificationKind_Dynamic(2),
    CXCursor_ExceptionSpecificationKind_MSAny(3),
    CXCursor_ExceptionSpecificationKind_BasicNoexcept(4),
    CXCursor_ExceptionSpecificationKind_ComputedNoexcept(5),
    CXCursor_ExceptionSpecificationKind_Unevaluated(6),
    CXCursor_ExceptionSpecificationKind_Uninstantiated(7),
    CXCursor_ExceptionSpecificationKind_Unparsed(8),
    CXCursor_ExceptionSpecificationKind_NoThrow(9),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXCursor_ExceptionSpecificationKind = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXCursor_ExceptionSpecificationKind
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXSaveError(value: Int) : CEnum {
    CXSaveError_None(0),
    CXSaveError_Unknown(1),
    CXSaveError_TranslationErrors(2),
    CXSaveError_InvalidTU(3),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXSaveError = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXSaveError
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXTUResourceUsageKind(value: Int) : CEnum {
    CXTUResourceUsage_AST(1),
    CXTUResourceUsage_Identifiers(2),
    CXTUResourceUsage_Selectors(3),
    CXTUResourceUsage_GlobalCompletionResults(4),
    CXTUResourceUsage_SourceManagerContentCache(5),
    CXTUResourceUsage_AST_SideTables(6),
    CXTUResourceUsage_SourceManager_Membuffer_Malloc(7),
    CXTUResourceUsage_SourceManager_Membuffer_MMap(8),
    CXTUResourceUsage_ExternalASTSource_Membuffer_Malloc(9),
    CXTUResourceUsage_ExternalASTSource_Membuffer_MMap(10),
    CXTUResourceUsage_Preprocessor(11),
    CXTUResourceUsage_PreprocessingRecord(12),
    CXTUResourceUsage_SourceManager_DataStructures(13),
    CXTUResourceUsage_Preprocessor_HeaderSearch(14),
    ;
    
    companion object {
        
        val CXTUResourceUsage_MEMORY_IN_BYTES_BEGIN: CXTUResourceUsageKind
            get() = CXTUResourceUsage_AST
        
        val CXTUResourceUsage_First: CXTUResourceUsageKind
            get() = CXTUResourceUsage_AST
        
        val CXTUResourceUsage_MEMORY_IN_BYTES_END: CXTUResourceUsageKind
            get() = CXTUResourceUsage_Preprocessor_HeaderSearch
        
        val CXTUResourceUsage_Last: CXTUResourceUsageKind
            get() = CXTUResourceUsage_Preprocessor_HeaderSearch
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXTUResourceUsageKind = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXTUResourceUsageKind
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXCursorKind(value: Int) : CEnum {
    CXCursor_UnexposedDecl(1),
    CXCursor_StructDecl(2),
    CXCursor_UnionDecl(3),
    CXCursor_ClassDecl(4),
    CXCursor_EnumDecl(5),
    CXCursor_FieldDecl(6),
    CXCursor_EnumConstantDecl(7),
    CXCursor_FunctionDecl(8),
    CXCursor_VarDecl(9),
    CXCursor_ParmDecl(10),
    CXCursor_ObjCInterfaceDecl(11),
    CXCursor_ObjCCategoryDecl(12),
    CXCursor_ObjCProtocolDecl(13),
    CXCursor_ObjCPropertyDecl(14),
    CXCursor_ObjCIvarDecl(15),
    CXCursor_ObjCInstanceMethodDecl(16),
    CXCursor_ObjCClassMethodDecl(17),
    CXCursor_ObjCImplementationDecl(18),
    CXCursor_ObjCCategoryImplDecl(19),
    CXCursor_TypedefDecl(20),
    CXCursor_CXXMethod(21),
    CXCursor_Namespace(22),
    CXCursor_LinkageSpec(23),
    CXCursor_Constructor(24),
    CXCursor_Destructor(25),
    CXCursor_ConversionFunction(26),
    CXCursor_TemplateTypeParameter(27),
    CXCursor_NonTypeTemplateParameter(28),
    CXCursor_TemplateTemplateParameter(29),
    CXCursor_FunctionTemplate(30),
    CXCursor_ClassTemplate(31),
    CXCursor_ClassTemplatePartialSpecialization(32),
    CXCursor_NamespaceAlias(33),
    CXCursor_UsingDirective(34),
    CXCursor_UsingDeclaration(35),
    CXCursor_TypeAliasDecl(36),
    CXCursor_ObjCSynthesizeDecl(37),
    CXCursor_ObjCDynamicDecl(38),
    CXCursor_CXXAccessSpecifier(39),
    CXCursor_ObjCSuperClassRef(40),
    CXCursor_ObjCProtocolRef(41),
    CXCursor_ObjCClassRef(42),
    CXCursor_TypeRef(43),
    CXCursor_CXXBaseSpecifier(44),
    CXCursor_TemplateRef(45),
    CXCursor_NamespaceRef(46),
    CXCursor_MemberRef(47),
    CXCursor_LabelRef(48),
    CXCursor_OverloadedDeclRef(49),
    CXCursor_VariableRef(50),
    CXCursor_InvalidFile(70),
    CXCursor_NoDeclFound(71),
    CXCursor_NotImplemented(72),
    CXCursor_InvalidCode(73),
    CXCursor_UnexposedExpr(100),
    CXCursor_DeclRefExpr(101),
    CXCursor_MemberRefExpr(102),
    CXCursor_CallExpr(103),
    CXCursor_ObjCMessageExpr(104),
    CXCursor_BlockExpr(105),
    CXCursor_IntegerLiteral(106),
    CXCursor_FloatingLiteral(107),
    CXCursor_ImaginaryLiteral(108),
    CXCursor_StringLiteral(109),
    CXCursor_CharacterLiteral(110),
    CXCursor_ParenExpr(111),
    CXCursor_UnaryOperator(112),
    CXCursor_ArraySubscriptExpr(113),
    CXCursor_BinaryOperator(114),
    CXCursor_CompoundAssignOperator(115),
    CXCursor_ConditionalOperator(116),
    CXCursor_CStyleCastExpr(117),
    CXCursor_CompoundLiteralExpr(118),
    CXCursor_InitListExpr(119),
    CXCursor_AddrLabelExpr(120),
    CXCursor_StmtExpr(121),
    CXCursor_GenericSelectionExpr(122),
    CXCursor_GNUNullExpr(123),
    CXCursor_CXXStaticCastExpr(124),
    CXCursor_CXXDynamicCastExpr(125),
    CXCursor_CXXReinterpretCastExpr(126),
    CXCursor_CXXConstCastExpr(127),
    CXCursor_CXXFunctionalCastExpr(128),
    CXCursor_CXXTypeidExpr(129),
    CXCursor_CXXBoolLiteralExpr(130),
    CXCursor_CXXNullPtrLiteralExpr(131),
    CXCursor_CXXThisExpr(132),
    CXCursor_CXXThrowExpr(133),
    CXCursor_CXXNewExpr(134),
    CXCursor_CXXDeleteExpr(135),
    CXCursor_UnaryExpr(136),
    CXCursor_ObjCStringLiteral(137),
    CXCursor_ObjCEncodeExpr(138),
    CXCursor_ObjCSelectorExpr(139),
    CXCursor_ObjCProtocolExpr(140),
    CXCursor_ObjCBridgedCastExpr(141),
    CXCursor_PackExpansionExpr(142),
    CXCursor_SizeOfPackExpr(143),
    CXCursor_LambdaExpr(144),
    CXCursor_ObjCBoolLiteralExpr(145),
    CXCursor_ObjCSelfExpr(146),
    CXCursor_ArraySectionExpr(147),
    CXCursor_ObjCAvailabilityCheckExpr(148),
    CXCursor_FixedPointLiteral(149),
    CXCursor_OMPArrayShapingExpr(150),
    CXCursor_OMPIteratorExpr(151),
    CXCursor_CXXAddrspaceCastExpr(152),
    CXCursor_ConceptSpecializationExpr(153),
    CXCursor_RequiresExpr(154),
    CXCursor_CXXParenListInitExpr(155),
    CXCursor_PackIndexingExpr(156),
    CXCursor_ForgePtrExpr(198),
    CXCursor_GetBoundExpr(199),
    CXCursor_UnexposedStmt(200),
    CXCursor_LabelStmt(201),
    CXCursor_CompoundStmt(202),
    CXCursor_CaseStmt(203),
    CXCursor_DefaultStmt(204),
    CXCursor_IfStmt(205),
    CXCursor_SwitchStmt(206),
    CXCursor_WhileStmt(207),
    CXCursor_DoStmt(208),
    CXCursor_ForStmt(209),
    CXCursor_GotoStmt(210),
    CXCursor_IndirectGotoStmt(211),
    CXCursor_ContinueStmt(212),
    CXCursor_BreakStmt(213),
    CXCursor_ReturnStmt(214),
    CXCursor_GCCAsmStmt(215),
    CXCursor_ObjCAtTryStmt(216),
    CXCursor_ObjCAtCatchStmt(217),
    CXCursor_ObjCAtFinallyStmt(218),
    CXCursor_ObjCAtThrowStmt(219),
    CXCursor_ObjCAtSynchronizedStmt(220),
    CXCursor_ObjCAutoreleasePoolStmt(221),
    CXCursor_ObjCForCollectionStmt(222),
    CXCursor_CXXCatchStmt(223),
    CXCursor_CXXTryStmt(224),
    CXCursor_CXXForRangeStmt(225),
    CXCursor_SEHTryStmt(226),
    CXCursor_SEHExceptStmt(227),
    CXCursor_SEHFinallyStmt(228),
    CXCursor_MSAsmStmt(229),
    CXCursor_NullStmt(230),
    CXCursor_DeclStmt(231),
    CXCursor_OMPParallelDirective(232),
    CXCursor_OMPSimdDirective(233),
    CXCursor_OMPForDirective(234),
    CXCursor_OMPSectionsDirective(235),
    CXCursor_OMPSectionDirective(236),
    CXCursor_OMPSingleDirective(237),
    CXCursor_OMPParallelForDirective(238),
    CXCursor_OMPParallelSectionsDirective(239),
    CXCursor_OMPTaskDirective(240),
    CXCursor_OMPMasterDirective(241),
    CXCursor_OMPCriticalDirective(242),
    CXCursor_OMPTaskyieldDirective(243),
    CXCursor_OMPBarrierDirective(244),
    CXCursor_OMPTaskwaitDirective(245),
    CXCursor_OMPFlushDirective(246),
    CXCursor_SEHLeaveStmt(247),
    CXCursor_OMPOrderedDirective(248),
    CXCursor_OMPAtomicDirective(249),
    CXCursor_OMPForSimdDirective(250),
    CXCursor_OMPParallelForSimdDirective(251),
    CXCursor_OMPTargetDirective(252),
    CXCursor_OMPTeamsDirective(253),
    CXCursor_OMPTaskgroupDirective(254),
    CXCursor_OMPCancellationPointDirective(255),
    CXCursor_OMPCancelDirective(256),
    CXCursor_OMPTargetDataDirective(257),
    CXCursor_OMPTaskLoopDirective(258),
    CXCursor_OMPTaskLoopSimdDirective(259),
    CXCursor_OMPDistributeDirective(260),
    CXCursor_OMPTargetEnterDataDirective(261),
    CXCursor_OMPTargetExitDataDirective(262),
    CXCursor_OMPTargetParallelDirective(263),
    CXCursor_OMPTargetParallelForDirective(264),
    CXCursor_OMPTargetUpdateDirective(265),
    CXCursor_OMPDistributeParallelForDirective(266),
    CXCursor_OMPDistributeParallelForSimdDirective(267),
    CXCursor_OMPDistributeSimdDirective(268),
    CXCursor_OMPTargetParallelForSimdDirective(269),
    CXCursor_OMPTargetSimdDirective(270),
    CXCursor_OMPTeamsDistributeDirective(271),
    CXCursor_OMPTeamsDistributeSimdDirective(272),
    CXCursor_OMPTeamsDistributeParallelForSimdDirective(273),
    CXCursor_OMPTeamsDistributeParallelForDirective(274),
    CXCursor_OMPTargetTeamsDirective(275),
    CXCursor_OMPTargetTeamsDistributeDirective(276),
    CXCursor_OMPTargetTeamsDistributeParallelForDirective(277),
    CXCursor_OMPTargetTeamsDistributeParallelForSimdDirective(278),
    CXCursor_OMPTargetTeamsDistributeSimdDirective(279),
    CXCursor_BuiltinBitCastExpr(280),
    CXCursor_OMPMasterTaskLoopDirective(281),
    CXCursor_OMPParallelMasterTaskLoopDirective(282),
    CXCursor_OMPMasterTaskLoopSimdDirective(283),
    CXCursor_OMPParallelMasterTaskLoopSimdDirective(284),
    CXCursor_OMPParallelMasterDirective(285),
    CXCursor_OMPDepobjDirective(286),
    CXCursor_OMPScanDirective(287),
    CXCursor_OMPTileDirective(288),
    CXCursor_OMPCanonicalLoop(289),
    CXCursor_OMPInteropDirective(290),
    CXCursor_OMPDispatchDirective(291),
    CXCursor_OMPMaskedDirective(292),
    CXCursor_OMPUnrollDirective(293),
    CXCursor_OMPMetaDirective(294),
    CXCursor_OMPGenericLoopDirective(295),
    CXCursor_OMPTeamsGenericLoopDirective(296),
    CXCursor_OMPTargetTeamsGenericLoopDirective(297),
    CXCursor_OMPParallelGenericLoopDirective(298),
    CXCursor_OMPTargetParallelGenericLoopDirective(299),
    CXCursor_OMPParallelMaskedDirective(300),
    CXCursor_OMPMaskedTaskLoopDirective(301),
    CXCursor_OMPMaskedTaskLoopSimdDirective(302),
    CXCursor_OMPParallelMaskedTaskLoopDirective(303),
    CXCursor_OMPParallelMaskedTaskLoopSimdDirective(304),
    CXCursor_OMPErrorDirective(305),
    CXCursor_OMPScopeDirective(306),
    CXCursor_OMPReverseDirective(307),
    CXCursor_OMPInterchangeDirective(308),
    CXCursor_OMPAssumeDirective(309),
    CXCursor_OMPStripeDirective(310),
    CXCursor_OpenACCComputeConstruct(320),
    CXCursor_OpenACCLoopConstruct(321),
    CXCursor_OpenACCCombinedConstruct(322),
    CXCursor_OpenACCDataConstruct(323),
    CXCursor_OpenACCEnterDataConstruct(324),
    CXCursor_OpenACCExitDataConstruct(325),
    CXCursor_OpenACCHostDataConstruct(326),
    CXCursor_OpenACCWaitConstruct(327),
    CXCursor_OpenACCInitConstruct(328),
    CXCursor_OpenACCShutdownConstruct(329),
    CXCursor_OpenACCSetConstruct(330),
    CXCursor_OpenACCUpdateConstruct(331),
    CXCursor_OpenACCAtomicConstruct(332),
    CXCursor_OpenACCCacheConstruct(333),
    CXCursor_TranslationUnit(350),
    CXCursor_UnexposedAttr(400),
    CXCursor_IBActionAttr(401),
    CXCursor_IBOutletAttr(402),
    CXCursor_IBOutletCollectionAttr(403),
    CXCursor_CXXFinalAttr(404),
    CXCursor_CXXOverrideAttr(405),
    CXCursor_AnnotateAttr(406),
    CXCursor_AsmLabelAttr(407),
    CXCursor_PackedAttr(408),
    CXCursor_PureAttr(409),
    CXCursor_ConstAttr(410),
    CXCursor_NoDuplicateAttr(411),
    CXCursor_CUDAConstantAttr(412),
    CXCursor_CUDADeviceAttr(413),
    CXCursor_CUDAGlobalAttr(414),
    CXCursor_CUDAHostAttr(415),
    CXCursor_CUDASharedAttr(416),
    CXCursor_VisibilityAttr(417),
    CXCursor_DLLExport(418),
    CXCursor_DLLImport(419),
    CXCursor_NSReturnsRetained(420),
    CXCursor_NSReturnsNotRetained(421),
    CXCursor_NSReturnsAutoreleased(422),
    CXCursor_NSConsumesSelf(423),
    CXCursor_NSConsumed(424),
    CXCursor_ObjCException(425),
    CXCursor_ObjCNSObject(426),
    CXCursor_ObjCIndependentClass(427),
    CXCursor_ObjCPreciseLifetime(428),
    CXCursor_ObjCReturnsInnerPointer(429),
    CXCursor_ObjCRequiresSuper(430),
    CXCursor_ObjCRootClass(431),
    CXCursor_ObjCSubclassingRestricted(432),
    CXCursor_ObjCExplicitProtocolImpl(433),
    CXCursor_ObjCDesignatedInitializer(434),
    CXCursor_ObjCRuntimeVisible(435),
    CXCursor_ObjCBoxable(436),
    CXCursor_FlagEnum(437),
    CXCursor_ConvergentAttr(438),
    CXCursor_WarnUnusedAttr(439),
    CXCursor_WarnUnusedResultAttr(440),
    CXCursor_AlignedAttr(441),
    CXCursor_PreprocessingDirective(500),
    CXCursor_MacroDefinition(501),
    CXCursor_MacroExpansion(502),
    CXCursor_InclusionDirective(503),
    CXCursor_ModuleImportDecl(600),
    CXCursor_TypeAliasTemplateDecl(601),
    CXCursor_StaticAssert(602),
    CXCursor_FriendDecl(603),
    CXCursor_ConceptDecl(604),
    CXCursor_OverloadCandidate(700),
    ;
    
    companion object {
        
        val CXCursor_FirstDecl: CXCursorKind
            get() = CXCursor_UnexposedDecl
        
        val CXCursor_LastDecl: CXCursorKind
            get() = CXCursor_CXXAccessSpecifier
        
        val CXCursor_FirstRef: CXCursorKind
            get() = CXCursor_ObjCSuperClassRef
        
        val CXCursor_LastRef: CXCursorKind
            get() = CXCursor_VariableRef
        
        val CXCursor_FirstInvalid: CXCursorKind
            get() = CXCursor_InvalidFile
        
        val CXCursor_LastInvalid: CXCursorKind
            get() = CXCursor_InvalidCode
        
        val CXCursor_FirstExpr: CXCursorKind
            get() = CXCursor_UnexposedExpr
        
        val CXCursor_LastExpr: CXCursorKind
            get() = CXCursor_GetBoundExpr
        
        val CXCursor_FirstStmt: CXCursorKind
            get() = CXCursor_UnexposedStmt
        
        val CXCursor_AsmStmt: CXCursorKind
            get() = CXCursor_GCCAsmStmt
        
        val CXCursor_LastStmt: CXCursorKind
            get() = CXCursor_OpenACCCacheConstruct
        
        val CXCursor_FirstAttr: CXCursorKind
            get() = CXCursor_UnexposedAttr
        
        val CXCursor_LastAttr: CXCursorKind
            get() = CXCursor_AlignedAttr
        
        val CXCursor_FirstPreprocessing: CXCursorKind
            get() = CXCursor_PreprocessingDirective
        
        val CXCursor_MacroInstantiation: CXCursorKind
            get() = CXCursor_MacroExpansion
        
        val CXCursor_LastPreprocessing: CXCursorKind
            get() = CXCursor_InclusionDirective
        
        val CXCursor_FirstExtraDecl: CXCursorKind
            get() = CXCursor_ModuleImportDecl
        
        val CXCursor_LastExtraDecl: CXCursorKind
            get() = CXCursor_ConceptDecl
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXCursorKind = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXCursorKind
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXLinkageKind(value: Int) : CEnum {
    CXLinkage_Invalid(0),
    CXLinkage_NoLinkage(1),
    CXLinkage_Internal(2),
    CXLinkage_UniqueExternal(3),
    CXLinkage_External(4),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXLinkageKind = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXLinkageKind
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXVisibilityKind(value: Int) : CEnum {
    CXVisibility_Invalid(0),
    CXVisibility_Hidden(1),
    CXVisibility_Protected(2),
    CXVisibility_Default(3),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXVisibilityKind = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXVisibilityKind
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXLanguageKind(value: Int) : CEnum {
    CXLanguage_Invalid(0),
    CXLanguage_C(1),
    CXLanguage_ObjC(2),
    CXLanguage_CPlusPlus(3),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXLanguageKind = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXLanguageKind
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXTypeKind(value: Int) : CEnum {
    CXType_Invalid(0),
    CXType_Unexposed(1),
    CXType_Void(2),
    CXType_Bool(3),
    CXType_Char_U(4),
    CXType_UChar(5),
    CXType_Char16(6),
    CXType_Char32(7),
    CXType_UShort(8),
    CXType_UInt(9),
    CXType_ULong(10),
    CXType_ULongLong(11),
    CXType_UInt128(12),
    CXType_Char_S(13),
    CXType_SChar(14),
    CXType_WChar(15),
    CXType_Short(16),
    CXType_Int(17),
    CXType_Long(18),
    CXType_LongLong(19),
    CXType_Int128(20),
    CXType_Float(21),
    CXType_Double(22),
    CXType_LongDouble(23),
    CXType_NullPtr(24),
    CXType_Overload(25),
    CXType_Dependent(26),
    CXType_ObjCId(27),
    CXType_ObjCClass(28),
    CXType_ObjCSel(29),
    CXType_Float128(30),
    CXType_Half(31),
    CXType_Float16(32),
    CXType_ShortAccum(33),
    CXType_Accum(34),
    CXType_LongAccum(35),
    CXType_UShortAccum(36),
    CXType_UAccum(37),
    CXType_ULongAccum(38),
    CXType_BFloat16(39),
    CXType_Ibm128(40),
    CXType_Complex(100),
    CXType_Pointer(101),
    CXType_BlockPointer(102),
    CXType_LValueReference(103),
    CXType_RValueReference(104),
    CXType_Record(105),
    CXType_Enum(106),
    CXType_Typedef(107),
    CXType_ObjCInterface(108),
    CXType_ObjCObjectPointer(109),
    CXType_FunctionNoProto(110),
    CXType_FunctionProto(111),
    CXType_ConstantArray(112),
    CXType_Vector(113),
    CXType_IncompleteArray(114),
    CXType_VariableArray(115),
    CXType_DependentSizedArray(116),
    CXType_MemberPointer(117),
    CXType_Auto(118),
    CXType_Elaborated(119),
    CXType_Pipe(120),
    CXType_OCLImage1dRO(121),
    CXType_OCLImage1dArrayRO(122),
    CXType_OCLImage1dBufferRO(123),
    CXType_OCLImage2dRO(124),
    CXType_OCLImage2dArrayRO(125),
    CXType_OCLImage2dDepthRO(126),
    CXType_OCLImage2dArrayDepthRO(127),
    CXType_OCLImage2dMSAARO(128),
    CXType_OCLImage2dArrayMSAARO(129),
    CXType_OCLImage2dMSAADepthRO(130),
    CXType_OCLImage2dArrayMSAADepthRO(131),
    CXType_OCLImage3dRO(132),
    CXType_OCLImage1dWO(133),
    CXType_OCLImage1dArrayWO(134),
    CXType_OCLImage1dBufferWO(135),
    CXType_OCLImage2dWO(136),
    CXType_OCLImage2dArrayWO(137),
    CXType_OCLImage2dDepthWO(138),
    CXType_OCLImage2dArrayDepthWO(139),
    CXType_OCLImage2dMSAAWO(140),
    CXType_OCLImage2dArrayMSAAWO(141),
    CXType_OCLImage2dMSAADepthWO(142),
    CXType_OCLImage2dArrayMSAADepthWO(143),
    CXType_OCLImage3dWO(144),
    CXType_OCLImage1dRW(145),
    CXType_OCLImage1dArrayRW(146),
    CXType_OCLImage1dBufferRW(147),
    CXType_OCLImage2dRW(148),
    CXType_OCLImage2dArrayRW(149),
    CXType_OCLImage2dDepthRW(150),
    CXType_OCLImage2dArrayDepthRW(151),
    CXType_OCLImage2dMSAARW(152),
    CXType_OCLImage2dArrayMSAARW(153),
    CXType_OCLImage2dMSAADepthRW(154),
    CXType_OCLImage2dArrayMSAADepthRW(155),
    CXType_OCLImage3dRW(156),
    CXType_OCLSampler(157),
    CXType_OCLEvent(158),
    CXType_OCLQueue(159),
    CXType_OCLReserveID(160),
    CXType_ObjCObject(161),
    CXType_ObjCTypeParam(162),
    CXType_Attributed(163),
    CXType_OCLIntelSubgroupAVCMcePayload(164),
    CXType_OCLIntelSubgroupAVCImePayload(165),
    CXType_OCLIntelSubgroupAVCRefPayload(166),
    CXType_OCLIntelSubgroupAVCSicPayload(167),
    CXType_OCLIntelSubgroupAVCMceResult(168),
    CXType_OCLIntelSubgroupAVCImeResult(169),
    CXType_OCLIntelSubgroupAVCRefResult(170),
    CXType_OCLIntelSubgroupAVCSicResult(171),
    CXType_OCLIntelSubgroupAVCImeResultSingleReferenceStreamout(172),
    CXType_OCLIntelSubgroupAVCImeResultDualReferenceStreamout(173),
    CXType_OCLIntelSubgroupAVCImeSingleRefStreamin(174),
    CXType_OCLIntelSubgroupAVCImeDualRefStreamin(175),
    CXType_ExtVector(176),
    CXType_Atomic(177),
    CXType_BTFTagAttributed(178),
    CXType_HLSLResource(179),
    CXType_HLSLAttributedResource(180),
    CXType_HLSLInlineSpirv(181),
    ;
    
    companion object {
        
        val CXType_FirstBuiltin: CXTypeKind
            get() = CXType_Void
        
        val CXType_LastBuiltin: CXTypeKind
            get() = CXType_Ibm128
        
        val CXType_OCLIntelSubgroupAVCImeResultSingleRefStreamout: CXTypeKind
            get() = CXType_OCLIntelSubgroupAVCImeResultSingleReferenceStreamout
        
        val CXType_OCLIntelSubgroupAVCImeResultDualRefStreamout: CXTypeKind
            get() = CXType_OCLIntelSubgroupAVCImeResultDualReferenceStreamout
        
        val CXType_OCLIntelSubgroupAVCImeSingleReferenceStreamin: CXTypeKind
            get() = CXType_OCLIntelSubgroupAVCImeSingleRefStreamin
        
        val CXType_OCLIntelSubgroupAVCImeDualReferenceStreamin: CXTypeKind
            get() = CXType_OCLIntelSubgroupAVCImeDualRefStreamin
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXTypeKind = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXTypeKind
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXCallingConv(value: Int) : CEnum {
    CXCallingConv_Default(0),
    CXCallingConv_C(1),
    CXCallingConv_X86StdCall(2),
    CXCallingConv_X86FastCall(3),
    CXCallingConv_X86ThisCall(4),
    CXCallingConv_X86Pascal(5),
    CXCallingConv_AAPCS(6),
    CXCallingConv_AAPCS_VFP(7),
    CXCallingConv_X86RegCall(8),
    CXCallingConv_IntelOclBicc(9),
    CXCallingConv_Win64(10),
    CXCallingConv_X86_64SysV(11),
    CXCallingConv_X86VectorCall(12),
    CXCallingConv_Swift(13),
    CXCallingConv_PreserveMost(14),
    CXCallingConv_PreserveAll(15),
    CXCallingConv_AArch64VectorCall(16),
    CXCallingConv_SwiftAsync(17),
    CXCallingConv_AArch64SVEPCS(18),
    CXCallingConv_M68kRTD(19),
    CXCallingConv_PreserveNone(20),
    CXCallingConv_RISCVVectorCall(21),
    CXCallingConv_RISCVVLSCall_32(22),
    CXCallingConv_RISCVVLSCall_64(23),
    CXCallingConv_RISCVVLSCall_128(24),
    CXCallingConv_RISCVVLSCall_256(25),
    CXCallingConv_RISCVVLSCall_512(26),
    CXCallingConv_RISCVVLSCall_1024(27),
    CXCallingConv_RISCVVLSCall_2048(28),
    CXCallingConv_RISCVVLSCall_4096(29),
    CXCallingConv_RISCVVLSCall_8192(30),
    CXCallingConv_RISCVVLSCall_16384(31),
    CXCallingConv_RISCVVLSCall_32768(32),
    CXCallingConv_RISCVVLSCall_65536(33),
    CXCallingConv_Invalid(100),
    CXCallingConv_Unexposed(200),
    ;
    
    companion object {
        
        val CXCallingConv_X86_64Win64: CXCallingConv
            get() = CXCallingConv_Win64
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXCallingConv = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXCallingConv
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXTemplateArgumentKind(value: Int) : CEnum {
    CXTemplateArgumentKind_Null(0),
    CXTemplateArgumentKind_Type(1),
    CXTemplateArgumentKind_Declaration(2),
    CXTemplateArgumentKind_NullPtr(3),
    CXTemplateArgumentKind_Integral(4),
    CXTemplateArgumentKind_Template(5),
    CXTemplateArgumentKind_TemplateExpansion(6),
    CXTemplateArgumentKind_Expression(7),
    CXTemplateArgumentKind_Pack(8),
    CXTemplateArgumentKind_Invalid(9),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXTemplateArgumentKind = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXTemplateArgumentKind
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CX_CXXAccessSpecifier(value: Int) : CEnum {
    CX_CXXInvalidAccessSpecifier(0),
    CX_CXXPublic(1),
    CX_CXXProtected(2),
    CX_CXXPrivate(3),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CX_CXXAccessSpecifier = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CX_CXXAccessSpecifier
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CX_StorageClass(value: Int) : CEnum {
    CX_SC_Invalid(0),
    CX_SC_None(1),
    CX_SC_Extern(2),
    CX_SC_Static(3),
    CX_SC_PrivateExtern(4),
    CX_SC_OpenCLWorkGroupLocal(5),
    CX_SC_Auto(6),
    CX_SC_Register(7),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CX_StorageClass = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CX_StorageClass
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXChildVisitResult(value: Int) : CEnum {
    CXChildVisit_Break(0),
    CXChildVisit_Continue(1),
    CXChildVisit_Recurse(2),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXChildVisitResult = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXChildVisitResult
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXTokenKind(value: Int) : CEnum {
    CXToken_Punctuation(0),
    CXToken_Keyword(1),
    CXToken_Identifier(2),
    CXToken_Literal(3),
    CXToken_Comment(4),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXTokenKind = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXTokenKind
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXCompletionChunkKind(value: Int) : CEnum {
    CXCompletionChunk_Optional(0),
    CXCompletionChunk_TypedText(1),
    CXCompletionChunk_Text(2),
    CXCompletionChunk_Placeholder(3),
    CXCompletionChunk_Informative(4),
    CXCompletionChunk_CurrentParameter(5),
    CXCompletionChunk_LeftParen(6),
    CXCompletionChunk_RightParen(7),
    CXCompletionChunk_LeftBracket(8),
    CXCompletionChunk_RightBracket(9),
    CXCompletionChunk_LeftBrace(10),
    CXCompletionChunk_RightBrace(11),
    CXCompletionChunk_LeftAngle(12),
    CXCompletionChunk_RightAngle(13),
    CXCompletionChunk_Comma(14),
    CXCompletionChunk_ResultType(15),
    CXCompletionChunk_Colon(16),
    CXCompletionChunk_SemiColon(17),
    CXCompletionChunk_Equal(18),
    CXCompletionChunk_HorizontalSpace(19),
    CXCompletionChunk_VerticalSpace(20),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXCompletionChunkKind = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXCompletionChunkKind
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXEvalResultKind(value: Int) : CEnum {
    CXEval_UnExposed(0),
    CXEval_Int(1),
    CXEval_Float(2),
    CXEval_ObjCStrLiteral(3),
    CXEval_StrLiteral(4),
    CXEval_CFStr(5),
    CXEval_Other(6),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXEvalResultKind = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXEvalResultKind
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXVisitorResult(value: Int) : CEnum {
    CXVisit_Break(0),
    CXVisit_Continue(1),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXVisitorResult = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXVisitorResult
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXResult(value: Int) : CEnum {
    CXResult_Success(0),
    CXResult_Invalid(1),
    CXResult_VisitBreak(2),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXResult = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXResult
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXIdxEntityKind(value: Int) : CEnum {
    CXIdxEntity_Unexposed(0),
    CXIdxEntity_Typedef(1),
    CXIdxEntity_Function(2),
    CXIdxEntity_Variable(3),
    CXIdxEntity_Field(4),
    CXIdxEntity_EnumConstant(5),
    CXIdxEntity_ObjCClass(6),
    CXIdxEntity_ObjCProtocol(7),
    CXIdxEntity_ObjCCategory(8),
    CXIdxEntity_ObjCInstanceMethod(9),
    CXIdxEntity_ObjCClassMethod(10),
    CXIdxEntity_ObjCProperty(11),
    CXIdxEntity_ObjCIvar(12),
    CXIdxEntity_Enum(13),
    CXIdxEntity_Struct(14),
    CXIdxEntity_Union(15),
    CXIdxEntity_CXXClass(16),
    CXIdxEntity_CXXNamespace(17),
    CXIdxEntity_CXXNamespaceAlias(18),
    CXIdxEntity_CXXStaticVariable(19),
    CXIdxEntity_CXXStaticMethod(20),
    CXIdxEntity_CXXInstanceMethod(21),
    CXIdxEntity_CXXConstructor(22),
    CXIdxEntity_CXXDestructor(23),
    CXIdxEntity_CXXConversionFunction(24),
    CXIdxEntity_CXXTypeAlias(25),
    CXIdxEntity_CXXInterface(26),
    CXIdxEntity_CXXConcept(27),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXIdxEntityKind = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXIdxEntityKind
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXUnaryOperatorKind(value: Int) : CEnum {
    CXUnaryOperator_Invalid(0),
    CXUnaryOperator_PostInc(1),
    CXUnaryOperator_PostDec(2),
    CXUnaryOperator_PreInc(3),
    CXUnaryOperator_PreDec(4),
    CXUnaryOperator_AddrOf(5),
    CXUnaryOperator_Deref(6),
    CXUnaryOperator_Plus(7),
    CXUnaryOperator_Minus(8),
    CXUnaryOperator_Not(9),
    CXUnaryOperator_LNot(10),
    CXUnaryOperator_Real(11),
    CXUnaryOperator_Imag(12),
    CXUnaryOperator_Extension(13),
    CXUnaryOperator_Coawait(14),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXUnaryOperatorKind = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXUnaryOperatorKind
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
enum class CXNullabilityKind(value: Int) : CEnum {
    CXNullabilityKind_Nullable(0),
    CXNullabilityKind_NonNull(1),
    CXNullabilityKind_Unspecified(2),
    ;
    
    companion object {
        
        @Deprecated("Will be removed.", ReplaceWith(""), DeprecationLevel.WARNING)
        fun byValue(value: Int): CXNullabilityKind = values().find { it.value == value }!!
    }
    
    override open val value: Int = value
    class Var(rawPtr: NativePtr) : CEnumVar(rawPtr) {
        @Deprecated("Use sizeOf<T>() or alignOf<T>() instead.")
        companion object : Type(sizeOf<IntVar>().toInt())
        var value: CXNullabilityKind
            get() = byValue(this.reinterpret<IntVar>().value)
            set(value) { this.reinterpret<IntVar>().value = value.value }
    }
}

@ExperimentalForeignApi
fun clang_getCString(string: CValue<CXString>): CPointer<ByteVar>? {
    memScoped {
        return interpretCPointer<ByteVar>(kniBridge0(string.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_disposeString(string: CValue<CXString>): Unit {
    memScoped {
        return kniBridge1(string.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_disposeStringSet(set: CValuesRef<CXStringSet>?): Unit {
    memScoped {
        return kniBridge2(set?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getBuildSessionTimestamp(): Long {
    return kniBridge3()
}

@ExperimentalForeignApi
fun clang_VirtualFileOverlay_create(options: Int): CXVirtualFileOverlay? {
    return interpretCPointer<CXVirtualFileOverlayImpl>(kniBridge4(options))
}

@ExperimentalForeignApi
fun clang_VirtualFileOverlay_addFileMapping(arg0: CXVirtualFileOverlay?, virtualPath: String?, realPath: String?): CXErrorCode {
    memScoped {
        return CXErrorCode.byValue(kniBridge5(arg0.rawValue, virtualPath?.cstr?.getPointer(memScope).rawValue, realPath?.cstr?.getPointer(memScope).rawValue))
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_VirtualFileOverlay_addFileMapping(arg0: CXVirtualFileOverlay?, virtualPath: CValuesRef<ByteVar>?, realPath: CValuesRef<ByteVar>?): CXErrorCode {
    memScoped {
        return CXErrorCode.byValue(kniBridge6(arg0.rawValue, virtualPath?.getPointer(memScope).rawValue, realPath?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_VirtualFileOverlay_setCaseSensitivity(arg0: CXVirtualFileOverlay?, caseSensitive: Int): CXErrorCode {
    return CXErrorCode.byValue(kniBridge7(arg0.rawValue, caseSensitive))
}

@ExperimentalForeignApi
fun clang_VirtualFileOverlay_writeToBuffer(arg0: CXVirtualFileOverlay?, options: Int, out_buffer_ptr: CValuesRef<CPointerVar<ByteVar>>?, out_buffer_size: CValuesRef<IntVar>?): CXErrorCode {
    memScoped {
        return CXErrorCode.byValue(kniBridge8(arg0.rawValue, options, out_buffer_ptr?.getPointer(memScope).rawValue, out_buffer_size?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_free(buffer: CValuesRef<*>?): Unit {
    memScoped {
        return kniBridge9(buffer?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_VirtualFileOverlay_dispose(arg0: CXVirtualFileOverlay?): Unit {
    return kniBridge10(arg0.rawValue)
}

@ExperimentalForeignApi
fun clang_ModuleMapDescriptor_create(options: Int): CXModuleMapDescriptor? {
    return interpretCPointer<CXModuleMapDescriptorImpl>(kniBridge11(options))
}

@ExperimentalForeignApi
fun clang_ModuleMapDescriptor_setFrameworkModuleName(arg0: CXModuleMapDescriptor?, name: String?): CXErrorCode {
    memScoped {
        return CXErrorCode.byValue(kniBridge12(arg0.rawValue, name?.cstr?.getPointer(memScope).rawValue))
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_ModuleMapDescriptor_setFrameworkModuleName(arg0: CXModuleMapDescriptor?, name: CValuesRef<ByteVar>?): CXErrorCode {
    memScoped {
        return CXErrorCode.byValue(kniBridge13(arg0.rawValue, name?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_ModuleMapDescriptor_setUmbrellaHeader(arg0: CXModuleMapDescriptor?, name: String?): CXErrorCode {
    memScoped {
        return CXErrorCode.byValue(kniBridge14(arg0.rawValue, name?.cstr?.getPointer(memScope).rawValue))
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_ModuleMapDescriptor_setUmbrellaHeader(arg0: CXModuleMapDescriptor?, name: CValuesRef<ByteVar>?): CXErrorCode {
    memScoped {
        return CXErrorCode.byValue(kniBridge15(arg0.rawValue, name?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_ModuleMapDescriptor_writeToBuffer(arg0: CXModuleMapDescriptor?, options: Int, out_buffer_ptr: CValuesRef<CPointerVar<ByteVar>>?, out_buffer_size: CValuesRef<IntVar>?): CXErrorCode {
    memScoped {
        return CXErrorCode.byValue(kniBridge16(arg0.rawValue, options, out_buffer_ptr?.getPointer(memScope).rawValue, out_buffer_size?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_ModuleMapDescriptor_dispose(arg0: CXModuleMapDescriptor?): Unit {
    return kniBridge17(arg0.rawValue)
}

@ExperimentalForeignApi
fun clang_getFileName(SFile: CXFile?): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge18(SFile.rawValue, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getFileTime(SFile: CXFile?): time_t {
    return kniBridge19(SFile.rawValue)
}

@ExperimentalForeignApi
fun clang_getFileUniqueID(file: CXFile?, outID: CValuesRef<CXFileUniqueID>?): Int {
    memScoped {
        return kniBridge20(file.rawValue, outID?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_File_isEqual(file1: CXFile?, file2: CXFile?): Int {
    return kniBridge21(file1.rawValue, file2.rawValue)
}

@ExperimentalForeignApi
fun clang_File_tryGetRealPathName(file: CXFile?): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge22(file.rawValue, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getNullLocation(): CValue<CXSourceLocation> {
    val kniRetVal = nativeHeap.alloc<CXSourceLocation>()
    try {
        kniBridge23(kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_equalLocations(loc1: CValue<CXSourceLocation>, loc2: CValue<CXSourceLocation>): Int {
    memScoped {
        return kniBridge24(loc1.getPointer(memScope).rawValue, loc2.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_isBeforeInTranslationUnit(loc1: CValue<CXSourceLocation>, loc2: CValue<CXSourceLocation>): Int {
    memScoped {
        return kniBridge25(loc1.getPointer(memScope).rawValue, loc2.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Location_isInSystemHeader(location: CValue<CXSourceLocation>): Int {
    memScoped {
        return kniBridge26(location.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Location_isFromMainFile(location: CValue<CXSourceLocation>): Int {
    memScoped {
        return kniBridge27(location.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getNullRange(): CValue<CXSourceRange> {
    val kniRetVal = nativeHeap.alloc<CXSourceRange>()
    try {
        kniBridge28(kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getRange(begin: CValue<CXSourceLocation>, end: CValue<CXSourceLocation>): CValue<CXSourceRange> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXSourceRange>()
        try {
            kniBridge29(begin.getPointer(memScope).rawValue, end.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_equalRanges(range1: CValue<CXSourceRange>, range2: CValue<CXSourceRange>): Int {
    memScoped {
        return kniBridge30(range1.getPointer(memScope).rawValue, range2.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Range_isNull(range: CValue<CXSourceRange>): Int {
    memScoped {
        return kniBridge31(range.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getExpansionLocation(location: CValue<CXSourceLocation>, file: CValuesRef<CXFileVar>?, line: CValuesRef<IntVar>?, column: CValuesRef<IntVar>?, offset: CValuesRef<IntVar>?): Unit {
    memScoped {
        return kniBridge32(location.getPointer(memScope).rawValue, file?.getPointer(memScope).rawValue, line?.getPointer(memScope).rawValue, column?.getPointer(memScope).rawValue, offset?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getPresumedLocation(location: CValue<CXSourceLocation>, filename: CValuesRef<CXString>?, line: CValuesRef<IntVar>?, column: CValuesRef<IntVar>?): Unit {
    memScoped {
        return kniBridge33(location.getPointer(memScope).rawValue, filename?.getPointer(memScope).rawValue, line?.getPointer(memScope).rawValue, column?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getInstantiationLocation(location: CValue<CXSourceLocation>, file: CValuesRef<CXFileVar>?, line: CValuesRef<IntVar>?, column: CValuesRef<IntVar>?, offset: CValuesRef<IntVar>?): Unit {
    memScoped {
        return kniBridge34(location.getPointer(memScope).rawValue, file?.getPointer(memScope).rawValue, line?.getPointer(memScope).rawValue, column?.getPointer(memScope).rawValue, offset?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getSpellingLocation(location: CValue<CXSourceLocation>, file: CValuesRef<CXFileVar>?, line: CValuesRef<IntVar>?, column: CValuesRef<IntVar>?, offset: CValuesRef<IntVar>?): Unit {
    memScoped {
        return kniBridge35(location.getPointer(memScope).rawValue, file?.getPointer(memScope).rawValue, line?.getPointer(memScope).rawValue, column?.getPointer(memScope).rawValue, offset?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getFileLocation(location: CValue<CXSourceLocation>, file: CValuesRef<CXFileVar>?, line: CValuesRef<IntVar>?, column: CValuesRef<IntVar>?, offset: CValuesRef<IntVar>?): Unit {
    memScoped {
        return kniBridge36(location.getPointer(memScope).rawValue, file?.getPointer(memScope).rawValue, line?.getPointer(memScope).rawValue, column?.getPointer(memScope).rawValue, offset?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getRangeStart(range: CValue<CXSourceRange>): CValue<CXSourceLocation> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXSourceLocation>()
        try {
            kniBridge37(range.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getRangeEnd(range: CValue<CXSourceRange>): CValue<CXSourceLocation> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXSourceLocation>()
        try {
            kniBridge38(range.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_disposeSourceRangeList(ranges: CValuesRef<CXSourceRangeList>?): Unit {
    memScoped {
        return kniBridge39(ranges?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getNumDiagnosticsInSet(Diags: CXDiagnosticSet?): Int {
    return kniBridge40(Diags.rawValue)
}

@ExperimentalForeignApi
fun clang_getDiagnosticInSet(Diags: CXDiagnosticSet?, Index: Int): CXDiagnostic? {
    return interpretCPointer<COpaque>(kniBridge41(Diags.rawValue, Index))
}

@ExperimentalForeignApi
fun clang_loadDiagnostics(file: String?, error: CValuesRef<CXLoadDiag_Error.Var>?, errorString: CValuesRef<CXString>?): CXDiagnosticSet? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge42(file?.cstr?.getPointer(memScope).rawValue, error?.getPointer(memScope).rawValue, errorString?.getPointer(memScope).rawValue))
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_loadDiagnostics(file: CValuesRef<ByteVar>?, error: CValuesRef<CXLoadDiag_Error.Var>?, errorString: CValuesRef<CXString>?): CXDiagnosticSet? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge43(file?.getPointer(memScope).rawValue, error?.getPointer(memScope).rawValue, errorString?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_disposeDiagnosticSet(Diags: CXDiagnosticSet?): Unit {
    return kniBridge44(Diags.rawValue)
}

@ExperimentalForeignApi
fun clang_getChildDiagnostics(D: CXDiagnostic?): CXDiagnosticSet? {
    return interpretCPointer<COpaque>(kniBridge45(D.rawValue))
}

@ExperimentalForeignApi
fun clang_disposeDiagnostic(Diagnostic: CXDiagnostic?): Unit {
    return kniBridge46(Diagnostic.rawValue)
}

@ExperimentalForeignApi
fun clang_formatDiagnostic(Diagnostic: CXDiagnostic?, Options: Int): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge47(Diagnostic.rawValue, Options, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_defaultDiagnosticDisplayOptions(): Int {
    return kniBridge48()
}

@ExperimentalForeignApi
fun clang_getDiagnosticSeverity(arg0: CXDiagnostic?): CXDiagnosticSeverity {
    return CXDiagnosticSeverity.byValue(kniBridge49(arg0.rawValue))
}

@ExperimentalForeignApi
fun clang_getDiagnosticLocation(arg0: CXDiagnostic?): CValue<CXSourceLocation> {
    val kniRetVal = nativeHeap.alloc<CXSourceLocation>()
    try {
        kniBridge50(arg0.rawValue, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getDiagnosticSpelling(arg0: CXDiagnostic?): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge51(arg0.rawValue, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getDiagnosticOption(Diag: CXDiagnostic?, Disable: CValuesRef<CXString>?): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge52(Diag.rawValue, Disable?.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getDiagnosticCategory(arg0: CXDiagnostic?): Int {
    return kniBridge53(arg0.rawValue)
}

@ExperimentalForeignApi
fun clang_getDiagnosticCategoryName(Category: Int): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge54(Category, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getDiagnosticCategoryText(arg0: CXDiagnostic?): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge55(arg0.rawValue, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getDiagnosticCategoryURL(arg0: CXDiagnostic?): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge56(arg0.rawValue, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getDiagnosticNumRanges(arg0: CXDiagnostic?): Int {
    return kniBridge57(arg0.rawValue)
}

@ExperimentalForeignApi
fun clang_getDiagnosticRange(Diagnostic: CXDiagnostic?, Range: Int): CValue<CXSourceRange> {
    val kniRetVal = nativeHeap.alloc<CXSourceRange>()
    try {
        kniBridge58(Diagnostic.rawValue, Range, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getDiagnosticNumFixIts(Diagnostic: CXDiagnostic?): Int {
    return kniBridge59(Diagnostic.rawValue)
}

@ExperimentalForeignApi
fun clang_getDiagnosticFixIt(Diagnostic: CXDiagnostic?, FixIt: Int, ReplacementRange: CValuesRef<CXSourceRange>?): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge60(Diagnostic.rawValue, FixIt, ReplacementRange?.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_createIndex(excludeDeclarationsFromPCH: Int, displayDiagnostics: Int): CXIndex? {
    return interpretCPointer<COpaque>(kniBridge61(excludeDeclarationsFromPCH, displayDiagnostics))
}

@ExperimentalForeignApi
fun clang_disposeIndex(index: CXIndex?): Unit {
    return kniBridge62(index.rawValue)
}

@ExperimentalForeignApi
fun clang_createIndexWithOptions(options: CValuesRef<CXIndexOptions>?): CXIndex? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge63(options?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_CXIndex_setGlobalOptions(arg0: CXIndex?, options: Int): Unit {
    return kniBridge64(arg0.rawValue, options)
}

@ExperimentalForeignApi
fun clang_CXIndex_getGlobalOptions(arg0: CXIndex?): Int {
    return kniBridge65(arg0.rawValue)
}

@ExperimentalForeignApi
fun clang_CXIndex_setInvocationEmissionPathOption(arg0: CXIndex?, Path: String?): Unit {
    memScoped {
        return kniBridge66(arg0.rawValue, Path?.cstr?.getPointer(memScope).rawValue)
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_CXIndex_setInvocationEmissionPathOption(arg0: CXIndex?, Path: CValuesRef<ByteVar>?): Unit {
    memScoped {
        return kniBridge67(arg0.rawValue, Path?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_isFileMultipleIncludeGuarded(tu: CXTranslationUnit?, file: CXFile?): Int {
    return kniBridge68(tu.rawValue, file.rawValue)
}

@ExperimentalForeignApi
fun clang_getFile(tu: CXTranslationUnit?, file_name: String?): CXFile? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge69(tu.rawValue, file_name?.cstr?.getPointer(memScope).rawValue))
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_getFile(tu: CXTranslationUnit?, file_name: CValuesRef<ByteVar>?): CXFile? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge70(tu.rawValue, file_name?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getFileContents(tu: CXTranslationUnit?, file: CXFile?, size: CValuesRef<size_tVar>?): CPointer<ByteVar>? {
    memScoped {
        return interpretCPointer<ByteVar>(kniBridge71(tu.rawValue, file.rawValue, size?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getLocation(tu: CXTranslationUnit?, file: CXFile?, line: Int, column: Int): CValue<CXSourceLocation> {
    val kniRetVal = nativeHeap.alloc<CXSourceLocation>()
    try {
        kniBridge72(tu.rawValue, file.rawValue, line, column, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getLocationForOffset(tu: CXTranslationUnit?, file: CXFile?, offset: Int): CValue<CXSourceLocation> {
    val kniRetVal = nativeHeap.alloc<CXSourceLocation>()
    try {
        kniBridge73(tu.rawValue, file.rawValue, offset, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getSkippedRanges(tu: CXTranslationUnit?, file: CXFile?): CPointer<CXSourceRangeList>? {
    return interpretCPointer<CXSourceRangeList>(kniBridge74(tu.rawValue, file.rawValue))
}

@ExperimentalForeignApi
fun clang_getAllSkippedRanges(tu: CXTranslationUnit?): CPointer<CXSourceRangeList>? {
    return interpretCPointer<CXSourceRangeList>(kniBridge75(tu.rawValue))
}

@ExperimentalForeignApi
fun clang_getNumDiagnostics(Unit: CXTranslationUnit?): Int {
    return kniBridge76(Unit.rawValue)
}

@ExperimentalForeignApi
fun clang_getDiagnostic(Unit: CXTranslationUnit?, Index: Int): CXDiagnostic? {
    return interpretCPointer<COpaque>(kniBridge77(Unit.rawValue, Index))
}

@ExperimentalForeignApi
fun clang_getDiagnosticSetFromTU(Unit: CXTranslationUnit?): CXDiagnosticSet? {
    return interpretCPointer<COpaque>(kniBridge78(Unit.rawValue))
}

@ExperimentalForeignApi
fun clang_getTranslationUnitSpelling(CTUnit: CXTranslationUnit?): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge79(CTUnit.rawValue, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_createTranslationUnitFromSourceFile(CIdx: CXIndex?, source_filename: String?, num_clang_command_line_args: Int, clang_command_line_args: CValuesRef<CPointerVar<ByteVar>>?, num_unsaved_files: Int, unsaved_files: CValuesRef<CXUnsavedFile>?): CXTranslationUnit? {
    memScoped {
        return interpretCPointer<CXTranslationUnitImpl>(kniBridge80(CIdx.rawValue, source_filename?.cstr?.getPointer(memScope).rawValue, num_clang_command_line_args, clang_command_line_args?.getPointer(memScope).rawValue, num_unsaved_files, unsaved_files?.getPointer(memScope).rawValue))
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_createTranslationUnitFromSourceFile(CIdx: CXIndex?, source_filename: CValuesRef<ByteVar>?, num_clang_command_line_args: Int, clang_command_line_args: CValuesRef<CPointerVar<ByteVar>>?, num_unsaved_files: Int, unsaved_files: CValuesRef<CXUnsavedFile>?): CXTranslationUnit? {
    memScoped {
        return interpretCPointer<CXTranslationUnitImpl>(kniBridge81(CIdx.rawValue, source_filename?.getPointer(memScope).rawValue, num_clang_command_line_args, clang_command_line_args?.getPointer(memScope).rawValue, num_unsaved_files, unsaved_files?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_createTranslationUnit(CIdx: CXIndex?, ast_filename: String?): CXTranslationUnit? {
    memScoped {
        return interpretCPointer<CXTranslationUnitImpl>(kniBridge82(CIdx.rawValue, ast_filename?.cstr?.getPointer(memScope).rawValue))
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_createTranslationUnit(CIdx: CXIndex?, ast_filename: CValuesRef<ByteVar>?): CXTranslationUnit? {
    memScoped {
        return interpretCPointer<CXTranslationUnitImpl>(kniBridge83(CIdx.rawValue, ast_filename?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_createTranslationUnit2(CIdx: CXIndex?, ast_filename: String?, out_TU: CValuesRef<CXTranslationUnitVar>?): CXErrorCode {
    memScoped {
        return CXErrorCode.byValue(kniBridge84(CIdx.rawValue, ast_filename?.cstr?.getPointer(memScope).rawValue, out_TU?.getPointer(memScope).rawValue))
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_createTranslationUnit2(CIdx: CXIndex?, ast_filename: CValuesRef<ByteVar>?, out_TU: CValuesRef<CXTranslationUnitVar>?): CXErrorCode {
    memScoped {
        return CXErrorCode.byValue(kniBridge85(CIdx.rawValue, ast_filename?.getPointer(memScope).rawValue, out_TU?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_defaultEditingTranslationUnitOptions(): Int {
    return kniBridge86()
}

@ExperimentalForeignApi
fun clang_parseTranslationUnit(CIdx: CXIndex?, source_filename: String?, command_line_args: CValuesRef<CPointerVar<ByteVar>>?, num_command_line_args: Int, unsaved_files: CValuesRef<CXUnsavedFile>?, num_unsaved_files: Int, options: Int): CXTranslationUnit? {
    memScoped {
        return interpretCPointer<CXTranslationUnitImpl>(kniBridge87(CIdx.rawValue, source_filename?.cstr?.getPointer(memScope).rawValue, command_line_args?.getPointer(memScope).rawValue, num_command_line_args, unsaved_files?.getPointer(memScope).rawValue, num_unsaved_files, options))
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_parseTranslationUnit(CIdx: CXIndex?, source_filename: CValuesRef<ByteVar>?, command_line_args: CValuesRef<CPointerVar<ByteVar>>?, num_command_line_args: Int, unsaved_files: CValuesRef<CXUnsavedFile>?, num_unsaved_files: Int, options: Int): CXTranslationUnit? {
    memScoped {
        return interpretCPointer<CXTranslationUnitImpl>(kniBridge88(CIdx.rawValue, source_filename?.getPointer(memScope).rawValue, command_line_args?.getPointer(memScope).rawValue, num_command_line_args, unsaved_files?.getPointer(memScope).rawValue, num_unsaved_files, options))
    }
}

@ExperimentalForeignApi
fun clang_parseTranslationUnit2(CIdx: CXIndex?, source_filename: String?, command_line_args: CValuesRef<CPointerVar<ByteVar>>?, num_command_line_args: Int, unsaved_files: CValuesRef<CXUnsavedFile>?, num_unsaved_files: Int, options: Int, out_TU: CValuesRef<CXTranslationUnitVar>?): CXErrorCode {
    memScoped {
        return CXErrorCode.byValue(kniBridge89(CIdx.rawValue, source_filename?.cstr?.getPointer(memScope).rawValue, command_line_args?.getPointer(memScope).rawValue, num_command_line_args, unsaved_files?.getPointer(memScope).rawValue, num_unsaved_files, options, out_TU?.getPointer(memScope).rawValue))
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_parseTranslationUnit2(CIdx: CXIndex?, source_filename: CValuesRef<ByteVar>?, command_line_args: CValuesRef<CPointerVar<ByteVar>>?, num_command_line_args: Int, unsaved_files: CValuesRef<CXUnsavedFile>?, num_unsaved_files: Int, options: Int, out_TU: CValuesRef<CXTranslationUnitVar>?): CXErrorCode {
    memScoped {
        return CXErrorCode.byValue(kniBridge90(CIdx.rawValue, source_filename?.getPointer(memScope).rawValue, command_line_args?.getPointer(memScope).rawValue, num_command_line_args, unsaved_files?.getPointer(memScope).rawValue, num_unsaved_files, options, out_TU?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_parseTranslationUnit2FullArgv(CIdx: CXIndex?, source_filename: String?, command_line_args: CValuesRef<CPointerVar<ByteVar>>?, num_command_line_args: Int, unsaved_files: CValuesRef<CXUnsavedFile>?, num_unsaved_files: Int, options: Int, out_TU: CValuesRef<CXTranslationUnitVar>?): CXErrorCode {
    memScoped {
        return CXErrorCode.byValue(kniBridge91(CIdx.rawValue, source_filename?.cstr?.getPointer(memScope).rawValue, command_line_args?.getPointer(memScope).rawValue, num_command_line_args, unsaved_files?.getPointer(memScope).rawValue, num_unsaved_files, options, out_TU?.getPointer(memScope).rawValue))
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_parseTranslationUnit2FullArgv(CIdx: CXIndex?, source_filename: CValuesRef<ByteVar>?, command_line_args: CValuesRef<CPointerVar<ByteVar>>?, num_command_line_args: Int, unsaved_files: CValuesRef<CXUnsavedFile>?, num_unsaved_files: Int, options: Int, out_TU: CValuesRef<CXTranslationUnitVar>?): CXErrorCode {
    memScoped {
        return CXErrorCode.byValue(kniBridge92(CIdx.rawValue, source_filename?.getPointer(memScope).rawValue, command_line_args?.getPointer(memScope).rawValue, num_command_line_args, unsaved_files?.getPointer(memScope).rawValue, num_unsaved_files, options, out_TU?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_defaultSaveOptions(TU: CXTranslationUnit?): Int {
    return kniBridge93(TU.rawValue)
}

@ExperimentalForeignApi
fun clang_saveTranslationUnit(TU: CXTranslationUnit?, FileName: String?, options: Int): Int {
    memScoped {
        return kniBridge94(TU.rawValue, FileName?.cstr?.getPointer(memScope).rawValue, options)
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_saveTranslationUnit(TU: CXTranslationUnit?, FileName: CValuesRef<ByteVar>?, options: Int): Int {
    memScoped {
        return kniBridge95(TU.rawValue, FileName?.getPointer(memScope).rawValue, options)
    }
}

@ExperimentalForeignApi
fun clang_suspendTranslationUnit(arg0: CXTranslationUnit?): Int {
    return kniBridge96(arg0.rawValue)
}

@ExperimentalForeignApi
fun clang_disposeTranslationUnit(arg0: CXTranslationUnit?): Unit {
    return kniBridge97(arg0.rawValue)
}

@ExperimentalForeignApi
fun clang_defaultReparseOptions(TU: CXTranslationUnit?): Int {
    return kniBridge98(TU.rawValue)
}

@ExperimentalForeignApi
fun clang_reparseTranslationUnit(TU: CXTranslationUnit?, num_unsaved_files: Int, unsaved_files: CValuesRef<CXUnsavedFile>?, options: Int): Int {
    memScoped {
        return kniBridge99(TU.rawValue, num_unsaved_files, unsaved_files?.getPointer(memScope).rawValue, options)
    }
}

@ExperimentalForeignApi
fun clang_getTUResourceUsageName(kind: CXTUResourceUsageKind): CPointer<ByteVar>? {
    return interpretCPointer<ByteVar>(kniBridge100(kind.value))
}

@ExperimentalForeignApi
fun clang_getCXTUResourceUsage(TU: CXTranslationUnit?): CValue<CXTUResourceUsage> {
    val kniRetVal = nativeHeap.alloc<CXTUResourceUsage>()
    try {
        kniBridge101(TU.rawValue, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_disposeCXTUResourceUsage(usage: CValue<CXTUResourceUsage>): Unit {
    memScoped {
        return kniBridge102(usage.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getTranslationUnitTargetInfo(CTUnit: CXTranslationUnit?): CXTargetInfo? {
    return interpretCPointer<CXTargetInfoImpl>(kniBridge103(CTUnit.rawValue))
}

@ExperimentalForeignApi
fun clang_TargetInfo_dispose(Info: CXTargetInfo?): Unit {
    return kniBridge104(Info.rawValue)
}

@ExperimentalForeignApi
fun clang_TargetInfo_getTriple(Info: CXTargetInfo?): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge105(Info.rawValue, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_TargetInfo_getPointerWidth(Info: CXTargetInfo?): Int {
    return kniBridge106(Info.rawValue)
}

@ExperimentalForeignApi
fun clang_getNullCursor(): CValue<CXCursor> {
    val kniRetVal = nativeHeap.alloc<CXCursor>()
    try {
        kniBridge107(kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getTranslationUnitCursor(arg0: CXTranslationUnit?): CValue<CXCursor> {
    val kniRetVal = nativeHeap.alloc<CXCursor>()
    try {
        kniBridge108(arg0.rawValue, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_equalCursors(arg0: CValue<CXCursor>, arg1: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge109(arg0.getPointer(memScope).rawValue, arg1.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isNull(cursor: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge110(cursor.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_hashCursor(arg0: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge111(arg0.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getCursorKind(arg0: CValue<CXCursor>): CXCursorKind {
    memScoped {
        return CXCursorKind.byValue(kniBridge112(arg0.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_isDeclaration(arg0: CXCursorKind): Int {
    return kniBridge113(arg0.value)
}

@ExperimentalForeignApi
fun clang_isInvalidDeclaration(arg0: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge114(arg0.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_isReference(arg0: CXCursorKind): Int {
    return kniBridge115(arg0.value)
}

@ExperimentalForeignApi
fun clang_isExpression(arg0: CXCursorKind): Int {
    return kniBridge116(arg0.value)
}

@ExperimentalForeignApi
fun clang_isStatement(arg0: CXCursorKind): Int {
    return kniBridge117(arg0.value)
}

@ExperimentalForeignApi
fun clang_isAttribute(arg0: CXCursorKind): Int {
    return kniBridge118(arg0.value)
}

@ExperimentalForeignApi
fun clang_Cursor_hasAttrs(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge119(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_isInvalid(arg0: CXCursorKind): Int {
    return kniBridge120(arg0.value)
}

@ExperimentalForeignApi
fun clang_isTranslationUnit(arg0: CXCursorKind): Int {
    return kniBridge121(arg0.value)
}

@ExperimentalForeignApi
fun clang_isPreprocessing(arg0: CXCursorKind): Int {
    return kniBridge122(arg0.value)
}

@ExperimentalForeignApi
fun clang_isUnexposed(arg0: CXCursorKind): Int {
    return kniBridge123(arg0.value)
}

@ExperimentalForeignApi
fun clang_getCursorLinkage(cursor: CValue<CXCursor>): CXLinkageKind {
    memScoped {
        return CXLinkageKind.byValue(kniBridge124(cursor.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getCursorVisibility(cursor: CValue<CXCursor>): CXVisibilityKind {
    memScoped {
        return CXVisibilityKind.byValue(kniBridge125(cursor.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getCursorAvailability(cursor: CValue<CXCursor>): CXAvailabilityKind {
    memScoped {
        return CXAvailabilityKind.byValue(kniBridge126(cursor.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getCursorPlatformAvailability(cursor: CValue<CXCursor>, always_deprecated: CValuesRef<IntVar>?, deprecated_message: CValuesRef<CXString>?, always_unavailable: CValuesRef<IntVar>?, unavailable_message: CValuesRef<CXString>?, availability: CValuesRef<CXPlatformAvailability>?, availability_size: Int): Int {
    memScoped {
        return kniBridge127(cursor.getPointer(memScope).rawValue, always_deprecated?.getPointer(memScope).rawValue, deprecated_message?.getPointer(memScope).rawValue, always_unavailable?.getPointer(memScope).rawValue, unavailable_message?.getPointer(memScope).rawValue, availability?.getPointer(memScope).rawValue, availability_size)
    }
}

@ExperimentalForeignApi
fun clang_disposeCXPlatformAvailability(availability: CValuesRef<CXPlatformAvailability>?): Unit {
    memScoped {
        return kniBridge128(availability?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getVarDeclInitializer(cursor: CValue<CXCursor>): CValue<CXCursor> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXCursor>()
        try {
            kniBridge129(cursor.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Cursor_hasVarDeclGlobalStorage(cursor: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge130(cursor.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_hasVarDeclExternalStorage(cursor: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge131(cursor.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getCursorLanguage(cursor: CValue<CXCursor>): CXLanguageKind {
    memScoped {
        return CXLanguageKind.byValue(kniBridge132(cursor.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getCursorTLSKind(cursor: CValue<CXCursor>): CXTLSKind {
    memScoped {
        return kniBridge133(cursor.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getTranslationUnit(arg0: CValue<CXCursor>): CXTranslationUnit? {
    memScoped {
        return interpretCPointer<CXTranslationUnitImpl>(kniBridge134(arg0.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_createCXCursorSet(): CXCursorSet? {
    return interpretCPointer<CXCursorSetImpl>(kniBridge135())
}

@ExperimentalForeignApi
fun clang_disposeCXCursorSet(cset: CXCursorSet?): Unit {
    return kniBridge136(cset.rawValue)
}

@ExperimentalForeignApi
fun clang_CXCursorSet_contains(cset: CXCursorSet?, cursor: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge137(cset.rawValue, cursor.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_CXCursorSet_insert(cset: CXCursorSet?, cursor: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge138(cset.rawValue, cursor.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getCursorSemanticParent(cursor: CValue<CXCursor>): CValue<CXCursor> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXCursor>()
        try {
            kniBridge139(cursor.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getCursorLexicalParent(cursor: CValue<CXCursor>): CValue<CXCursor> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXCursor>()
        try {
            kniBridge140(cursor.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getOverriddenCursors(cursor: CValue<CXCursor>, overridden: CValuesRef<CPointerVar<CXCursor>>?, num_overridden: CValuesRef<IntVar>?): Unit {
    memScoped {
        return kniBridge141(cursor.getPointer(memScope).rawValue, overridden?.getPointer(memScope).rawValue, num_overridden?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_disposeOverriddenCursors(overridden: CValuesRef<CXCursor>?): Unit {
    memScoped {
        return kniBridge142(overridden?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getIncludedFile(cursor: CValue<CXCursor>): CXFile? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge143(cursor.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getCursor(arg0: CXTranslationUnit?, arg1: CValue<CXSourceLocation>): CValue<CXCursor> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXCursor>()
        try {
            kniBridge144(arg0.rawValue, arg1.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getCursorLocation(arg0: CValue<CXCursor>): CValue<CXSourceLocation> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXSourceLocation>()
        try {
            kniBridge145(arg0.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getCursorExtent(arg0: CValue<CXCursor>): CValue<CXSourceRange> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXSourceRange>()
        try {
            kniBridge146(arg0.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getCursorType(C: CValue<CXCursor>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge147(C.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getTypeSpelling(CT: CValue<CXType>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge148(CT.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getTypedefDeclUnderlyingType(C: CValue<CXCursor>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge149(C.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getEnumDeclIntegerType(C: CValue<CXCursor>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge150(C.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getEnumConstantDeclValue(C: CValue<CXCursor>): Long {
    memScoped {
        return kniBridge151(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getEnumConstantDeclUnsignedValue(C: CValue<CXCursor>): Long {
    memScoped {
        return kniBridge152(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isBitField(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge153(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getFieldDeclBitWidth(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge154(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getNumArguments(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge155(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getArgument(C: CValue<CXCursor>, i: Int): CValue<CXCursor> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXCursor>()
        try {
            kniBridge156(C.getPointer(memScope).rawValue, i, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getNumTemplateArguments(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge157(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getTemplateArgumentKind(C: CValue<CXCursor>, I: Int): CXTemplateArgumentKind {
    memScoped {
        return CXTemplateArgumentKind.byValue(kniBridge158(C.getPointer(memScope).rawValue, I))
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getTemplateArgumentType(C: CValue<CXCursor>, I: Int): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge159(C.getPointer(memScope).rawValue, I, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getTemplateArgumentValue(C: CValue<CXCursor>, I: Int): Long {
    memScoped {
        return kniBridge160(C.getPointer(memScope).rawValue, I)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getTemplateArgumentUnsignedValue(C: CValue<CXCursor>, I: Int): Long {
    memScoped {
        return kniBridge161(C.getPointer(memScope).rawValue, I)
    }
}

@ExperimentalForeignApi
fun clang_equalTypes(A: CValue<CXType>, B: CValue<CXType>): Int {
    memScoped {
        return kniBridge162(A.getPointer(memScope).rawValue, B.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getCanonicalType(T: CValue<CXType>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge163(T.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_isConstQualifiedType(T: CValue<CXType>): Int {
    memScoped {
        return kniBridge164(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isMacroFunctionLike(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge165(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isMacroBuiltin(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge166(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isFunctionInlined(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge167(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_isVolatileQualifiedType(T: CValue<CXType>): Int {
    memScoped {
        return kniBridge168(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_isRestrictQualifiedType(T: CValue<CXType>): Int {
    memScoped {
        return kniBridge169(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getAddressSpace(T: CValue<CXType>): Int {
    memScoped {
        return kniBridge170(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getTypedefName(CT: CValue<CXType>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge171(CT.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getPointeeType(T: CValue<CXType>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge172(T.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getUnqualifiedType(CT: CValue<CXType>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge173(CT.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getNonReferenceType(CT: CValue<CXType>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge174(CT.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getTypeDeclaration(T: CValue<CXType>): CValue<CXCursor> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXCursor>()
        try {
            kniBridge175(T.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getDeclObjCTypeEncoding(C: CValue<CXCursor>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge176(C.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Type_getObjCEncoding(type: CValue<CXType>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge177(type.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getTypeKindSpelling(K: CXTypeKind): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge178(K.value, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getFunctionTypeCallingConv(T: CValue<CXType>): CXCallingConv {
    memScoped {
        return CXCallingConv.byValue(kniBridge179(T.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getResultType(T: CValue<CXType>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge180(T.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getExceptionSpecificationType(T: CValue<CXType>): Int {
    memScoped {
        return kniBridge181(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getNumArgTypes(T: CValue<CXType>): Int {
    memScoped {
        return kniBridge182(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getArgType(T: CValue<CXType>, i: Int): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge183(T.getPointer(memScope).rawValue, i, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Type_getObjCObjectBaseType(T: CValue<CXType>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge184(T.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Type_getNumObjCProtocolRefs(T: CValue<CXType>): Int {
    memScoped {
        return kniBridge185(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Type_getObjCProtocolDecl(T: CValue<CXType>, i: Int): CValue<CXCursor> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXCursor>()
        try {
            kniBridge186(T.getPointer(memScope).rawValue, i, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Type_getNumObjCTypeArgs(T: CValue<CXType>): Int {
    memScoped {
        return kniBridge187(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Type_getObjCTypeArg(T: CValue<CXType>, i: Int): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge188(T.getPointer(memScope).rawValue, i, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_isFunctionTypeVariadic(T: CValue<CXType>): Int {
    memScoped {
        return kniBridge189(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getCursorResultType(C: CValue<CXCursor>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge190(C.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getCursorExceptionSpecificationType(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge191(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_isPODType(T: CValue<CXType>): Int {
    memScoped {
        return kniBridge192(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getElementType(T: CValue<CXType>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge193(T.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getNumElements(T: CValue<CXType>): Long {
    memScoped {
        return kniBridge194(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getArrayElementType(T: CValue<CXType>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge195(T.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getArraySize(T: CValue<CXType>): Long {
    memScoped {
        return kniBridge196(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Type_getNamedType(T: CValue<CXType>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge197(T.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Type_isTransparentTagTypedef(T: CValue<CXType>): Int {
    memScoped {
        return kniBridge198(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Type_getNullability(T: CValue<CXType>): CXTypeNullabilityKind {
    memScoped {
        return kniBridge199(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Type_getAlignOf(T: CValue<CXType>): Long {
    memScoped {
        return kniBridge200(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Type_getClassType(T: CValue<CXType>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge201(T.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Type_getSizeOf(T: CValue<CXType>): Long {
    memScoped {
        return kniBridge202(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Type_getOffsetOf(T: CValue<CXType>, S: String?): Long {
    memScoped {
        return kniBridge203(T.getPointer(memScope).rawValue, S?.cstr?.getPointer(memScope).rawValue)
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_Type_getOffsetOf(T: CValue<CXType>, S: CValuesRef<ByteVar>?): Long {
    memScoped {
        return kniBridge204(T.getPointer(memScope).rawValue, S?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Type_getModifiedType(T: CValue<CXType>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge205(T.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Type_getValueType(CT: CValue<CXType>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge206(CT.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getOffsetOfField(C: CValue<CXCursor>): Long {
    memScoped {
        return kniBridge207(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isAnonymous(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge208(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isAnonymousRecordDecl(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge209(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isInlineNamespace(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge210(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Type_getNumTemplateArguments(T: CValue<CXType>): Int {
    memScoped {
        return kniBridge211(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Type_getTemplateArgumentAsType(T: CValue<CXType>, i: Int): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge212(T.getPointer(memScope).rawValue, i, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Type_getCXXRefQualifier(T: CValue<CXType>): CXRefQualifierKind {
    memScoped {
        return kniBridge213(T.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_isVirtualBase(arg0: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge214(arg0.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getOffsetOfBase(Parent: CValue<CXCursor>, Base: CValue<CXCursor>): Long {
    memScoped {
        return kniBridge215(Parent.getPointer(memScope).rawValue, Base.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getCXXAccessSpecifier(arg0: CValue<CXCursor>): CX_CXXAccessSpecifier {
    memScoped {
        return CX_CXXAccessSpecifier.byValue(kniBridge216(arg0.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getBinaryOpcode(C: CValue<CXCursor>): CX_BinaryOperatorKind {
    memScoped {
        return kniBridge217(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getBinaryOpcodeStr(Op: CX_BinaryOperatorKind): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge218(Op, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_Cursor_getStorageClass(arg0: CValue<CXCursor>): CX_StorageClass {
    memScoped {
        return CX_StorageClass.byValue(kniBridge219(arg0.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getNumOverloadedDecls(cursor: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge220(cursor.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getOverloadedDecl(cursor: CValue<CXCursor>, index: Int): CValue<CXCursor> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXCursor>()
        try {
            kniBridge221(cursor.getPointer(memScope).rawValue, index, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getIBOutletCollectionType(arg0: CValue<CXCursor>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge222(arg0.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_visitChildren(parent: CValue<CXCursor>, visitor: CXCursorVisitor?, client_data: CXClientData?): Int {
    memScoped {
        return kniBridge223(parent.getPointer(memScope).rawValue, visitor.rawValue, client_data.rawValue)
    }
}

@ExperimentalForeignApi
fun clang_visitChildrenWithBlock(parent: CValue<CXCursor>, block: CXCursorVisitorBlock?): Int {
    memScoped {
        return kniBridge224(parent.getPointer(memScope).rawValue, block.rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getCursorUSR(arg0: CValue<CXCursor>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge225(arg0.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_constructUSR_ObjCClass(class_name: String?): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge226(class_name?.cstr?.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_constructUSR_ObjCClass(class_name: CValuesRef<ByteVar>?): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge227(class_name?.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_constructUSR_ObjCCategory(class_name: String?, category_name: String?): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge228(class_name?.cstr?.getPointer(memScope).rawValue, category_name?.cstr?.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_constructUSR_ObjCCategory(class_name: CValuesRef<ByteVar>?, category_name: CValuesRef<ByteVar>?): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge229(class_name?.getPointer(memScope).rawValue, category_name?.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_constructUSR_ObjCProtocol(protocol_name: String?): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge230(protocol_name?.cstr?.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_constructUSR_ObjCProtocol(protocol_name: CValuesRef<ByteVar>?): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge231(protocol_name?.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_constructUSR_ObjCIvar(name: String?, classUSR: CValue<CXString>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge232(name?.cstr?.getPointer(memScope).rawValue, classUSR.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_constructUSR_ObjCIvar(name: CValuesRef<ByteVar>?, classUSR: CValue<CXString>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge233(name?.getPointer(memScope).rawValue, classUSR.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_constructUSR_ObjCMethod(name: String?, isInstanceMethod: Int, classUSR: CValue<CXString>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge234(name?.cstr?.getPointer(memScope).rawValue, isInstanceMethod, classUSR.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_constructUSR_ObjCMethod(name: CValuesRef<ByteVar>?, isInstanceMethod: Int, classUSR: CValue<CXString>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge235(name?.getPointer(memScope).rawValue, isInstanceMethod, classUSR.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_constructUSR_ObjCProperty(property: String?, classUSR: CValue<CXString>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge236(property?.cstr?.getPointer(memScope).rawValue, classUSR.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_constructUSR_ObjCProperty(property: CValuesRef<ByteVar>?, classUSR: CValue<CXString>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge237(property?.getPointer(memScope).rawValue, classUSR.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getCursorSpelling(arg0: CValue<CXCursor>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge238(arg0.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getSpellingNameRange(arg0: CValue<CXCursor>, pieceIndex: Int, options: Int): CValue<CXSourceRange> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXSourceRange>()
        try {
            kniBridge239(arg0.getPointer(memScope).rawValue, pieceIndex, options, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_PrintingPolicy_getProperty(Policy: CXPrintingPolicy?, Property: CXPrintingPolicyProperty): Int {
    return kniBridge240(Policy.rawValue, Property)
}

@ExperimentalForeignApi
fun clang_PrintingPolicy_setProperty(Policy: CXPrintingPolicy?, Property: CXPrintingPolicyProperty, Value: Int): Unit {
    return kniBridge241(Policy.rawValue, Property, Value)
}

@ExperimentalForeignApi
fun clang_getCursorPrintingPolicy(arg0: CValue<CXCursor>): CXPrintingPolicy? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge242(arg0.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_PrintingPolicy_dispose(Policy: CXPrintingPolicy?): Unit {
    return kniBridge243(Policy.rawValue)
}

@ExperimentalForeignApi
fun clang_getCursorPrettyPrinted(Cursor: CValue<CXCursor>, Policy: CXPrintingPolicy?): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge244(Cursor.getPointer(memScope).rawValue, Policy.rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getTypePrettyPrinted(CT: CValue<CXType>, cxPolicy: CXPrintingPolicy?): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge245(CT.getPointer(memScope).rawValue, cxPolicy.rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getFullyQualifiedName(CT: CValue<CXType>, Policy: CXPrintingPolicy?, WithGlobalNsPrefix: Int): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge246(CT.getPointer(memScope).rawValue, Policy.rawValue, WithGlobalNsPrefix, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getCursorDisplayName(arg0: CValue<CXCursor>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge247(arg0.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getCursorReferenced(arg0: CValue<CXCursor>): CValue<CXCursor> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXCursor>()
        try {
            kniBridge248(arg0.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getCursorDefinition(arg0: CValue<CXCursor>): CValue<CXCursor> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXCursor>()
        try {
            kniBridge249(arg0.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_isCursorDefinition(arg0: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge250(arg0.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getCanonicalCursor(arg0: CValue<CXCursor>): CValue<CXCursor> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXCursor>()
        try {
            kniBridge251(arg0.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getObjCSelectorIndex(arg0: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge252(arg0.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isDynamicCall(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge253(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getReceiverType(C: CValue<CXCursor>): CValue<CXType> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXType>()
        try {
            kniBridge254(C.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getObjCPropertyAttributes(C: CValue<CXCursor>, reserved: Int): Int {
    memScoped {
        return kniBridge255(C.getPointer(memScope).rawValue, reserved)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getObjCPropertyGetterName(C: CValue<CXCursor>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge256(C.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getObjCPropertySetterName(C: CValue<CXCursor>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge257(C.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getObjCDeclQualifiers(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge258(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isObjCOptional(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge259(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isVariadic(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge260(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isExternalSymbol(C: CValue<CXCursor>, language: CValuesRef<CXString>?, definedIn: CValuesRef<CXString>?, isGenerated: CValuesRef<IntVar>?): Int {
    memScoped {
        return kniBridge261(C.getPointer(memScope).rawValue, language?.getPointer(memScope).rawValue, definedIn?.getPointer(memScope).rawValue, isGenerated?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getCommentRange(C: CValue<CXCursor>): CValue<CXSourceRange> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXSourceRange>()
        try {
            kniBridge262(C.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getRawCommentText(C: CValue<CXCursor>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge263(C.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getBriefCommentText(C: CValue<CXCursor>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge264(C.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getMangling(arg0: CValue<CXCursor>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge265(arg0.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getCXXManglings(arg0: CValue<CXCursor>): CPointer<CXStringSet>? {
    memScoped {
        return interpretCPointer<CXStringSet>(kniBridge266(arg0.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getObjCManglings(arg0: CValue<CXCursor>): CPointer<CXStringSet>? {
    memScoped {
        return interpretCPointer<CXStringSet>(kniBridge267(arg0.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getGCCAssemblyTemplate(arg0: CValue<CXCursor>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge268(arg0.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isGCCAssemblyHasGoto(arg0: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge269(arg0.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getGCCAssemblyNumOutputs(arg0: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge270(arg0.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getGCCAssemblyNumInputs(arg0: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge271(arg0.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getGCCAssemblyInput(Cursor: CValue<CXCursor>, Index: Int, Constraint: CValuesRef<CXString>?, Expr: CValuesRef<CXCursor>?): Int {
    memScoped {
        return kniBridge272(Cursor.getPointer(memScope).rawValue, Index, Constraint?.getPointer(memScope).rawValue, Expr?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getGCCAssemblyOutput(Cursor: CValue<CXCursor>, Index: Int, Constraint: CValuesRef<CXString>?, Expr: CValuesRef<CXCursor>?): Int {
    memScoped {
        return kniBridge273(Cursor.getPointer(memScope).rawValue, Index, Constraint?.getPointer(memScope).rawValue, Expr?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getGCCAssemblyNumClobbers(Cursor: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge274(Cursor.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getGCCAssemblyClobber(Cursor: CValue<CXCursor>, Index: Int): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge275(Cursor.getPointer(memScope).rawValue, Index, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isGCCAssemblyVolatile(Cursor: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge276(Cursor.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getModule(C: CValue<CXCursor>): CXModule? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge277(C.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getModuleForFile(arg0: CXTranslationUnit?, arg1: CXFile?): CXModule? {
    return interpretCPointer<COpaque>(kniBridge278(arg0.rawValue, arg1.rawValue))
}

@ExperimentalForeignApi
fun clang_Module_getASTFile(Module: CXModule?): CXFile? {
    return interpretCPointer<COpaque>(kniBridge279(Module.rawValue))
}

@ExperimentalForeignApi
fun clang_Module_getParent(Module: CXModule?): CXModule? {
    return interpretCPointer<COpaque>(kniBridge280(Module.rawValue))
}

@ExperimentalForeignApi
fun clang_Module_getName(Module: CXModule?): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge281(Module.rawValue, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_Module_getFullName(Module: CXModule?): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge282(Module.rawValue, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_Module_isSystem(Module: CXModule?): Int {
    return kniBridge283(Module.rawValue)
}

@ExperimentalForeignApi
fun clang_Module_getNumTopLevelHeaders(arg0: CXTranslationUnit?, Module: CXModule?): Int {
    return kniBridge284(arg0.rawValue, Module.rawValue)
}

@ExperimentalForeignApi
fun clang_Module_getTopLevelHeader(arg0: CXTranslationUnit?, Module: CXModule?, Index: Int): CXFile? {
    return interpretCPointer<COpaque>(kniBridge285(arg0.rawValue, Module.rawValue, Index))
}

@ExperimentalForeignApi
fun clang_CXXConstructor_isConvertingConstructor(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge286(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_CXXConstructor_isCopyConstructor(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge287(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_CXXConstructor_isDefaultConstructor(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge288(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_CXXConstructor_isMoveConstructor(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge289(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_CXXField_isMutable(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge290(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_CXXMethod_isDefaulted(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge291(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_CXXMethod_isDeleted(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge292(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_CXXMethod_isPureVirtual(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge293(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_CXXMethod_isStatic(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge294(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_CXXMethod_isVirtual(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge295(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_CXXMethod_isExplicit(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge296(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_CXXRecord_isAbstract(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge297(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_EnumDecl_isScoped(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge298(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_CXXMethod_isConst(C: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge299(C.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getTemplateCursorKind(C: CValue<CXCursor>): CXCursorKind {
    memScoped {
        return CXCursorKind.byValue(kniBridge300(C.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getSpecializedCursorTemplate(C: CValue<CXCursor>): CValue<CXCursor> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXCursor>()
        try {
            kniBridge301(C.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getCursorReferenceNameRange(C: CValue<CXCursor>, NameFlags: Int, PieceIndex: Int): CValue<CXSourceRange> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXSourceRange>()
        try {
            kniBridge302(C.getPointer(memScope).rawValue, NameFlags, PieceIndex, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getToken(TU: CXTranslationUnit?, Location: CValue<CXSourceLocation>): CPointer<CXToken>? {
    memScoped {
        return interpretCPointer<CXToken>(kniBridge303(TU.rawValue, Location.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getTokenKind(arg0: CValue<CXToken>): CXTokenKind {
    memScoped {
        return CXTokenKind.byValue(kniBridge304(arg0.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getTokenSpelling(arg0: CXTranslationUnit?, arg1: CValue<CXToken>): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge305(arg0.rawValue, arg1.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getTokenLocation(arg0: CXTranslationUnit?, arg1: CValue<CXToken>): CValue<CXSourceLocation> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXSourceLocation>()
        try {
            kniBridge306(arg0.rawValue, arg1.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getTokenExtent(arg0: CXTranslationUnit?, arg1: CValue<CXToken>): CValue<CXSourceRange> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXSourceRange>()
        try {
            kniBridge307(arg0.rawValue, arg1.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_tokenize(TU: CXTranslationUnit?, Range: CValue<CXSourceRange>, Tokens: CValuesRef<CPointerVar<CXToken>>?, NumTokens: CValuesRef<IntVar>?): Unit {
    memScoped {
        return kniBridge308(TU.rawValue, Range.getPointer(memScope).rawValue, Tokens?.getPointer(memScope).rawValue, NumTokens?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_annotateTokens(TU: CXTranslationUnit?, Tokens: CValuesRef<CXToken>?, NumTokens: Int, Cursors: CValuesRef<CXCursor>?): Unit {
    memScoped {
        return kniBridge309(TU.rawValue, Tokens?.getPointer(memScope).rawValue, NumTokens, Cursors?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_disposeTokens(TU: CXTranslationUnit?, Tokens: CValuesRef<CXToken>?, NumTokens: Int): Unit {
    memScoped {
        return kniBridge310(TU.rawValue, Tokens?.getPointer(memScope).rawValue, NumTokens)
    }
}

@ExperimentalForeignApi
fun clang_getCursorKindSpelling(Kind: CXCursorKind): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge311(Kind.value, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getDefinitionSpellingAndExtent(arg0: CValue<CXCursor>, startBuf: CValuesRef<CPointerVar<ByteVar>>?, endBuf: CValuesRef<CPointerVar<ByteVar>>?, startLine: CValuesRef<IntVar>?, startColumn: CValuesRef<IntVar>?, endLine: CValuesRef<IntVar>?, endColumn: CValuesRef<IntVar>?): Unit {
    memScoped {
        return kniBridge312(arg0.getPointer(memScope).rawValue, startBuf?.getPointer(memScope).rawValue, endBuf?.getPointer(memScope).rawValue, startLine?.getPointer(memScope).rawValue, startColumn?.getPointer(memScope).rawValue, endLine?.getPointer(memScope).rawValue, endColumn?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_enableStackTraces(): Unit {
    return kniBridge313()
}

@ExperimentalForeignApi
fun clang_executeOnThread(fn: CPointer<CFunction<(COpaquePointer?) -> Unit>>?, user_data: CValuesRef<*>?, stack_size: Int): Unit {
    memScoped {
        return kniBridge314(fn.rawValue, user_data?.getPointer(memScope).rawValue, stack_size)
    }
}

@ExperimentalForeignApi
fun clang_getCompletionChunkKind(completion_string: CXCompletionString?, chunk_number: Int): CXCompletionChunkKind {
    return CXCompletionChunkKind.byValue(kniBridge315(completion_string.rawValue, chunk_number))
}

@ExperimentalForeignApi
fun clang_getCompletionChunkText(completion_string: CXCompletionString?, chunk_number: Int): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge316(completion_string.rawValue, chunk_number, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getCompletionChunkCompletionString(completion_string: CXCompletionString?, chunk_number: Int): CXCompletionString? {
    return interpretCPointer<COpaque>(kniBridge317(completion_string.rawValue, chunk_number))
}

@ExperimentalForeignApi
fun clang_getNumCompletionChunks(completion_string: CXCompletionString?): Int {
    return kniBridge318(completion_string.rawValue)
}

@ExperimentalForeignApi
fun clang_getCompletionPriority(completion_string: CXCompletionString?): Int {
    return kniBridge319(completion_string.rawValue)
}

@ExperimentalForeignApi
fun clang_getCompletionAvailability(completion_string: CXCompletionString?): CXAvailabilityKind {
    return CXAvailabilityKind.byValue(kniBridge320(completion_string.rawValue))
}

@ExperimentalForeignApi
fun clang_getCompletionNumAnnotations(completion_string: CXCompletionString?): Int {
    return kniBridge321(completion_string.rawValue)
}

@ExperimentalForeignApi
fun clang_getCompletionAnnotation(completion_string: CXCompletionString?, annotation_number: Int): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge322(completion_string.rawValue, annotation_number, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getCompletionParent(completion_string: CXCompletionString?, kind: CValuesRef<CXCursorKind.Var>?): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge323(completion_string.rawValue, kind?.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getCompletionBriefComment(completion_string: CXCompletionString?): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge324(completion_string.rawValue, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getCursorCompletionString(cursor: CValue<CXCursor>): CXCompletionString? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge325(cursor.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getCompletionNumFixIts(results: CValuesRef<CXCodeCompleteResults>?, completion_index: Int): Int {
    memScoped {
        return kniBridge326(results?.getPointer(memScope).rawValue, completion_index)
    }
}

@ExperimentalForeignApi
fun clang_getCompletionFixIt(results: CValuesRef<CXCodeCompleteResults>?, completion_index: Int, fixit_index: Int, replacement_range: CValuesRef<CXSourceRange>?): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge327(results?.getPointer(memScope).rawValue, completion_index, fixit_index, replacement_range?.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_defaultCodeCompleteOptions(): Int {
    return kniBridge328()
}

@ExperimentalForeignApi
fun clang_codeCompleteAt(TU: CXTranslationUnit?, complete_filename: String?, complete_line: Int, complete_column: Int, unsaved_files: CValuesRef<CXUnsavedFile>?, num_unsaved_files: Int, options: Int): CPointer<CXCodeCompleteResults>? {
    memScoped {
        return interpretCPointer<CXCodeCompleteResults>(kniBridge329(TU.rawValue, complete_filename?.cstr?.getPointer(memScope).rawValue, complete_line, complete_column, unsaved_files?.getPointer(memScope).rawValue, num_unsaved_files, options))
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_codeCompleteAt(TU: CXTranslationUnit?, complete_filename: CValuesRef<ByteVar>?, complete_line: Int, complete_column: Int, unsaved_files: CValuesRef<CXUnsavedFile>?, num_unsaved_files: Int, options: Int): CPointer<CXCodeCompleteResults>? {
    memScoped {
        return interpretCPointer<CXCodeCompleteResults>(kniBridge330(TU.rawValue, complete_filename?.getPointer(memScope).rawValue, complete_line, complete_column, unsaved_files?.getPointer(memScope).rawValue, num_unsaved_files, options))
    }
}

@ExperimentalForeignApi
fun clang_sortCodeCompletionResults(Results: CValuesRef<CXCompletionResult>?, NumResults: Int): Unit {
    memScoped {
        return kniBridge331(Results?.getPointer(memScope).rawValue, NumResults)
    }
}

@ExperimentalForeignApi
fun clang_disposeCodeCompleteResults(Results: CValuesRef<CXCodeCompleteResults>?): Unit {
    memScoped {
        return kniBridge332(Results?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_codeCompleteGetNumDiagnostics(Results: CValuesRef<CXCodeCompleteResults>?): Int {
    memScoped {
        return kniBridge333(Results?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_codeCompleteGetDiagnostic(Results: CValuesRef<CXCodeCompleteResults>?, Index: Int): CXDiagnostic? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge334(Results?.getPointer(memScope).rawValue, Index))
    }
}

@ExperimentalForeignApi
fun clang_codeCompleteGetContexts(Results: CValuesRef<CXCodeCompleteResults>?): Long {
    memScoped {
        return kniBridge335(Results?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_codeCompleteGetContainerKind(Results: CValuesRef<CXCodeCompleteResults>?, IsIncomplete: CValuesRef<IntVar>?): CXCursorKind {
    memScoped {
        return CXCursorKind.byValue(kniBridge336(Results?.getPointer(memScope).rawValue, IsIncomplete?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_codeCompleteGetContainerUSR(Results: CValuesRef<CXCodeCompleteResults>?): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge337(Results?.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_codeCompleteGetObjCSelector(Results: CValuesRef<CXCodeCompleteResults>?): CValue<CXString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXString>()
        try {
            kniBridge338(Results?.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getClangVersion(): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge339(kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_toggleCrashRecovery(isEnabled: Int): Unit {
    return kniBridge340(isEnabled)
}

@ExperimentalForeignApi
fun clang_getInclusions(tu: CXTranslationUnit?, visitor: CXInclusionVisitor?, client_data: CXClientData?): Unit {
    return kniBridge341(tu.rawValue, visitor.rawValue, client_data.rawValue)
}

@ExperimentalForeignApi
fun clang_Cursor_Evaluate(C: CValue<CXCursor>): CXEvalResult? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge342(C.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_EvalResult_getKind(E: CXEvalResult?): CXEvalResultKind {
    return CXEvalResultKind.byValue(kniBridge343(E.rawValue))
}

@ExperimentalForeignApi
fun clang_EvalResult_getAsInt(E: CXEvalResult?): Int {
    return kniBridge344(E.rawValue)
}

@ExperimentalForeignApi
fun clang_EvalResult_getAsLongLong(E: CXEvalResult?): Long {
    return kniBridge345(E.rawValue)
}

@ExperimentalForeignApi
fun clang_EvalResult_isUnsignedInt(E: CXEvalResult?): Int {
    return kniBridge346(E.rawValue)
}

@ExperimentalForeignApi
fun clang_EvalResult_getAsUnsigned(E: CXEvalResult?): Long {
    return kniBridge347(E.rawValue)
}

@ExperimentalForeignApi
fun clang_EvalResult_getAsDouble(E: CXEvalResult?): Double {
    return kniBridge348(E.rawValue)
}

@ExperimentalForeignApi
fun clang_EvalResult_getAsStr(E: CXEvalResult?): CPointer<ByteVar>? {
    return interpretCPointer<ByteVar>(kniBridge349(E.rawValue))
}

@ExperimentalForeignApi
fun clang_EvalResult_dispose(E: CXEvalResult?): Unit {
    return kniBridge350(E.rawValue)
}

@ExperimentalForeignApi
fun clang_findReferencesInFile(cursor: CValue<CXCursor>, file: CXFile?, visitor: CValue<CXCursorAndRangeVisitor>): CXResult {
    memScoped {
        return CXResult.byValue(kniBridge351(cursor.getPointer(memScope).rawValue, file.rawValue, visitor.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_findIncludesInFile(TU: CXTranslationUnit?, file: CXFile?, visitor: CValue<CXCursorAndRangeVisitor>): CXResult {
    memScoped {
        return CXResult.byValue(kniBridge352(TU.rawValue, file.rawValue, visitor.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_findReferencesInFileWithBlock(arg0: CValue<CXCursor>, arg1: CXFile?, arg2: CXCursorAndRangeVisitorBlock?): CXResult {
    memScoped {
        return CXResult.byValue(kniBridge353(arg0.getPointer(memScope).rawValue, arg1.rawValue, arg2.rawValue))
    }
}

@ExperimentalForeignApi
fun clang_findIncludesInFileWithBlock(arg0: CXTranslationUnit?, arg1: CXFile?, arg2: CXCursorAndRangeVisitorBlock?): CXResult {
    return CXResult.byValue(kniBridge354(arg0.rawValue, arg1.rawValue, arg2.rawValue))
}

@ExperimentalForeignApi
fun clang_index_isEntityObjCContainerKind(arg0: CXIdxEntityKind): Int {
    return kniBridge355(arg0.value)
}

@ExperimentalForeignApi
fun clang_index_getObjCContainerDeclInfo(arg0: CValuesRef<CXIdxDeclInfo>?): CPointer<CXIdxObjCContainerDeclInfo>? {
    memScoped {
        return interpretCPointer<CXIdxObjCContainerDeclInfo>(kniBridge356(arg0?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_index_getObjCInterfaceDeclInfo(arg0: CValuesRef<CXIdxDeclInfo>?): CPointer<CXIdxObjCInterfaceDeclInfo>? {
    memScoped {
        return interpretCPointer<CXIdxObjCInterfaceDeclInfo>(kniBridge357(arg0?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_index_getObjCCategoryDeclInfo(arg0: CValuesRef<CXIdxDeclInfo>?): CPointer<CXIdxObjCCategoryDeclInfo>? {
    memScoped {
        return interpretCPointer<CXIdxObjCCategoryDeclInfo>(kniBridge358(arg0?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_index_getObjCProtocolRefListInfo(arg0: CValuesRef<CXIdxDeclInfo>?): CPointer<CXIdxObjCProtocolRefListInfo>? {
    memScoped {
        return interpretCPointer<CXIdxObjCProtocolRefListInfo>(kniBridge359(arg0?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_index_getObjCPropertyDeclInfo(arg0: CValuesRef<CXIdxDeclInfo>?): CPointer<CXIdxObjCPropertyDeclInfo>? {
    memScoped {
        return interpretCPointer<CXIdxObjCPropertyDeclInfo>(kniBridge360(arg0?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_index_getIBOutletCollectionAttrInfo(arg0: CValuesRef<CXIdxAttrInfo>?): CPointer<CXIdxIBOutletCollectionAttrInfo>? {
    memScoped {
        return interpretCPointer<CXIdxIBOutletCollectionAttrInfo>(kniBridge361(arg0?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_index_getCXXClassDeclInfo(arg0: CValuesRef<CXIdxDeclInfo>?): CPointer<CXIdxCXXClassDeclInfo>? {
    memScoped {
        return interpretCPointer<CXIdxCXXClassDeclInfo>(kniBridge362(arg0?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_index_getClientContainer(arg0: CValuesRef<CXIdxContainerInfo>?): CXIdxClientContainer? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge363(arg0?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_index_setClientContainer(arg0: CValuesRef<CXIdxContainerInfo>?, arg1: CXIdxClientContainer?): Unit {
    memScoped {
        return kniBridge364(arg0?.getPointer(memScope).rawValue, arg1.rawValue)
    }
}

@ExperimentalForeignApi
fun clang_index_getClientEntity(arg0: CValuesRef<CXIdxEntityInfo>?): CXIdxClientEntity? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge365(arg0?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_index_setClientEntity(arg0: CValuesRef<CXIdxEntityInfo>?, arg1: CXIdxClientEntity?): Unit {
    memScoped {
        return kniBridge366(arg0?.getPointer(memScope).rawValue, arg1.rawValue)
    }
}

@ExperimentalForeignApi
fun clang_IndexAction_create(CIdx: CXIndex?): CXIndexAction? {
    return interpretCPointer<COpaque>(kniBridge367(CIdx.rawValue))
}

@ExperimentalForeignApi
fun clang_IndexAction_dispose(arg0: CXIndexAction?): Unit {
    return kniBridge368(arg0.rawValue)
}

@ExperimentalForeignApi
fun clang_indexSourceFile(arg0: CXIndexAction?, client_data: CXClientData?, index_callbacks: CValuesRef<IndexerCallbacks>?, index_callbacks_size: Int, index_options: Int, source_filename: String?, command_line_args: CValuesRef<CPointerVar<ByteVar>>?, num_command_line_args: Int, unsaved_files: CValuesRef<CXUnsavedFile>?, num_unsaved_files: Int, out_TU: CValuesRef<CXTranslationUnitVar>?, TU_options: Int): Int {
    memScoped {
        return kniBridge369(arg0.rawValue, client_data.rawValue, index_callbacks?.getPointer(memScope).rawValue, index_callbacks_size, index_options, source_filename?.cstr?.getPointer(memScope).rawValue, command_line_args?.getPointer(memScope).rawValue, num_command_line_args, unsaved_files?.getPointer(memScope).rawValue, num_unsaved_files, out_TU?.getPointer(memScope).rawValue, TU_options)
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_indexSourceFile(arg0: CXIndexAction?, client_data: CXClientData?, index_callbacks: CValuesRef<IndexerCallbacks>?, index_callbacks_size: Int, index_options: Int, source_filename: CValuesRef<ByteVar>?, command_line_args: CValuesRef<CPointerVar<ByteVar>>?, num_command_line_args: Int, unsaved_files: CValuesRef<CXUnsavedFile>?, num_unsaved_files: Int, out_TU: CValuesRef<CXTranslationUnitVar>?, TU_options: Int): Int {
    memScoped {
        return kniBridge370(arg0.rawValue, client_data.rawValue, index_callbacks?.getPointer(memScope).rawValue, index_callbacks_size, index_options, source_filename?.getPointer(memScope).rawValue, command_line_args?.getPointer(memScope).rawValue, num_command_line_args, unsaved_files?.getPointer(memScope).rawValue, num_unsaved_files, out_TU?.getPointer(memScope).rawValue, TU_options)
    }
}

@ExperimentalForeignApi
fun clang_indexSourceFileFullArgv(arg0: CXIndexAction?, client_data: CXClientData?, index_callbacks: CValuesRef<IndexerCallbacks>?, index_callbacks_size: Int, index_options: Int, source_filename: String?, command_line_args: CValuesRef<CPointerVar<ByteVar>>?, num_command_line_args: Int, unsaved_files: CValuesRef<CXUnsavedFile>?, num_unsaved_files: Int, out_TU: CValuesRef<CXTranslationUnitVar>?, TU_options: Int): Int {
    memScoped {
        return kniBridge371(arg0.rawValue, client_data.rawValue, index_callbacks?.getPointer(memScope).rawValue, index_callbacks_size, index_options, source_filename?.cstr?.getPointer(memScope).rawValue, command_line_args?.getPointer(memScope).rawValue, num_command_line_args, unsaved_files?.getPointer(memScope).rawValue, num_unsaved_files, out_TU?.getPointer(memScope).rawValue, TU_options)
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_indexSourceFileFullArgv(arg0: CXIndexAction?, client_data: CXClientData?, index_callbacks: CValuesRef<IndexerCallbacks>?, index_callbacks_size: Int, index_options: Int, source_filename: CValuesRef<ByteVar>?, command_line_args: CValuesRef<CPointerVar<ByteVar>>?, num_command_line_args: Int, unsaved_files: CValuesRef<CXUnsavedFile>?, num_unsaved_files: Int, out_TU: CValuesRef<CXTranslationUnitVar>?, TU_options: Int): Int {
    memScoped {
        return kniBridge372(arg0.rawValue, client_data.rawValue, index_callbacks?.getPointer(memScope).rawValue, index_callbacks_size, index_options, source_filename?.getPointer(memScope).rawValue, command_line_args?.getPointer(memScope).rawValue, num_command_line_args, unsaved_files?.getPointer(memScope).rawValue, num_unsaved_files, out_TU?.getPointer(memScope).rawValue, TU_options)
    }
}

@ExperimentalForeignApi
fun clang_indexTranslationUnit(arg0: CXIndexAction?, client_data: CXClientData?, index_callbacks: CValuesRef<IndexerCallbacks>?, index_callbacks_size: Int, index_options: Int, arg5: CXTranslationUnit?): Int {
    memScoped {
        return kniBridge373(arg0.rawValue, client_data.rawValue, index_callbacks?.getPointer(memScope).rawValue, index_callbacks_size, index_options, arg5.rawValue)
    }
}

@ExperimentalForeignApi
fun clang_indexLoc_getFileLocation(loc: CValue<CXIdxLoc>, indexFile: CValuesRef<CXIdxClientFileVar>?, file: CValuesRef<CXFileVar>?, line: CValuesRef<IntVar>?, column: CValuesRef<IntVar>?, offset: CValuesRef<IntVar>?): Unit {
    memScoped {
        return kniBridge374(loc.getPointer(memScope).rawValue, indexFile?.getPointer(memScope).rawValue, file?.getPointer(memScope).rawValue, line?.getPointer(memScope).rawValue, column?.getPointer(memScope).rawValue, offset?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_indexLoc_getCXSourceLocation(loc: CValue<CXIdxLoc>): CValue<CXSourceLocation> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXSourceLocation>()
        try {
            kniBridge375(loc.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Type_visitFields(T: CValue<CXType>, visitor: CXFieldVisitor?, client_data: CXClientData?): Int {
    memScoped {
        return kniBridge376(T.getPointer(memScope).rawValue, visitor.rawValue, client_data.rawValue)
    }
}

@ExperimentalForeignApi
fun clang_visitCXXBaseClasses(T: CValue<CXType>, visitor: CXFieldVisitor?, client_data: CXClientData?): Int {
    memScoped {
        return kniBridge377(T.getPointer(memScope).rawValue, visitor.rawValue, client_data.rawValue)
    }
}

@ExperimentalForeignApi
fun clang_visitCXXMethods(T: CValue<CXType>, visitor: CXFieldVisitor?, client_data: CXClientData?): Int {
    memScoped {
        return kniBridge378(T.getPointer(memScope).rawValue, visitor.rawValue, client_data.rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getBinaryOperatorKindSpelling(kind: CXBinaryOperatorKind): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge379(kind, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getCursorBinaryOperatorKind(cursor: CValue<CXCursor>): CXBinaryOperatorKind {
    memScoped {
        return kniBridge380(cursor.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_getUnaryOperatorKindSpelling(kind: CXUnaryOperatorKind): CValue<CXString> {
    val kniRetVal = nativeHeap.alloc<CXString>()
    try {
        kniBridge381(kind.value, kniRetVal.rawPtr)
        return kniRetVal.readValue()
    } finally { nativeHeap.free(kniRetVal) }
}

@ExperimentalForeignApi
fun clang_getCursorUnaryOperatorKind(cursor: CValue<CXCursor>): CXUnaryOperatorKind {
    memScoped {
        return CXUnaryOperatorKind.byValue(kniBridge382(cursor.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getRemappings(arg0: String?): CXRemapping? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge383(arg0?.cstr?.getPointer(memScope).rawValue))
    }
}

@kotlin.internal.LowPriorityInOverloadResolution
@ExperimentalForeignApi
fun clang_getRemappings(arg0: CValuesRef<ByteVar>?): CXRemapping? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge384(arg0?.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getRemappingsFromFileList(arg0: CValuesRef<CPointerVar<ByteVar>>?, arg1: Int): CXRemapping? {
    memScoped {
        return interpretCPointer<COpaque>(kniBridge385(arg0?.getPointer(memScope).rawValue, arg1))
    }
}

@ExperimentalForeignApi
fun clang_remap_getNumFiles(arg0: CXRemapping?): Int {
    return kniBridge386(arg0.rawValue)
}

@ExperimentalForeignApi
fun clang_remap_getFilenames(arg0: CXRemapping?, arg1: Int, arg2: CValuesRef<CXString>?, arg3: CValuesRef<CXString>?): Unit {
    memScoped {
        return kniBridge387(arg0.rawValue, arg1, arg2?.getPointer(memScope).rawValue, arg3?.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_remap_dispose(arg0: CXRemapping?): Unit {
    return kniBridge388(arg0.rawValue)
}

@ExperimentalForeignApi
fun clang_Cursor_getAttributeSpelling(cursor: CValue<CXCursor>): CPointer<ByteVar>? {
    memScoped {
        return interpretCPointer<ByteVar>(kniBridge389(cursor.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_getDeclTypeAttributes(cursor: CValue<CXCursor>): CValue<CXTypeAttributes> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXTypeAttributes>()
        try {
            kniBridge390(cursor.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getResultTypeAttributes(typeAttributes: CValue<CXTypeAttributes>): CValue<CXTypeAttributes> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXTypeAttributes>()
        try {
            kniBridge391(typeAttributes.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_getCursorResultTypeAttributes(cursor: CValue<CXCursor>): CValue<CXTypeAttributes> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CXTypeAttributes>()
        try {
            kniBridge392(cursor.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_Type_getNullabilityKind(type: CValue<CXType>, attributes: CValue<CXTypeAttributes>): CXNullabilityKind {
    memScoped {
        return CXNullabilityKind.byValue(kniBridge393(type.getPointer(memScope).rawValue, attributes.getPointer(memScope).rawValue))
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isObjCInitMethod(cursor: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge394(cursor.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isObjCReturningRetainedMethod(cursor: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge395(cursor.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_isObjCConsumingSelfMethod(cursor: CValue<CXCursor>): Int {
    memScoped {
        return kniBridge396(cursor.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getSwiftName(cursor: CValue<CXCursor>): CValue<CString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CString>()
        try {
            kniBridge397(cursor.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_disposeCString(str: CValue<CString>): Unit {
    memScoped {
        return kniBridge398(str.getPointer(memScope).rawValue)
    }
}

@ExperimentalForeignApi
fun clang_Cursor_getObjCProtocolRuntimeName(cursor: CValue<CXCursor>): CValue<CString> {
    memScoped {
        val kniRetVal = nativeHeap.alloc<CString>()
        try {
            kniBridge399(cursor.getPointer(memScope).rawValue, kniRetVal.rawPtr)
            return kniRetVal.readValue()
        } finally { nativeHeap.free(kniRetVal) }
    }
}

@ExperimentalForeignApi
fun clang_visitObjectLikeMacroDefinitions(translationUnit: CXTranslationUnit?, excludeSystemHeaders: Boolean, visitor: MacroVisitor?, client_data: CXClientData?): Int {
    return kniBridge400(translationUnit.rawValue, excludeSystemHeaders.toByte(), visitor.rawValue, client_data.rawValue)
}

@ExperimentalForeignApi
fun clang_getFileUniqueIDHash(file: CXFile?): int32_t {
    return kniBridge401(file.rawValue)
}

@ExperimentalForeignApi
val CINDEX_VERSION_MAJOR: Int get() = 0

@ExperimentalForeignApi
val CINDEX_VERSION_MINOR: Int get() = 65

@ExperimentalForeignApi
val CINDEX_VERSION: Int get() = 65

@ExperimentalForeignApi
val CINDEX_VERSION_STRING: String get() = "0.65"

@ExperimentalForeignApi
typealias CXErrorVar = CPointerVarOf<CXError>

@ExperimentalForeignApi
typealias CXError = CPointer<CXOpaqueError>

@ExperimentalForeignApi
typealias size_tVar = LongVarOf<size_t>

@ExperimentalForeignApi
typealias size_t = Long

@ExperimentalForeignApi
typealias CXVirtualFileOverlayVar = CPointerVarOf<CXVirtualFileOverlay>

@ExperimentalForeignApi
typealias CXVirtualFileOverlay = CPointer<CXVirtualFileOverlayImpl>

@ExperimentalForeignApi
typealias CXModuleMapDescriptorVar = CPointerVarOf<CXModuleMapDescriptor>

@ExperimentalForeignApi
typealias CXModuleMapDescriptor = CPointer<CXModuleMapDescriptorImpl>

@ExperimentalForeignApi
typealias CXFileVar = CPointerVarOf<CXFile>

@ExperimentalForeignApi
typealias CXFile = COpaquePointer

@ExperimentalForeignApi
typealias __time_tVar = LongVarOf<__time_t>

@ExperimentalForeignApi
typealias __time_t = Long

@ExperimentalForeignApi
typealias time_tVar = LongVarOf<time_t>

@ExperimentalForeignApi
typealias time_t = __time_t

@ExperimentalForeignApi
typealias CXDiagnosticVar = CPointerVarOf<CXDiagnostic>

@ExperimentalForeignApi
typealias CXDiagnostic = COpaquePointer

@ExperimentalForeignApi
typealias CXDiagnosticSetVar = CPointerVarOf<CXDiagnosticSet>

@ExperimentalForeignApi
typealias CXDiagnosticSet = COpaquePointer

@ExperimentalForeignApi
typealias CXIndexVar = CPointerVarOf<CXIndex>

@ExperimentalForeignApi
typealias CXIndex = COpaquePointer

@ExperimentalForeignApi
typealias CXTargetInfoVar = CPointerVarOf<CXTargetInfo>

@ExperimentalForeignApi
typealias CXTargetInfo = CPointer<CXTargetInfoImpl>

@ExperimentalForeignApi
typealias CXTranslationUnitVar = CPointerVarOf<CXTranslationUnit>

@ExperimentalForeignApi
typealias CXTranslationUnit = CPointer<CXTranslationUnitImpl>

@ExperimentalForeignApi
typealias CXClientDataVar = CPointerVarOf<CXClientData>

@ExperimentalForeignApi
typealias CXClientData = COpaquePointer

@ExperimentalForeignApi
typealias CXCursorSetVar = CPointerVarOf<CXCursorSet>

@ExperimentalForeignApi
typealias CXCursorSet = CPointer<CXCursorSetImpl>

@ExperimentalForeignApi
typealias CXCursorVisitorVar = CPointerVarOf<CXCursorVisitor>

@ExperimentalForeignApi
typealias CXCursorVisitor = CPointer<CFunction<(CValue<CXCursor>, CValue<CXCursor>, CXClientData?) -> CXChildVisitResult>>

@ExperimentalForeignApi
typealias CXCursorVisitorBlockVar = CPointerVarOf<CXCursorVisitorBlock>

@ExperimentalForeignApi
typealias CXCursorVisitorBlock = CPointer<_CXChildVisitResult>

@ExperimentalForeignApi
typealias CXPrintingPolicyVar = CPointerVarOf<CXPrintingPolicy>

@ExperimentalForeignApi
typealias CXPrintingPolicy = COpaquePointer

@ExperimentalForeignApi
typealias CXModuleVar = CPointerVarOf<CXModule>

@ExperimentalForeignApi
typealias CXModule = COpaquePointer

@ExperimentalForeignApi
typealias CXCompletionStringVar = CPointerVarOf<CXCompletionString>

@ExperimentalForeignApi
typealias CXCompletionString = COpaquePointer

@ExperimentalForeignApi
typealias CXInclusionVisitorVar = CPointerVarOf<CXInclusionVisitor>

@ExperimentalForeignApi
typealias CXInclusionVisitor = CPointer<CFunction<(CXFile?, CPointer<CXSourceLocation>?, Int, CXClientData?) -> Unit>>

@ExperimentalForeignApi
typealias CXEvalResultVar = CPointerVarOf<CXEvalResult>

@ExperimentalForeignApi
typealias CXEvalResult = COpaquePointer

@ExperimentalForeignApi
typealias CXCursorAndRangeVisitorBlockVar = CPointerVarOf<CXCursorAndRangeVisitorBlock>

@ExperimentalForeignApi
typealias CXCursorAndRangeVisitorBlock = CPointer<_CXCursorAndRangeVisitorBlock>

@ExperimentalForeignApi
typealias CXIdxClientFileVar = CPointerVarOf<CXIdxClientFile>

@ExperimentalForeignApi
typealias CXIdxClientFile = COpaquePointer

@ExperimentalForeignApi
typealias CXIdxClientEntityVar = CPointerVarOf<CXIdxClientEntity>

@ExperimentalForeignApi
typealias CXIdxClientEntity = COpaquePointer

@ExperimentalForeignApi
typealias CXIdxClientContainerVar = CPointerVarOf<CXIdxClientContainer>

@ExperimentalForeignApi
typealias CXIdxClientContainer = COpaquePointer

@ExperimentalForeignApi
typealias CXIdxClientASTFileVar = CPointerVarOf<CXIdxClientASTFile>

@ExperimentalForeignApi
typealias CXIdxClientASTFile = COpaquePointer

@ExperimentalForeignApi
typealias CXIndexActionVar = CPointerVarOf<CXIndexAction>

@ExperimentalForeignApi
typealias CXIndexAction = COpaquePointer

@ExperimentalForeignApi
typealias CXFieldVisitorVar = CPointerVarOf<CXFieldVisitor>

@ExperimentalForeignApi
typealias CXFieldVisitor = CPointer<CFunction<(CValue<CXCursor>, CXClientData?) -> CXVisitorResult>>

@ExperimentalForeignApi
typealias CXRemappingVar = CPointerVarOf<CXRemapping>

@ExperimentalForeignApi
typealias CXRemapping = COpaquePointer

@ExperimentalForeignApi
typealias MacroVisitorVar = CPointerVarOf<MacroVisitor>

@ExperimentalForeignApi
typealias MacroVisitor = CPointer<CFunction<(CXClientData?, CPointer<ByteVar>?, CValue<CXSourceLocation>, CXFile?) -> Unit>>

@ExperimentalForeignApi
typealias int32_tVar = IntVarOf<int32_t>

@ExperimentalForeignApi
typealias int32_t = Int


@ExperimentalForeignApi
val CXDiagnostic_DisplaySourceLocation: CXDiagnosticDisplayOptions get() = 1

@ExperimentalForeignApi
val CXDiagnostic_DisplayColumn: CXDiagnosticDisplayOptions get() = 2

@ExperimentalForeignApi
val CXDiagnostic_DisplaySourceRanges: CXDiagnosticDisplayOptions get() = 4

@ExperimentalForeignApi
val CXDiagnostic_DisplayOption: CXDiagnosticDisplayOptions get() = 8

@ExperimentalForeignApi
val CXDiagnostic_DisplayCategoryId: CXDiagnosticDisplayOptions get() = 16

@ExperimentalForeignApi
val CXDiagnostic_DisplayCategoryName: CXDiagnosticDisplayOptions get() = 32

@ExperimentalForeignApi
typealias CXDiagnosticDisplayOptionsVar = IntVarOf<CXDiagnosticDisplayOptions>

@ExperimentalForeignApi
typealias CXDiagnosticDisplayOptions = Int


@ExperimentalForeignApi
val CXChoice_Default: CXChoice get() = 0

@ExperimentalForeignApi
val CXChoice_Enabled: CXChoice get() = 1

@ExperimentalForeignApi
val CXChoice_Disabled: CXChoice get() = 2

@ExperimentalForeignApi
typealias CXChoiceVar = IntVarOf<CXChoice>

@ExperimentalForeignApi
typealias CXChoice = Int


@ExperimentalForeignApi
val CXGlobalOpt_None: CXGlobalOptFlags get() = 0

@ExperimentalForeignApi
val CXGlobalOpt_ThreadBackgroundPriorityForIndexing: CXGlobalOptFlags get() = 1

@ExperimentalForeignApi
val CXGlobalOpt_ThreadBackgroundPriorityForEditing: CXGlobalOptFlags get() = 2

@ExperimentalForeignApi
val CXGlobalOpt_ThreadBackgroundPriorityForAll: CXGlobalOptFlags get() = 3

@ExperimentalForeignApi
typealias CXGlobalOptFlagsVar = IntVarOf<CXGlobalOptFlags>

@ExperimentalForeignApi
typealias CXGlobalOptFlags = Int


@ExperimentalForeignApi
val CXTranslationUnit_None: CXTranslationUnit_Flags get() = 0

@ExperimentalForeignApi
val CXTranslationUnit_DetailedPreprocessingRecord: CXTranslationUnit_Flags get() = 1

@ExperimentalForeignApi
val CXTranslationUnit_Incomplete: CXTranslationUnit_Flags get() = 2

@ExperimentalForeignApi
val CXTranslationUnit_PrecompiledPreamble: CXTranslationUnit_Flags get() = 4

@ExperimentalForeignApi
val CXTranslationUnit_CacheCompletionResults: CXTranslationUnit_Flags get() = 8

@ExperimentalForeignApi
val CXTranslationUnit_ForSerialization: CXTranslationUnit_Flags get() = 16

@ExperimentalForeignApi
val CXTranslationUnit_CXXChainedPCH: CXTranslationUnit_Flags get() = 32

@ExperimentalForeignApi
val CXTranslationUnit_SkipFunctionBodies: CXTranslationUnit_Flags get() = 64

@ExperimentalForeignApi
val CXTranslationUnit_IncludeBriefCommentsInCodeCompletion: CXTranslationUnit_Flags get() = 128

@ExperimentalForeignApi
val CXTranslationUnit_CreatePreambleOnFirstParse: CXTranslationUnit_Flags get() = 256

@ExperimentalForeignApi
val CXTranslationUnit_KeepGoing: CXTranslationUnit_Flags get() = 512

@ExperimentalForeignApi
val CXTranslationUnit_SingleFileParse: CXTranslationUnit_Flags get() = 1024

@ExperimentalForeignApi
val CXTranslationUnit_LimitSkipFunctionBodiesToPreamble: CXTranslationUnit_Flags get() = 2048

@ExperimentalForeignApi
val CXTranslationUnit_IncludeAttributedTypes: CXTranslationUnit_Flags get() = 4096

@ExperimentalForeignApi
val CXTranslationUnit_VisitImplicitAttributes: CXTranslationUnit_Flags get() = 8192

@ExperimentalForeignApi
val CXTranslationUnit_IgnoreNonErrorsFromIncludedFiles: CXTranslationUnit_Flags get() = 16384

@ExperimentalForeignApi
val CXTranslationUnit_RetainExcludedConditionalBlocks: CXTranslationUnit_Flags get() = 32768

@ExperimentalForeignApi
typealias CXTranslationUnit_FlagsVar = IntVarOf<CXTranslationUnit_Flags>

@ExperimentalForeignApi
typealias CXTranslationUnit_Flags = Int


@ExperimentalForeignApi
val CXSaveTranslationUnit_None: CXSaveTranslationUnit_Flags get() = 0

@ExperimentalForeignApi
typealias CXSaveTranslationUnit_FlagsVar = IntVarOf<CXSaveTranslationUnit_Flags>

@ExperimentalForeignApi
typealias CXSaveTranslationUnit_Flags = Int


@ExperimentalForeignApi
val CXReparse_None: CXReparse_Flags get() = 0

@ExperimentalForeignApi
typealias CXReparse_FlagsVar = IntVarOf<CXReparse_Flags>

@ExperimentalForeignApi
typealias CXReparse_Flags = Int


@ExperimentalForeignApi
val CXTLS_None: CXTLSKind get() = 0

@ExperimentalForeignApi
val CXTLS_Dynamic: CXTLSKind get() = 1

@ExperimentalForeignApi
val CXTLS_Static: CXTLSKind get() = 2

@ExperimentalForeignApi
typealias CXTLSKindVar = IntVarOf<CXTLSKind>

@ExperimentalForeignApi
typealias CXTLSKind = Int


@ExperimentalForeignApi
val CXTypeNullability_NonNull: CXTypeNullabilityKind get() = 0

@ExperimentalForeignApi
val CXTypeNullability_Nullable: CXTypeNullabilityKind get() = 1

@ExperimentalForeignApi
val CXTypeNullability_Unspecified: CXTypeNullabilityKind get() = 2

@ExperimentalForeignApi
val CXTypeNullability_Invalid: CXTypeNullabilityKind get() = 3

@ExperimentalForeignApi
val CXTypeNullability_NullableResult: CXTypeNullabilityKind get() = 4

@ExperimentalForeignApi
typealias CXTypeNullabilityKindVar = IntVarOf<CXTypeNullabilityKind>

@ExperimentalForeignApi
typealias CXTypeNullabilityKind = Int


@ExperimentalForeignApi
val CXTypeLayoutError_Invalid: CXTypeLayoutError get() = -1

@ExperimentalForeignApi
val CXTypeLayoutError_Incomplete: CXTypeLayoutError get() = -2

@ExperimentalForeignApi
val CXTypeLayoutError_Dependent: CXTypeLayoutError get() = -3

@ExperimentalForeignApi
val CXTypeLayoutError_NotConstantSize: CXTypeLayoutError get() = -4

@ExperimentalForeignApi
val CXTypeLayoutError_InvalidFieldName: CXTypeLayoutError get() = -5

@ExperimentalForeignApi
val CXTypeLayoutError_Undeduced: CXTypeLayoutError get() = -6

@ExperimentalForeignApi
typealias CXTypeLayoutErrorVar = IntVarOf<CXTypeLayoutError>

@ExperimentalForeignApi
typealias CXTypeLayoutError = Int


@ExperimentalForeignApi
val CXRefQualifier_None: CXRefQualifierKind get() = 0

@ExperimentalForeignApi
val CXRefQualifier_LValue: CXRefQualifierKind get() = 1

@ExperimentalForeignApi
val CXRefQualifier_RValue: CXRefQualifierKind get() = 2

@ExperimentalForeignApi
typealias CXRefQualifierKindVar = IntVarOf<CXRefQualifierKind>

@ExperimentalForeignApi
typealias CXRefQualifierKind = Int


@ExperimentalForeignApi
val CX_BO_Invalid: CX_BinaryOperatorKind get() = 0

@ExperimentalForeignApi
val CX_BO_PtrMemD: CX_BinaryOperatorKind get() = 1

@ExperimentalForeignApi
val CX_BO_PtrMemI: CX_BinaryOperatorKind get() = 2

@ExperimentalForeignApi
val CX_BO_Mul: CX_BinaryOperatorKind get() = 3

@ExperimentalForeignApi
val CX_BO_Div: CX_BinaryOperatorKind get() = 4

@ExperimentalForeignApi
val CX_BO_Rem: CX_BinaryOperatorKind get() = 5

@ExperimentalForeignApi
val CX_BO_Add: CX_BinaryOperatorKind get() = 6

@ExperimentalForeignApi
val CX_BO_Sub: CX_BinaryOperatorKind get() = 7

@ExperimentalForeignApi
val CX_BO_Shl: CX_BinaryOperatorKind get() = 8

@ExperimentalForeignApi
val CX_BO_Shr: CX_BinaryOperatorKind get() = 9

@ExperimentalForeignApi
val CX_BO_Cmp: CX_BinaryOperatorKind get() = 10

@ExperimentalForeignApi
val CX_BO_LT: CX_BinaryOperatorKind get() = 11

@ExperimentalForeignApi
val CX_BO_GT: CX_BinaryOperatorKind get() = 12

@ExperimentalForeignApi
val CX_BO_LE: CX_BinaryOperatorKind get() = 13

@ExperimentalForeignApi
val CX_BO_GE: CX_BinaryOperatorKind get() = 14

@ExperimentalForeignApi
val CX_BO_EQ: CX_BinaryOperatorKind get() = 15

@ExperimentalForeignApi
val CX_BO_NE: CX_BinaryOperatorKind get() = 16

@ExperimentalForeignApi
val CX_BO_And: CX_BinaryOperatorKind get() = 17

@ExperimentalForeignApi
val CX_BO_Xor: CX_BinaryOperatorKind get() = 18

@ExperimentalForeignApi
val CX_BO_Or: CX_BinaryOperatorKind get() = 19

@ExperimentalForeignApi
val CX_BO_LAnd: CX_BinaryOperatorKind get() = 20

@ExperimentalForeignApi
val CX_BO_LOr: CX_BinaryOperatorKind get() = 21

@ExperimentalForeignApi
val CX_BO_Assign: CX_BinaryOperatorKind get() = 22

@ExperimentalForeignApi
val CX_BO_MulAssign: CX_BinaryOperatorKind get() = 23

@ExperimentalForeignApi
val CX_BO_DivAssign: CX_BinaryOperatorKind get() = 24

@ExperimentalForeignApi
val CX_BO_RemAssign: CX_BinaryOperatorKind get() = 25

@ExperimentalForeignApi
val CX_BO_AddAssign: CX_BinaryOperatorKind get() = 26

@ExperimentalForeignApi
val CX_BO_SubAssign: CX_BinaryOperatorKind get() = 27

@ExperimentalForeignApi
val CX_BO_ShlAssign: CX_BinaryOperatorKind get() = 28

@ExperimentalForeignApi
val CX_BO_ShrAssign: CX_BinaryOperatorKind get() = 29

@ExperimentalForeignApi
val CX_BO_AndAssign: CX_BinaryOperatorKind get() = 30

@ExperimentalForeignApi
val CX_BO_XorAssign: CX_BinaryOperatorKind get() = 31

@ExperimentalForeignApi
val CX_BO_OrAssign: CX_BinaryOperatorKind get() = 32

@ExperimentalForeignApi
val CX_BO_Comma: CX_BinaryOperatorKind get() = 33

@ExperimentalForeignApi
val CX_BO_LAST: CX_BinaryOperatorKind get() = 33

@ExperimentalForeignApi
typealias CX_BinaryOperatorKindVar = IntVarOf<CX_BinaryOperatorKind>

@ExperimentalForeignApi
typealias CX_BinaryOperatorKind = Int


@ExperimentalForeignApi
val CXPrintingPolicy_Indentation: CXPrintingPolicyProperty get() = 0

@ExperimentalForeignApi
val CXPrintingPolicy_SuppressSpecifiers: CXPrintingPolicyProperty get() = 1

@ExperimentalForeignApi
val CXPrintingPolicy_SuppressTagKeyword: CXPrintingPolicyProperty get() = 2

@ExperimentalForeignApi
val CXPrintingPolicy_IncludeTagDefinition: CXPrintingPolicyProperty get() = 3

@ExperimentalForeignApi
val CXPrintingPolicy_SuppressScope: CXPrintingPolicyProperty get() = 4

@ExperimentalForeignApi
val CXPrintingPolicy_SuppressUnwrittenScope: CXPrintingPolicyProperty get() = 5

@ExperimentalForeignApi
val CXPrintingPolicy_SuppressInitializers: CXPrintingPolicyProperty get() = 6

@ExperimentalForeignApi
val CXPrintingPolicy_ConstantArraySizeAsWritten: CXPrintingPolicyProperty get() = 7

@ExperimentalForeignApi
val CXPrintingPolicy_AnonymousTagLocations: CXPrintingPolicyProperty get() = 8

@ExperimentalForeignApi
val CXPrintingPolicy_SuppressStrongLifetime: CXPrintingPolicyProperty get() = 9

@ExperimentalForeignApi
val CXPrintingPolicy_SuppressLifetimeQualifiers: CXPrintingPolicyProperty get() = 10

@ExperimentalForeignApi
val CXPrintingPolicy_SuppressTemplateArgsInCXXConstructors: CXPrintingPolicyProperty get() = 11

@ExperimentalForeignApi
val CXPrintingPolicy_Bool: CXPrintingPolicyProperty get() = 12

@ExperimentalForeignApi
val CXPrintingPolicy_Restrict: CXPrintingPolicyProperty get() = 13

@ExperimentalForeignApi
val CXPrintingPolicy_Alignof: CXPrintingPolicyProperty get() = 14

@ExperimentalForeignApi
val CXPrintingPolicy_UnderscoreAlignof: CXPrintingPolicyProperty get() = 15

@ExperimentalForeignApi
val CXPrintingPolicy_UseVoidForZeroParams: CXPrintingPolicyProperty get() = 16

@ExperimentalForeignApi
val CXPrintingPolicy_TerseOutput: CXPrintingPolicyProperty get() = 17

@ExperimentalForeignApi
val CXPrintingPolicy_PolishForDeclaration: CXPrintingPolicyProperty get() = 18

@ExperimentalForeignApi
val CXPrintingPolicy_Half: CXPrintingPolicyProperty get() = 19

@ExperimentalForeignApi
val CXPrintingPolicy_MSWChar: CXPrintingPolicyProperty get() = 20

@ExperimentalForeignApi
val CXPrintingPolicy_IncludeNewlines: CXPrintingPolicyProperty get() = 21

@ExperimentalForeignApi
val CXPrintingPolicy_MSVCFormatting: CXPrintingPolicyProperty get() = 22

@ExperimentalForeignApi
val CXPrintingPolicy_ConstantsAsWritten: CXPrintingPolicyProperty get() = 23

@ExperimentalForeignApi
val CXPrintingPolicy_SuppressImplicitBase: CXPrintingPolicyProperty get() = 24

@ExperimentalForeignApi
val CXPrintingPolicy_FullyQualifiedName: CXPrintingPolicyProperty get() = 25

@ExperimentalForeignApi
val CXPrintingPolicy_LastProperty: CXPrintingPolicyProperty get() = 25

@ExperimentalForeignApi
typealias CXPrintingPolicyPropertyVar = IntVarOf<CXPrintingPolicyProperty>

@ExperimentalForeignApi
typealias CXPrintingPolicyProperty = Int


@ExperimentalForeignApi
val CXObjCPropertyAttr_noattr: CXObjCPropertyAttrKind get() = 0

@ExperimentalForeignApi
val CXObjCPropertyAttr_readonly: CXObjCPropertyAttrKind get() = 1

@ExperimentalForeignApi
val CXObjCPropertyAttr_getter: CXObjCPropertyAttrKind get() = 2

@ExperimentalForeignApi
val CXObjCPropertyAttr_assign: CXObjCPropertyAttrKind get() = 4

@ExperimentalForeignApi
val CXObjCPropertyAttr_readwrite: CXObjCPropertyAttrKind get() = 8

@ExperimentalForeignApi
val CXObjCPropertyAttr_retain: CXObjCPropertyAttrKind get() = 16

@ExperimentalForeignApi
val CXObjCPropertyAttr_copy: CXObjCPropertyAttrKind get() = 32

@ExperimentalForeignApi
val CXObjCPropertyAttr_nonatomic: CXObjCPropertyAttrKind get() = 64

@ExperimentalForeignApi
val CXObjCPropertyAttr_setter: CXObjCPropertyAttrKind get() = 128

@ExperimentalForeignApi
val CXObjCPropertyAttr_atomic: CXObjCPropertyAttrKind get() = 256

@ExperimentalForeignApi
val CXObjCPropertyAttr_weak: CXObjCPropertyAttrKind get() = 512

@ExperimentalForeignApi
val CXObjCPropertyAttr_strong: CXObjCPropertyAttrKind get() = 1024

@ExperimentalForeignApi
val CXObjCPropertyAttr_unsafe_unretained: CXObjCPropertyAttrKind get() = 2048

@ExperimentalForeignApi
val CXObjCPropertyAttr_class: CXObjCPropertyAttrKind get() = 4096

@ExperimentalForeignApi
typealias CXObjCPropertyAttrKindVar = IntVarOf<CXObjCPropertyAttrKind>

@ExperimentalForeignApi
typealias CXObjCPropertyAttrKind = Int


@ExperimentalForeignApi
val CXObjCDeclQualifier_None: CXObjCDeclQualifierKind get() = 0

@ExperimentalForeignApi
val CXObjCDeclQualifier_In: CXObjCDeclQualifierKind get() = 1

@ExperimentalForeignApi
val CXObjCDeclQualifier_Inout: CXObjCDeclQualifierKind get() = 2

@ExperimentalForeignApi
val CXObjCDeclQualifier_Out: CXObjCDeclQualifierKind get() = 4

@ExperimentalForeignApi
val CXObjCDeclQualifier_Bycopy: CXObjCDeclQualifierKind get() = 8

@ExperimentalForeignApi
val CXObjCDeclQualifier_Byref: CXObjCDeclQualifierKind get() = 16

@ExperimentalForeignApi
val CXObjCDeclQualifier_Oneway: CXObjCDeclQualifierKind get() = 32

@ExperimentalForeignApi
typealias CXObjCDeclQualifierKindVar = IntVarOf<CXObjCDeclQualifierKind>

@ExperimentalForeignApi
typealias CXObjCDeclQualifierKind = Int


@ExperimentalForeignApi
val CXNameRange_WantQualifier: CXNameRefFlags get() = 1

@ExperimentalForeignApi
val CXNameRange_WantTemplateArgs: CXNameRefFlags get() = 2

@ExperimentalForeignApi
val CXNameRange_WantSinglePiece: CXNameRefFlags get() = 4

@ExperimentalForeignApi
typealias CXNameRefFlagsVar = IntVarOf<CXNameRefFlags>

@ExperimentalForeignApi
typealias CXNameRefFlags = Int


@ExperimentalForeignApi
val CXCodeComplete_IncludeMacros: CXCodeComplete_Flags get() = 1

@ExperimentalForeignApi
val CXCodeComplete_IncludeCodePatterns: CXCodeComplete_Flags get() = 2

@ExperimentalForeignApi
val CXCodeComplete_IncludeBriefComments: CXCodeComplete_Flags get() = 4

@ExperimentalForeignApi
val CXCodeComplete_SkipPreamble: CXCodeComplete_Flags get() = 8

@ExperimentalForeignApi
val CXCodeComplete_IncludeCompletionsWithFixIts: CXCodeComplete_Flags get() = 16

@ExperimentalForeignApi
typealias CXCodeComplete_FlagsVar = IntVarOf<CXCodeComplete_Flags>

@ExperimentalForeignApi
typealias CXCodeComplete_Flags = Int


@ExperimentalForeignApi
val CXCompletionContext_Unexposed: CXCompletionContext get() = 0

@ExperimentalForeignApi
val CXCompletionContext_AnyType: CXCompletionContext get() = 1

@ExperimentalForeignApi
val CXCompletionContext_AnyValue: CXCompletionContext get() = 2

@ExperimentalForeignApi
val CXCompletionContext_ObjCObjectValue: CXCompletionContext get() = 4

@ExperimentalForeignApi
val CXCompletionContext_ObjCSelectorValue: CXCompletionContext get() = 8

@ExperimentalForeignApi
val CXCompletionContext_CXXClassTypeValue: CXCompletionContext get() = 16

@ExperimentalForeignApi
val CXCompletionContext_DotMemberAccess: CXCompletionContext get() = 32

@ExperimentalForeignApi
val CXCompletionContext_ArrowMemberAccess: CXCompletionContext get() = 64

@ExperimentalForeignApi
val CXCompletionContext_ObjCPropertyAccess: CXCompletionContext get() = 128

@ExperimentalForeignApi
val CXCompletionContext_EnumTag: CXCompletionContext get() = 256

@ExperimentalForeignApi
val CXCompletionContext_UnionTag: CXCompletionContext get() = 512

@ExperimentalForeignApi
val CXCompletionContext_StructTag: CXCompletionContext get() = 1024

@ExperimentalForeignApi
val CXCompletionContext_ClassTag: CXCompletionContext get() = 2048

@ExperimentalForeignApi
val CXCompletionContext_Namespace: CXCompletionContext get() = 4096

@ExperimentalForeignApi
val CXCompletionContext_NestedNameSpecifier: CXCompletionContext get() = 8192

@ExperimentalForeignApi
val CXCompletionContext_ObjCInterface: CXCompletionContext get() = 16384

@ExperimentalForeignApi
val CXCompletionContext_ObjCProtocol: CXCompletionContext get() = 32768

@ExperimentalForeignApi
val CXCompletionContext_ObjCCategory: CXCompletionContext get() = 65536

@ExperimentalForeignApi
val CXCompletionContext_ObjCInstanceMessage: CXCompletionContext get() = 131072

@ExperimentalForeignApi
val CXCompletionContext_ObjCClassMessage: CXCompletionContext get() = 262144

@ExperimentalForeignApi
val CXCompletionContext_ObjCSelectorName: CXCompletionContext get() = 524288

@ExperimentalForeignApi
val CXCompletionContext_MacroName: CXCompletionContext get() = 1048576

@ExperimentalForeignApi
val CXCompletionContext_NaturalLanguage: CXCompletionContext get() = 2097152

@ExperimentalForeignApi
val CXCompletionContext_IncludedFile: CXCompletionContext get() = 4194304

@ExperimentalForeignApi
val CXCompletionContext_Unknown: CXCompletionContext get() = 8388607

@ExperimentalForeignApi
typealias CXCompletionContextVar = IntVarOf<CXCompletionContext>

@ExperimentalForeignApi
typealias CXCompletionContext = Int


@ExperimentalForeignApi
val CXIdxEntityLang_None: CXIdxEntityLanguage get() = 0

@ExperimentalForeignApi
val CXIdxEntityLang_C: CXIdxEntityLanguage get() = 1

@ExperimentalForeignApi
val CXIdxEntityLang_ObjC: CXIdxEntityLanguage get() = 2

@ExperimentalForeignApi
val CXIdxEntityLang_CXX: CXIdxEntityLanguage get() = 3

@ExperimentalForeignApi
val CXIdxEntityLang_Swift: CXIdxEntityLanguage get() = 4

@ExperimentalForeignApi
typealias CXIdxEntityLanguageVar = IntVarOf<CXIdxEntityLanguage>

@ExperimentalForeignApi
typealias CXIdxEntityLanguage = Int


@ExperimentalForeignApi
val CXIdxEntity_NonTemplate: CXIdxEntityCXXTemplateKind get() = 0

@ExperimentalForeignApi
val CXIdxEntity_Template: CXIdxEntityCXXTemplateKind get() = 1

@ExperimentalForeignApi
val CXIdxEntity_TemplatePartialSpecialization: CXIdxEntityCXXTemplateKind get() = 2

@ExperimentalForeignApi
val CXIdxEntity_TemplateSpecialization: CXIdxEntityCXXTemplateKind get() = 3

@ExperimentalForeignApi
typealias CXIdxEntityCXXTemplateKindVar = IntVarOf<CXIdxEntityCXXTemplateKind>

@ExperimentalForeignApi
typealias CXIdxEntityCXXTemplateKind = Int


@ExperimentalForeignApi
val CXIdxAttr_Unexposed: CXIdxAttrKind get() = 0

@ExperimentalForeignApi
val CXIdxAttr_IBAction: CXIdxAttrKind get() = 1

@ExperimentalForeignApi
val CXIdxAttr_IBOutlet: CXIdxAttrKind get() = 2

@ExperimentalForeignApi
val CXIdxAttr_IBOutletCollection: CXIdxAttrKind get() = 3

@ExperimentalForeignApi
typealias CXIdxAttrKindVar = IntVarOf<CXIdxAttrKind>

@ExperimentalForeignApi
typealias CXIdxAttrKind = Int


@ExperimentalForeignApi
val CXIdxDeclFlag_Skipped: CXIdxDeclInfoFlags get() = 1

@ExperimentalForeignApi
typealias CXIdxDeclInfoFlagsVar = IntVarOf<CXIdxDeclInfoFlags>

@ExperimentalForeignApi
typealias CXIdxDeclInfoFlags = Int


@ExperimentalForeignApi
val CXIdxObjCContainer_ForwardRef: CXIdxObjCContainerKind get() = 0

@ExperimentalForeignApi
val CXIdxObjCContainer_Interface: CXIdxObjCContainerKind get() = 1

@ExperimentalForeignApi
val CXIdxObjCContainer_Implementation: CXIdxObjCContainerKind get() = 2

@ExperimentalForeignApi
typealias CXIdxObjCContainerKindVar = IntVarOf<CXIdxObjCContainerKind>

@ExperimentalForeignApi
typealias CXIdxObjCContainerKind = Int


@ExperimentalForeignApi
val CXIdxEntityRef_Direct: CXIdxEntityRefKind get() = 1

@ExperimentalForeignApi
val CXIdxEntityRef_Implicit: CXIdxEntityRefKind get() = 2

@ExperimentalForeignApi
typealias CXIdxEntityRefKindVar = IntVarOf<CXIdxEntityRefKind>

@ExperimentalForeignApi
typealias CXIdxEntityRefKind = Int


@ExperimentalForeignApi
val CXSymbolRole_None: CXSymbolRole get() = 0

@ExperimentalForeignApi
val CXSymbolRole_Declaration: CXSymbolRole get() = 1

@ExperimentalForeignApi
val CXSymbolRole_Definition: CXSymbolRole get() = 2

@ExperimentalForeignApi
val CXSymbolRole_Reference: CXSymbolRole get() = 4

@ExperimentalForeignApi
val CXSymbolRole_Read: CXSymbolRole get() = 8

@ExperimentalForeignApi
val CXSymbolRole_Write: CXSymbolRole get() = 16

@ExperimentalForeignApi
val CXSymbolRole_Call: CXSymbolRole get() = 32

@ExperimentalForeignApi
val CXSymbolRole_Dynamic: CXSymbolRole get() = 64

@ExperimentalForeignApi
val CXSymbolRole_AddressOf: CXSymbolRole get() = 128

@ExperimentalForeignApi
val CXSymbolRole_Implicit: CXSymbolRole get() = 256

@ExperimentalForeignApi
typealias CXSymbolRoleVar = IntVarOf<CXSymbolRole>

@ExperimentalForeignApi
typealias CXSymbolRole = Int


@ExperimentalForeignApi
val CXIndexOpt_None: CXIndexOptFlags get() = 0

@ExperimentalForeignApi
val CXIndexOpt_SuppressRedundantRefs: CXIndexOptFlags get() = 1

@ExperimentalForeignApi
val CXIndexOpt_IndexFunctionLocalSymbols: CXIndexOptFlags get() = 2

@ExperimentalForeignApi
val CXIndexOpt_IndexImplicitTemplateInstantiations: CXIndexOptFlags get() = 4

@ExperimentalForeignApi
val CXIndexOpt_SuppressWarnings: CXIndexOptFlags get() = 8

@ExperimentalForeignApi
val CXIndexOpt_SkipParsedBodiesInSession: CXIndexOptFlags get() = 16

@ExperimentalForeignApi
val CXIndexOpt_IndexGeneratedDeclarations: CXIndexOptFlags get() = -2147483648

@ExperimentalForeignApi
typealias CXIndexOptFlagsVar = IntVarOf<CXIndexOptFlags>

@ExperimentalForeignApi
typealias CXIndexOptFlags = Int


@ExperimentalForeignApi
val CXBinaryOperator_Invalid: CXBinaryOperatorKind get() = 0

@ExperimentalForeignApi
val CXBinaryOperator_PtrMemD: CXBinaryOperatorKind get() = 1

@ExperimentalForeignApi
val CXBinaryOperator_PtrMemI: CXBinaryOperatorKind get() = 2

@ExperimentalForeignApi
val CXBinaryOperator_Mul: CXBinaryOperatorKind get() = 3

@ExperimentalForeignApi
val CXBinaryOperator_Div: CXBinaryOperatorKind get() = 4

@ExperimentalForeignApi
val CXBinaryOperator_Rem: CXBinaryOperatorKind get() = 5

@ExperimentalForeignApi
val CXBinaryOperator_Add: CXBinaryOperatorKind get() = 6

@ExperimentalForeignApi
val CXBinaryOperator_Sub: CXBinaryOperatorKind get() = 7

@ExperimentalForeignApi
val CXBinaryOperator_Shl: CXBinaryOperatorKind get() = 8

@ExperimentalForeignApi
val CXBinaryOperator_Shr: CXBinaryOperatorKind get() = 9

@ExperimentalForeignApi
val CXBinaryOperator_Cmp: CXBinaryOperatorKind get() = 10

@ExperimentalForeignApi
val CXBinaryOperator_LT: CXBinaryOperatorKind get() = 11

@ExperimentalForeignApi
val CXBinaryOperator_GT: CXBinaryOperatorKind get() = 12

@ExperimentalForeignApi
val CXBinaryOperator_LE: CXBinaryOperatorKind get() = 13

@ExperimentalForeignApi
val CXBinaryOperator_GE: CXBinaryOperatorKind get() = 14

@ExperimentalForeignApi
val CXBinaryOperator_EQ: CXBinaryOperatorKind get() = 15

@ExperimentalForeignApi
val CXBinaryOperator_NE: CXBinaryOperatorKind get() = 16

@ExperimentalForeignApi
val CXBinaryOperator_And: CXBinaryOperatorKind get() = 17

@ExperimentalForeignApi
val CXBinaryOperator_Xor: CXBinaryOperatorKind get() = 18

@ExperimentalForeignApi
val CXBinaryOperator_Or: CXBinaryOperatorKind get() = 19

@ExperimentalForeignApi
val CXBinaryOperator_LAnd: CXBinaryOperatorKind get() = 20

@ExperimentalForeignApi
val CXBinaryOperator_LOr: CXBinaryOperatorKind get() = 21

@ExperimentalForeignApi
val CXBinaryOperator_Assign: CXBinaryOperatorKind get() = 22

@ExperimentalForeignApi
val CXBinaryOperator_MulAssign: CXBinaryOperatorKind get() = 23

@ExperimentalForeignApi
val CXBinaryOperator_DivAssign: CXBinaryOperatorKind get() = 24

@ExperimentalForeignApi
val CXBinaryOperator_RemAssign: CXBinaryOperatorKind get() = 25

@ExperimentalForeignApi
val CXBinaryOperator_AddAssign: CXBinaryOperatorKind get() = 26

@ExperimentalForeignApi
val CXBinaryOperator_SubAssign: CXBinaryOperatorKind get() = 27

@ExperimentalForeignApi
val CXBinaryOperator_ShlAssign: CXBinaryOperatorKind get() = 28

@ExperimentalForeignApi
val CXBinaryOperator_ShrAssign: CXBinaryOperatorKind get() = 29

@ExperimentalForeignApi
val CXBinaryOperator_AndAssign: CXBinaryOperatorKind get() = 30

@ExperimentalForeignApi
val CXBinaryOperator_XorAssign: CXBinaryOperatorKind get() = 31

@ExperimentalForeignApi
val CXBinaryOperator_OrAssign: CXBinaryOperatorKind get() = 32

@ExperimentalForeignApi
val CXBinaryOperator_Comma: CXBinaryOperatorKind get() = 33

@ExperimentalForeignApi
val CXBinaryOperator_Last: CXBinaryOperatorKind get() = 33

@ExperimentalForeignApi
typealias CXBinaryOperatorKindVar = IntVarOf<CXBinaryOperatorKind>

@ExperimentalForeignApi
typealias CXBinaryOperatorKind = Int
private external fun kniBridge0(p0: NativePtr): NativePtr
private external fun kniBridge1(p0: NativePtr): Unit
private external fun kniBridge2(p0: NativePtr): Unit
private external fun kniBridge3(): Long
private external fun kniBridge4(p0: Int): NativePtr
private external fun kniBridge5(p0: NativePtr, p1: NativePtr, p2: NativePtr): Int
private external fun kniBridge6(p0: NativePtr, p1: NativePtr, p2: NativePtr): Int
private external fun kniBridge7(p0: NativePtr, p1: Int): Int
private external fun kniBridge8(p0: NativePtr, p1: Int, p2: NativePtr, p3: NativePtr): Int
private external fun kniBridge9(p0: NativePtr): Unit
private external fun kniBridge10(p0: NativePtr): Unit
private external fun kniBridge11(p0: Int): NativePtr
private external fun kniBridge12(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge13(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge14(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge15(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge16(p0: NativePtr, p1: Int, p2: NativePtr, p3: NativePtr): Int
private external fun kniBridge17(p0: NativePtr): Unit
private external fun kniBridge18(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge19(p0: NativePtr): Long
private external fun kniBridge20(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge21(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge22(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge23(p0: NativePtr): Unit
private external fun kniBridge24(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge25(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge26(p0: NativePtr): Int
private external fun kniBridge27(p0: NativePtr): Int
private external fun kniBridge28(p0: NativePtr): Unit
private external fun kniBridge29(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge30(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge31(p0: NativePtr): Int
private external fun kniBridge32(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: NativePtr, p4: NativePtr): Unit
private external fun kniBridge33(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: NativePtr): Unit
private external fun kniBridge34(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: NativePtr, p4: NativePtr): Unit
private external fun kniBridge35(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: NativePtr, p4: NativePtr): Unit
private external fun kniBridge36(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: NativePtr, p4: NativePtr): Unit
private external fun kniBridge37(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge38(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge39(p0: NativePtr): Unit
private external fun kniBridge40(p0: NativePtr): Int
private external fun kniBridge41(p0: NativePtr, p1: Int): NativePtr
private external fun kniBridge42(p0: NativePtr, p1: NativePtr, p2: NativePtr): NativePtr
private external fun kniBridge43(p0: NativePtr, p1: NativePtr, p2: NativePtr): NativePtr
private external fun kniBridge44(p0: NativePtr): Unit
private external fun kniBridge45(p0: NativePtr): NativePtr
private external fun kniBridge46(p0: NativePtr): Unit
private external fun kniBridge47(p0: NativePtr, p1: Int, p2: NativePtr): Unit
private external fun kniBridge48(): Int
private external fun kniBridge49(p0: NativePtr): Int
private external fun kniBridge50(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge51(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge52(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge53(p0: NativePtr): Int
private external fun kniBridge54(p0: Int, p1: NativePtr): Unit
private external fun kniBridge55(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge56(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge57(p0: NativePtr): Int
private external fun kniBridge58(p0: NativePtr, p1: Int, p2: NativePtr): Unit
private external fun kniBridge59(p0: NativePtr): Int
private external fun kniBridge60(p0: NativePtr, p1: Int, p2: NativePtr, p3: NativePtr): Unit
private external fun kniBridge61(p0: Int, p1: Int): NativePtr
private external fun kniBridge62(p0: NativePtr): Unit
private external fun kniBridge63(p0: NativePtr): NativePtr
private external fun kniBridge64(p0: NativePtr, p1: Int): Unit
private external fun kniBridge65(p0: NativePtr): Int
private external fun kniBridge66(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge67(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge68(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge69(p0: NativePtr, p1: NativePtr): NativePtr
private external fun kniBridge70(p0: NativePtr, p1: NativePtr): NativePtr
private external fun kniBridge71(p0: NativePtr, p1: NativePtr, p2: NativePtr): NativePtr
private external fun kniBridge72(p0: NativePtr, p1: NativePtr, p2: Int, p3: Int, p4: NativePtr): Unit
private external fun kniBridge73(p0: NativePtr, p1: NativePtr, p2: Int, p3: NativePtr): Unit
private external fun kniBridge74(p0: NativePtr, p1: NativePtr): NativePtr
private external fun kniBridge75(p0: NativePtr): NativePtr
private external fun kniBridge76(p0: NativePtr): Int
private external fun kniBridge77(p0: NativePtr, p1: Int): NativePtr
private external fun kniBridge78(p0: NativePtr): NativePtr
private external fun kniBridge79(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge80(p0: NativePtr, p1: NativePtr, p2: Int, p3: NativePtr, p4: Int, p5: NativePtr): NativePtr
private external fun kniBridge81(p0: NativePtr, p1: NativePtr, p2: Int, p3: NativePtr, p4: Int, p5: NativePtr): NativePtr
private external fun kniBridge82(p0: NativePtr, p1: NativePtr): NativePtr
private external fun kniBridge83(p0: NativePtr, p1: NativePtr): NativePtr
private external fun kniBridge84(p0: NativePtr, p1: NativePtr, p2: NativePtr): Int
private external fun kniBridge85(p0: NativePtr, p1: NativePtr, p2: NativePtr): Int
private external fun kniBridge86(): Int
private external fun kniBridge87(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: Int, p4: NativePtr, p5: Int, p6: Int): NativePtr
private external fun kniBridge88(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: Int, p4: NativePtr, p5: Int, p6: Int): NativePtr
private external fun kniBridge89(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: Int, p4: NativePtr, p5: Int, p6: Int, p7: NativePtr): Int
private external fun kniBridge90(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: Int, p4: NativePtr, p5: Int, p6: Int, p7: NativePtr): Int
private external fun kniBridge91(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: Int, p4: NativePtr, p5: Int, p6: Int, p7: NativePtr): Int
private external fun kniBridge92(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: Int, p4: NativePtr, p5: Int, p6: Int, p7: NativePtr): Int
private external fun kniBridge93(p0: NativePtr): Int
private external fun kniBridge94(p0: NativePtr, p1: NativePtr, p2: Int): Int
private external fun kniBridge95(p0: NativePtr, p1: NativePtr, p2: Int): Int
private external fun kniBridge96(p0: NativePtr): Int
private external fun kniBridge97(p0: NativePtr): Unit
private external fun kniBridge98(p0: NativePtr): Int
private external fun kniBridge99(p0: NativePtr, p1: Int, p2: NativePtr, p3: Int): Int
private external fun kniBridge100(p0: Int): NativePtr
private external fun kniBridge101(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge102(p0: NativePtr): Unit
private external fun kniBridge103(p0: NativePtr): NativePtr
private external fun kniBridge104(p0: NativePtr): Unit
private external fun kniBridge105(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge106(p0: NativePtr): Int
private external fun kniBridge107(p0: NativePtr): Unit
private external fun kniBridge108(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge109(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge110(p0: NativePtr): Int
private external fun kniBridge111(p0: NativePtr): Int
private external fun kniBridge112(p0: NativePtr): Int
private external fun kniBridge113(p0: Int): Int
private external fun kniBridge114(p0: NativePtr): Int
private external fun kniBridge115(p0: Int): Int
private external fun kniBridge116(p0: Int): Int
private external fun kniBridge117(p0: Int): Int
private external fun kniBridge118(p0: Int): Int
private external fun kniBridge119(p0: NativePtr): Int
private external fun kniBridge120(p0: Int): Int
private external fun kniBridge121(p0: Int): Int
private external fun kniBridge122(p0: Int): Int
private external fun kniBridge123(p0: Int): Int
private external fun kniBridge124(p0: NativePtr): Int
private external fun kniBridge125(p0: NativePtr): Int
private external fun kniBridge126(p0: NativePtr): Int
private external fun kniBridge127(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: NativePtr, p4: NativePtr, p5: NativePtr, p6: Int): Int
private external fun kniBridge128(p0: NativePtr): Unit
private external fun kniBridge129(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge130(p0: NativePtr): Int
private external fun kniBridge131(p0: NativePtr): Int
private external fun kniBridge132(p0: NativePtr): Int
private external fun kniBridge133(p0: NativePtr): Int
private external fun kniBridge134(p0: NativePtr): NativePtr
private external fun kniBridge135(): NativePtr
private external fun kniBridge136(p0: NativePtr): Unit
private external fun kniBridge137(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge138(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge139(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge140(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge141(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge142(p0: NativePtr): Unit
private external fun kniBridge143(p0: NativePtr): NativePtr
private external fun kniBridge144(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge145(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge146(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge147(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge148(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge149(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge150(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge151(p0: NativePtr): Long
private external fun kniBridge152(p0: NativePtr): Long
private external fun kniBridge153(p0: NativePtr): Int
private external fun kniBridge154(p0: NativePtr): Int
private external fun kniBridge155(p0: NativePtr): Int
private external fun kniBridge156(p0: NativePtr, p1: Int, p2: NativePtr): Unit
private external fun kniBridge157(p0: NativePtr): Int
private external fun kniBridge158(p0: NativePtr, p1: Int): Int
private external fun kniBridge159(p0: NativePtr, p1: Int, p2: NativePtr): Unit
private external fun kniBridge160(p0: NativePtr, p1: Int): Long
private external fun kniBridge161(p0: NativePtr, p1: Int): Long
private external fun kniBridge162(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge163(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge164(p0: NativePtr): Int
private external fun kniBridge165(p0: NativePtr): Int
private external fun kniBridge166(p0: NativePtr): Int
private external fun kniBridge167(p0: NativePtr): Int
private external fun kniBridge168(p0: NativePtr): Int
private external fun kniBridge169(p0: NativePtr): Int
private external fun kniBridge170(p0: NativePtr): Int
private external fun kniBridge171(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge172(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge173(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge174(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge175(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge176(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge177(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge178(p0: Int, p1: NativePtr): Unit
private external fun kniBridge179(p0: NativePtr): Int
private external fun kniBridge180(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge181(p0: NativePtr): Int
private external fun kniBridge182(p0: NativePtr): Int
private external fun kniBridge183(p0: NativePtr, p1: Int, p2: NativePtr): Unit
private external fun kniBridge184(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge185(p0: NativePtr): Int
private external fun kniBridge186(p0: NativePtr, p1: Int, p2: NativePtr): Unit
private external fun kniBridge187(p0: NativePtr): Int
private external fun kniBridge188(p0: NativePtr, p1: Int, p2: NativePtr): Unit
private external fun kniBridge189(p0: NativePtr): Int
private external fun kniBridge190(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge191(p0: NativePtr): Int
private external fun kniBridge192(p0: NativePtr): Int
private external fun kniBridge193(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge194(p0: NativePtr): Long
private external fun kniBridge195(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge196(p0: NativePtr): Long
private external fun kniBridge197(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge198(p0: NativePtr): Int
private external fun kniBridge199(p0: NativePtr): Int
private external fun kniBridge200(p0: NativePtr): Long
private external fun kniBridge201(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge202(p0: NativePtr): Long
private external fun kniBridge203(p0: NativePtr, p1: NativePtr): Long
private external fun kniBridge204(p0: NativePtr, p1: NativePtr): Long
private external fun kniBridge205(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge206(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge207(p0: NativePtr): Long
private external fun kniBridge208(p0: NativePtr): Int
private external fun kniBridge209(p0: NativePtr): Int
private external fun kniBridge210(p0: NativePtr): Int
private external fun kniBridge211(p0: NativePtr): Int
private external fun kniBridge212(p0: NativePtr, p1: Int, p2: NativePtr): Unit
private external fun kniBridge213(p0: NativePtr): Int
private external fun kniBridge214(p0: NativePtr): Int
private external fun kniBridge215(p0: NativePtr, p1: NativePtr): Long
private external fun kniBridge216(p0: NativePtr): Int
private external fun kniBridge217(p0: NativePtr): Int
private external fun kniBridge218(p0: Int, p1: NativePtr): Unit
private external fun kniBridge219(p0: NativePtr): Int
private external fun kniBridge220(p0: NativePtr): Int
private external fun kniBridge221(p0: NativePtr, p1: Int, p2: NativePtr): Unit
private external fun kniBridge222(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge223(p0: NativePtr, p1: NativePtr, p2: NativePtr): Int
private external fun kniBridge224(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge225(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge226(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge227(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge228(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge229(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge230(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge231(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge232(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge233(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge234(p0: NativePtr, p1: Int, p2: NativePtr, p3: NativePtr): Unit
private external fun kniBridge235(p0: NativePtr, p1: Int, p2: NativePtr, p3: NativePtr): Unit
private external fun kniBridge236(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge237(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge238(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge239(p0: NativePtr, p1: Int, p2: Int, p3: NativePtr): Unit
private external fun kniBridge240(p0: NativePtr, p1: Int): Int
private external fun kniBridge241(p0: NativePtr, p1: Int, p2: Int): Unit
private external fun kniBridge242(p0: NativePtr): NativePtr
private external fun kniBridge243(p0: NativePtr): Unit
private external fun kniBridge244(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge245(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge246(p0: NativePtr, p1: NativePtr, p2: Int, p3: NativePtr): Unit
private external fun kniBridge247(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge248(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge249(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge250(p0: NativePtr): Int
private external fun kniBridge251(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge252(p0: NativePtr): Int
private external fun kniBridge253(p0: NativePtr): Int
private external fun kniBridge254(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge255(p0: NativePtr, p1: Int): Int
private external fun kniBridge256(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge257(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge258(p0: NativePtr): Int
private external fun kniBridge259(p0: NativePtr): Int
private external fun kniBridge260(p0: NativePtr): Int
private external fun kniBridge261(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: NativePtr): Int
private external fun kniBridge262(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge263(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge264(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge265(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge266(p0: NativePtr): NativePtr
private external fun kniBridge267(p0: NativePtr): NativePtr
private external fun kniBridge268(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge269(p0: NativePtr): Int
private external fun kniBridge270(p0: NativePtr): Int
private external fun kniBridge271(p0: NativePtr): Int
private external fun kniBridge272(p0: NativePtr, p1: Int, p2: NativePtr, p3: NativePtr): Int
private external fun kniBridge273(p0: NativePtr, p1: Int, p2: NativePtr, p3: NativePtr): Int
private external fun kniBridge274(p0: NativePtr): Int
private external fun kniBridge275(p0: NativePtr, p1: Int, p2: NativePtr): Unit
private external fun kniBridge276(p0: NativePtr): Int
private external fun kniBridge277(p0: NativePtr): NativePtr
private external fun kniBridge278(p0: NativePtr, p1: NativePtr): NativePtr
private external fun kniBridge279(p0: NativePtr): NativePtr
private external fun kniBridge280(p0: NativePtr): NativePtr
private external fun kniBridge281(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge282(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge283(p0: NativePtr): Int
private external fun kniBridge284(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge285(p0: NativePtr, p1: NativePtr, p2: Int): NativePtr
private external fun kniBridge286(p0: NativePtr): Int
private external fun kniBridge287(p0: NativePtr): Int
private external fun kniBridge288(p0: NativePtr): Int
private external fun kniBridge289(p0: NativePtr): Int
private external fun kniBridge290(p0: NativePtr): Int
private external fun kniBridge291(p0: NativePtr): Int
private external fun kniBridge292(p0: NativePtr): Int
private external fun kniBridge293(p0: NativePtr): Int
private external fun kniBridge294(p0: NativePtr): Int
private external fun kniBridge295(p0: NativePtr): Int
private external fun kniBridge296(p0: NativePtr): Int
private external fun kniBridge297(p0: NativePtr): Int
private external fun kniBridge298(p0: NativePtr): Int
private external fun kniBridge299(p0: NativePtr): Int
private external fun kniBridge300(p0: NativePtr): Int
private external fun kniBridge301(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge302(p0: NativePtr, p1: Int, p2: Int, p3: NativePtr): Unit
private external fun kniBridge303(p0: NativePtr, p1: NativePtr): NativePtr
private external fun kniBridge304(p0: NativePtr): Int
private external fun kniBridge305(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge306(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge307(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge308(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: NativePtr): Unit
private external fun kniBridge309(p0: NativePtr, p1: NativePtr, p2: Int, p3: NativePtr): Unit
private external fun kniBridge310(p0: NativePtr, p1: NativePtr, p2: Int): Unit
private external fun kniBridge311(p0: Int, p1: NativePtr): Unit
private external fun kniBridge312(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: NativePtr, p4: NativePtr, p5: NativePtr, p6: NativePtr): Unit
private external fun kniBridge313(): Unit
private external fun kniBridge314(p0: NativePtr, p1: NativePtr, p2: Int): Unit
private external fun kniBridge315(p0: NativePtr, p1: Int): Int
private external fun kniBridge316(p0: NativePtr, p1: Int, p2: NativePtr): Unit
private external fun kniBridge317(p0: NativePtr, p1: Int): NativePtr
private external fun kniBridge318(p0: NativePtr): Int
private external fun kniBridge319(p0: NativePtr): Int
private external fun kniBridge320(p0: NativePtr): Int
private external fun kniBridge321(p0: NativePtr): Int
private external fun kniBridge322(p0: NativePtr, p1: Int, p2: NativePtr): Unit
private external fun kniBridge323(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge324(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge325(p0: NativePtr): NativePtr
private external fun kniBridge326(p0: NativePtr, p1: Int): Int
private external fun kniBridge327(p0: NativePtr, p1: Int, p2: Int, p3: NativePtr, p4: NativePtr): Unit
private external fun kniBridge328(): Int
private external fun kniBridge329(p0: NativePtr, p1: NativePtr, p2: Int, p3: Int, p4: NativePtr, p5: Int, p6: Int): NativePtr
private external fun kniBridge330(p0: NativePtr, p1: NativePtr, p2: Int, p3: Int, p4: NativePtr, p5: Int, p6: Int): NativePtr
private external fun kniBridge331(p0: NativePtr, p1: Int): Unit
private external fun kniBridge332(p0: NativePtr): Unit
private external fun kniBridge333(p0: NativePtr): Int
private external fun kniBridge334(p0: NativePtr, p1: Int): NativePtr
private external fun kniBridge335(p0: NativePtr): Long
private external fun kniBridge336(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge337(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge338(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge339(p0: NativePtr): Unit
private external fun kniBridge340(p0: Int): Unit
private external fun kniBridge341(p0: NativePtr, p1: NativePtr, p2: NativePtr): Unit
private external fun kniBridge342(p0: NativePtr): NativePtr
private external fun kniBridge343(p0: NativePtr): Int
private external fun kniBridge344(p0: NativePtr): Int
private external fun kniBridge345(p0: NativePtr): Long
private external fun kniBridge346(p0: NativePtr): Int
private external fun kniBridge347(p0: NativePtr): Long
private external fun kniBridge348(p0: NativePtr): Double
private external fun kniBridge349(p0: NativePtr): NativePtr
private external fun kniBridge350(p0: NativePtr): Unit
private external fun kniBridge351(p0: NativePtr, p1: NativePtr, p2: NativePtr): Int
private external fun kniBridge352(p0: NativePtr, p1: NativePtr, p2: NativePtr): Int
private external fun kniBridge353(p0: NativePtr, p1: NativePtr, p2: NativePtr): Int
private external fun kniBridge354(p0: NativePtr, p1: NativePtr, p2: NativePtr): Int
private external fun kniBridge355(p0: Int): Int
private external fun kniBridge356(p0: NativePtr): NativePtr
private external fun kniBridge357(p0: NativePtr): NativePtr
private external fun kniBridge358(p0: NativePtr): NativePtr
private external fun kniBridge359(p0: NativePtr): NativePtr
private external fun kniBridge360(p0: NativePtr): NativePtr
private external fun kniBridge361(p0: NativePtr): NativePtr
private external fun kniBridge362(p0: NativePtr): NativePtr
private external fun kniBridge363(p0: NativePtr): NativePtr
private external fun kniBridge364(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge365(p0: NativePtr): NativePtr
private external fun kniBridge366(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge367(p0: NativePtr): NativePtr
private external fun kniBridge368(p0: NativePtr): Unit
private external fun kniBridge369(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: Int, p4: Int, p5: NativePtr, p6: NativePtr, p7: Int, p8: NativePtr, p9: Int, p10: NativePtr, p11: Int): Int
private external fun kniBridge370(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: Int, p4: Int, p5: NativePtr, p6: NativePtr, p7: Int, p8: NativePtr, p9: Int, p10: NativePtr, p11: Int): Int
private external fun kniBridge371(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: Int, p4: Int, p5: NativePtr, p6: NativePtr, p7: Int, p8: NativePtr, p9: Int, p10: NativePtr, p11: Int): Int
private external fun kniBridge372(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: Int, p4: Int, p5: NativePtr, p6: NativePtr, p7: Int, p8: NativePtr, p9: Int, p10: NativePtr, p11: Int): Int
private external fun kniBridge373(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: Int, p4: Int, p5: NativePtr): Int
private external fun kniBridge374(p0: NativePtr, p1: NativePtr, p2: NativePtr, p3: NativePtr, p4: NativePtr, p5: NativePtr): Unit
private external fun kniBridge375(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge376(p0: NativePtr, p1: NativePtr, p2: NativePtr): Int
private external fun kniBridge377(p0: NativePtr, p1: NativePtr, p2: NativePtr): Int
private external fun kniBridge378(p0: NativePtr, p1: NativePtr, p2: NativePtr): Int
private external fun kniBridge379(p0: Int, p1: NativePtr): Unit
private external fun kniBridge380(p0: NativePtr): Int
private external fun kniBridge381(p0: Int, p1: NativePtr): Unit
private external fun kniBridge382(p0: NativePtr): Int
private external fun kniBridge383(p0: NativePtr): NativePtr
private external fun kniBridge384(p0: NativePtr): NativePtr
private external fun kniBridge385(p0: NativePtr, p1: Int): NativePtr
private external fun kniBridge386(p0: NativePtr): Int
private external fun kniBridge387(p0: NativePtr, p1: Int, p2: NativePtr, p3: NativePtr): Unit
private external fun kniBridge388(p0: NativePtr): Unit
private external fun kniBridge389(p0: NativePtr): NativePtr
private external fun kniBridge390(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge391(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge392(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge393(p0: NativePtr, p1: NativePtr): Int
private external fun kniBridge394(p0: NativePtr): Int
private external fun kniBridge395(p0: NativePtr): Int
private external fun kniBridge396(p0: NativePtr): Int
private external fun kniBridge397(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge398(p0: NativePtr): Unit
private external fun kniBridge399(p0: NativePtr, p1: NativePtr): Unit
private external fun kniBridge400(p0: NativePtr, p1: Byte, p2: NativePtr, p3: NativePtr): Int
private external fun kniBridge401(p0: NativePtr): Int
private val loadLibrary = loadKonanLibrary("clangstubs")
