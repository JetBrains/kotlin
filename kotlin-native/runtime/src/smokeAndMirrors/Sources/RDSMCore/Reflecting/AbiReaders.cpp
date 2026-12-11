#if defined(__LP64__)

#include "Reflecting/AbiReaders.h"
#include "Util/PointerAuth.h"

#include "swift/Runtime/HeapObject.h"

#include <atomic>
#include <cassert>

using namespace swift;

namespace {

const Metadata *asMetadata(const void *p) {
    return reinterpret_cast<const Metadata *>(p);
}

const char *resolveRelative(const int32_t *field) {
    int32_t offset = *field;
    if (offset == 0)
        return nullptr;
    return reinterpret_cast<const char *>(field) + offset;
}

/// Resolves a self-relative indirectable pointer at `field`, whose low bit selects one indirection through a cell.
/// The context descriptor a relative context reference names, raw. On arm64e an indirect cell is signed, and the
/// vendored pointer type authenticates it.
const void *contextReferent(const int32_t *field) {
    return reinterpret_cast<const RelativeContextPointer *>(field)->get();
}

} // namespace

namespace rdsm {

namespace swiftrt {
// swift/Runtime/Casting.h:243-245, declared here because the header pulls in stdlib-internal headers.
extern "C" const WitnessTable *swift_conformsToProtocol(const Metadata *type, const void *protocol);

/// MetadataLookup.cpp.
extern "C" SWIFT_CC(swift) const Metadata *swift_getTypeByMangledNameInContext(
    const char *typeNameStart,
    size_t typeNameLength,
    const void *context,
    const void *const *genericArgs
);
/// Runtime/Metadata.h:378-392. A request of 0 is blocking and complete, and the runtime may cache the result back
/// into the table.
struct AssociatedTypeResponse {
    const Metadata *value;
    size_t state; // MetadataState; 0 is Complete (MetadataValues.h:377-402)
};
extern "C" SWIFT_CC(swift) AssociatedTypeResponse swift_getAssociatedTypeWitness(
    size_t request,
    const WitnessTable *wtable,
    const Metadata *conformingType,
    const void *reqBase,
    const void *assocType
);
} // namespace swiftrt

namespace abi {

size_t symbolicMangledNameLength(const char *base) {
    if (!base)
        return 0;
    const char *end = base;
    while (*end != '\0') {
        if (*end >= '\x01' && *end <= '\x17')
            end += sizeof(uint32_t);
        else if (*end >= '\x18' && *end <= '\x1F')
            end += sizeof(void *);
        ++end;
    }
    return static_cast<size_t>(end - base);
}

namespace {

rdsm_mangled_name_t mangledNameAt(const char *base) {
    return {base, symbolicMangledNameLength(base)};
}

} // namespace


/// getKind() reports every Objective-C class as Class, and the Swift accessors assert on one that is not Swift
/// (Metadata.h:988-991), so the is-Swift bit is checked first.
static const ClassMetadata *asSwiftClassMetadata(const void *metadata) {
    auto *md = asMetadata(metadata);
    if (md->getKind() != MetadataKind::Class)
        return nullptr;
    auto *cls = reinterpret_cast<const ClassMetadata *>(md);
    return cls->isTypeMetadata() ? cls : nullptr;
}

const ClassDescriptor *classDescriptor(const void *metadata) {
    auto *cls = asSwiftClassMetadata(metadata);
    if (!cls)
        return nullptr;
    return cls->getDescription(); // null for artificial (KVO-style) subclasses
}

bool classIsSwift(const void *metadata) {
    return asSwiftClassMetadata(metadata) != nullptr;
}

const void *classSuperclass(const void *metadata) {
    auto *md = asMetadata(metadata);
    if (md->getKind() != MetadataKind::Class)
        return nullptr;
    // Superclass lives in the shared objc_class prefix, so the walk can continue into Objective-C classes.
    auto *cls = reinterpret_cast<const ClassMetadata *>(md);
    return cls->Superclass;
}

size_t classInstanceSize(const void *metadata) {
    auto *cls = asSwiftClassMetadata(metadata);
    return cls ? static_cast<size_t>(cls->getInstanceSize()) : 0;
}

size_t classInstanceAlignMask(const void *metadata) {
    auto *cls = asSwiftClassMetadata(metadata);
    return cls ? static_cast<size_t>(cls->getInstanceAlignMask()) : 0;
}

ClassFlagsInfo classFlags(const ClassDescriptor *desc) {
    ClassFlagsInfo info{};
    if (!desc)
        return info;
    info.hasResilientSuperclass = desc->hasResilientSuperclass();
    info.hasVTable = desc->hasVTable();
    info.hasOverrideTable = desc->hasOverrideTable();
    info.areImmediateMembersNegative = desc->areImmediateMembersNegative();
    info.metadataInitializationKind = desc->getMetadataInitialization();
    info.hasDefaultOverrideTable = desc->hasDefaultOverrideTable();
    info.isActor = desc->isActor();
    info.isDefaultActor = desc->isDefaultActor();
    info.resilientSuperclassReferenceKind = static_cast<uint8_t>(desc->getResilientSuperclassReferenceKind());
    info.hasObjCResilientClassStub = desc->hasObjCResilientClassStub();
    info.isGeneric = desc->isGeneric();
    return info;
}

bool classImmediateMembersOffsetInWords(const ClassDescriptor *desc, int32_t& out) {
    if (!desc)
        return false;
    if (!desc->hasResilientSuperclass()) {
        // Descriptor arithmetic (Metadata.h:4599-4606); the header trap is only in the resilient arm.
        out = desc->getNonResilientImmediateMembersOffset();
        return true;
    }
    // getMetadataBounds' resilient arm cannot be instantiated here, so read the bounds cache
    // (Metadata.h:4148-4199) directly. The runtime fills it before the first metadata exists.
    auto *bounds = desc->ResilientMetadataBounds.get();
    if (!bounds)
        return false;
    auto offset = bounds->ImmediateMembersOffset.load(std::memory_order_relaxed);
    if (offset == 0)
        return false;
    out = static_cast<int32_t>(offset / static_cast<intptr_t>(sizeof(void *)));
    return true;
}

MangledNameInfo classSuperclassTypeName(const ClassDescriptor *desc) {
    MangledNameInfo info{};
    // A non-nullable relative pointer returns `this + 0` for a zero offset, so test the offset.
    if (!desc || desc->SuperclassType.isNull())
        return info;
    info.name = desc->SuperclassType.get();
    info.length = symbolicMangledNameLength(info.name);
    return info;
}

uint32_t classNumImmediateMembers(const ClassDescriptor *desc) {
    return desc ? desc->NumImmediateMembers : 0;
}

SingletonInitInfo classSingletonInit(const ClassDescriptor *desc) {
    SingletonInitInfo info{};
    if (!desc || !desc->hasSingletonMetadataInitialization())
        return info;
    auto& si = desc->getSingletonMetadataInitialization();
    info.present = true;
    info.completionFunction = reinterpret_cast<const void *>(si.CompletionFunction.get());
    info.initializationCache = si.InitializationCache.get();
    // The union's other arm is valid only without a resilient superclass (Metadata.h:3943-3955).
    if (desc->hasResilientSuperclass())
        info.resilientPattern = si.ResilientPattern.get();
    return info;
}


uint32_t classNumVTableEntries(const ClassDescriptor *desc) {
    if (!desc || !desc->hasVTable())
        return 0;
    return desc->getVTableDescriptor()->VTableSize;
}

uint32_t classVTableOffsetInWords(const ClassDescriptor *desc) {
    if (!desc || !desc->hasVTable())
        return 0;
    // Not getVTableOffset(desc), which fails to compile under a resilient superclass. VTableOffset is the first
    // uint32 of VTableDescriptorHeader (Metadata.h:608-619).
    auto *header = desc->getVTableDescriptor();
    uint32_t storedOffset = *reinterpret_cast<const uint32_t *>(header);

    if (!desc->hasResilientSuperclass())
        return storedOffset;

    // Under a resilient superclass the stored offset is relative to the immediate members. While their offset is
    // unknown, return 0.
    int32_t immediateMembers = 0;
    if (!classImmediateMembersOffsetInWords(desc, immediateMembers))
        return 0;
    return static_cast<uint32_t>(immediateMembers + static_cast<int32_t>(storedOffset));
}

MethodInfo classVTableMethod(const ClassDescriptor *desc, uint32_t index) {
    MethodInfo info{};
    if (!desc || !desc->hasVTable())
        return info;
    auto methods = desc->getMethodDescriptors();
    if (index >= methods.size())
        return info;
    const MethodDescriptor& m = methods[index];
    info.present = true;
    info.kind = static_cast<uint32_t>(m.Flags.getKind());
    info.isInstance = m.Flags.isInstance();
    info.isDynamic = m.Flags.isDynamic();
    info.isAsync = m.Flags.isAsync();
    info.isCalleeAllocatedCoroutine = m.Flags.isCalleeAllocatedCoroutine();
    info.extraDiscriminator = m.Flags.getExtraDiscriminator();
    // getImpl picks the union arm for async and coroutine entries (Metadata.h:592-600).
    info.impl = codeOrDataOut(m.getImpl(), m.Flags.isData());
    info.descriptor = &m;
    return info;
}

const void *classVTableSlot(const void *metadata, uint32_t index) {
    auto *cls = asSwiftClassMetadata(metadata);
    if (!cls)
        return nullptr;
    auto *desc = cls->getDescription();
    if (!desc || !desc->hasVTable())
        return nullptr;
    if (index >= desc->getVTableDescriptor()->VTableSize)
        return nullptr;
    // 0 means unknown; word 0 is the isa, never a vtable entry.
    uint32_t offset = classVTableOffsetInWords(desc);
    if (offset == 0)
        return nullptr;
    auto *words = reinterpret_cast<const void *const *>(cls);
    MethodDescriptorFlags flags = desc->getMethodDescriptors()[index].Flags;
    return readAddressSignedSlot(&words[offset + index], flags.getExtraDiscriminator(), !flags.isData());
}

OverrideTargetInfo overrideTarget(const ClassDescriptor *desc, const void *methodDescriptor) {
    OverrideTargetInfo info;
    if (!desc || !methodDescriptor || !desc->hasVTable())
        return info;
    auto methods = desc->getMethodDescriptors();
    const MethodDescriptor *first = methods.data();
    if (!first || methods.empty())
        return info;

    // The runtime checks only the bounds (Metadata.cpp), so a pointer into the middle of a record would yield
    // a wrong slot.
    auto *bytes = reinterpret_cast<const char *>(methodDescriptor);
    auto *base = reinterpret_cast<const char *>(first);
    if (bytes < base || bytes >= base + methods.size() * sizeof(MethodDescriptor))
        return info;
    size_t byteOffset = static_cast<size_t>(bytes - base);
    if (byteOffset % sizeof(MethodDescriptor) != 0)
        return info;

    const MethodDescriptor& m = *reinterpret_cast<const MethodDescriptor *>(methodDescriptor);
    info.present = true;
    info.kind = static_cast<uint32_t>(m.Flags.getKind());
    info.isInstance = m.Flags.isInstance();
    info.isAsync = m.Flags.isAsync();
    info.implIsData = m.Flags.isData();
    info.extraDiscriminator = m.Flags.getExtraDiscriminator();
    info.index = static_cast<uint32_t>(byteOffset / sizeof(MethodDescriptor));
    return info;
}


uint32_t classNumOverrides(const ClassDescriptor *desc) {
    if (!desc || !desc->hasOverrideTable())
        return 0;
    return desc->getOverrideTable()->NumEntries;
}

OverrideInfo classOverride(const ClassDescriptor *desc, uint32_t index) {
    OverrideInfo info{};
    if (!desc || !desc->hasOverrideTable())
        return info;
    auto entries = desc->getMethodOverrideDescriptors();
    if (index >= entries.size())
        return info;
    const auto& entry = entries[index];
    info.present = true;
    info.classDescriptor = entry.Class.get();
    const MethodDescriptor *method = entry.Method.get();
    info.methodDescriptor = method;
    // getImpl selects the union arm by the base method's flags and asserts it exists (Metadata.h:724-734).
    if (method)
        info.impl = codeOrDataOut(entry.getImpl(), method->Flags.isData());
    return info;
}

uint32_t classNumDefaultOverrides(const ClassDescriptor *desc) {
    if (!desc || !desc->hasDefaultOverrideTable())
        return 0;
    return desc->getDefaultOverrideTable()->NumEntries;
}

DefaultOverrideInfo classDefaultOverride(const ClassDescriptor *desc, uint32_t index) {
    DefaultOverrideInfo info{};
    if (!desc || !desc->hasDefaultOverrideTable())
        return info;
    auto entries = desc->getDefaultOverrideDescriptors();
    if (index >= entries.size())
        return info;
    const auto& entry = entries[index];
    info.present = true;
    const MethodDescriptor *replacement = entry.Replacement.get();
    info.replacementMethodDescriptor = replacement;
    info.originalMethodDescriptor = entry.Original.get();
    // getImpl selects the union arm by the replacement's flags.
    if (replacement)
        info.impl = codeOrDataOut(entry.getImpl(), replacement->Flags.isData());
    return info;
}


namespace {

const FunctionTypeMetadata *asFunctionTypeMetadata(const void *metadata) {
    if (!metadata)
        return nullptr;
    auto *md = asMetadata(metadata);
    if (md->getKind() != MetadataKind::Function)
        return nullptr;
    return reinterpret_cast<const FunctionTypeMetadata *>(md);
}

} // namespace

FunctionTypeInfo functionTypeInfo(const void *metadata) {
    FunctionTypeInfo info{};
    auto *fn = asFunctionTypeMetadata(metadata);
    if (!fn)
        return info;
    info.present = true;
    info.convention = static_cast<uint8_t>(fn->getConvention());
    info.numParameters = static_cast<uint32_t>(fn->getNumParameters());
    info.isThrowing = fn->isThrowing();
    info.isAsync = fn->isAsync();
    info.isSendable = fn->isSendable();
    info.isEscaping = fn->isEscaping();
    info.resultType = fn->ResultType;
    // Each trailer accessor returns its absent value when the flags say so (Metadata.h:1531-1539).
    info.differentiabilityKind = static_cast<uint8_t>(fn->getDifferentiabilityKind().getIntValue());
    info.globalActor = fn->getGlobalActor();
    info.thrownError = fn->getThrownError();
    auto extended = fn->getExtendedFlags();
    info.isIsolatedAny = extended.isIsolatedAny();
    info.isNonIsolatedCaller = extended.isNonIsolatedCaller();
    info.hasSendingResult = extended.hasSendingResult();
    return info;
}

FunctionParameterInfo functionParameter(const void *metadata, uint32_t index) {
    FunctionParameterInfo info{};
    auto *fn = asFunctionTypeMetadata(metadata);
    if (!fn || index >= fn->getNumParameters())
        return info;
    info.present = true;
    info.type = fn->getParameter(index);
    // getParameterFlags returns defaults without a flags array (Metadata.h:1609-1612).
    auto flags = fn->getParameterFlags(index);
    info.ownership = static_cast<uint8_t>(flags.getOwnership());
    info.isVariadic = flags.isVariadic();
    info.isAutoClosure = flags.isAutoClosure();
    info.isIsolated = flags.isIsolated();
    info.isNoDerivative = flags.isNoDerivative();
    info.isSending = flags.isSending();
    return info;
}


const StructDescriptor *structDescriptor(const void *metadata) {
    auto *md = asMetadata(metadata);
    if (md->getKind() != MetadataKind::Struct)
        return nullptr;
    auto *st = reinterpret_cast<const StructMetadata *>(md);
    return st->getDescription();
}


namespace {

// Mirrors of swift/RemoteInspection/Records.h:82-200.
struct RawFieldRecord {
    uint32_t flags;
    int32_t mangledTypeName; // RD, nullable
    int32_t fieldName;       // RD
};
struct RawFieldDescriptor {
    int32_t mangledTypeName;
    int32_t superclass;
    uint16_t kind;
    uint16_t fieldRecordSize;
    uint32_t numFields;
};

constexpr uint32_t kFieldRecordIsIndirectCase = 0x1;
constexpr uint32_t kFieldRecordIsVar = 0x2;

/// The field descriptor of a type context descriptor, or null. Fields is at offset 16 (Metadata.h:4014-4022).
const RawFieldDescriptor *fieldDescriptorOf(const void *typeDescriptor) {
    if (!typeDescriptor)
        return nullptr;
    auto *fieldsSlot = reinterpret_cast<const int32_t *>(reinterpret_cast<const char *>(typeDescriptor) + 16);
    return reinterpret_cast<const RawFieldDescriptor *>(resolveRelative(fieldsSlot));
}

/// The metadata word index of a class's field-offset vector (Metadata.h:4489-4497).
///
/// getFieldOffsetVectorOffset has the resilient-arm header trap. The stored offset, at byte 40 of the descriptor, is
/// relative to the immediate members under a resilient superclass, which every fabricated class has.
constexpr size_t kClassDescFieldOffsetVectorOffset = 40; // u32

bool classFieldOffsetVectorWordIndexImpl(const ClassDescriptor *desc, uint32_t& out) {
    if (!desc)
        return false;
    auto *bytes = reinterpret_cast<const char *>(desc);
    uint32_t storedOffset = *reinterpret_cast<const uint32_t *>(bytes + kClassDescFieldOffsetVectorOffset);
    uint32_t resolved = storedOffset;

    if (desc->hasResilientSuperclass()) {
        int32_t immediateMembers = 0;
        if (!classImmediateMembersOffsetInWords(desc, immediateMembers))
            return false; // bounds not cached yet: no metadata was ever allocated
        resolved = static_cast<uint32_t>(immediateMembers + static_cast<int32_t>(storedOffset));
    }

    // Test the resolved index, as getFieldOffsets does (Metadata.h:1096-1104): the stored offset is 0 when the
    // field offsets are the first immediate members.
    if (resolved == 0)
        return false;
    out = resolved;
    return true;
}

/// The runtime does not update the Swift field-offset vector of an Objective-C-rooted class with a resilient base;
/// Mirror reads ivar_getOffset instead (ReflectionMirror.cpp).
bool classUsesNativeSwiftRefcounting(const void *metadata) {
    auto *cls = reinterpret_cast<const ClassMetadata *>(metadata);
    return (cls->getFlags() & ClassFlags::UsesSwiftRefcounting);
}

const RawFieldRecord *fieldRecordAt(const RawFieldDescriptor *desc, uint32_t index) {
    if (!desc || index >= desc->numFields)
        return nullptr;
    // Records may grow, so step by the descriptor's own record size.
    auto *bytes = reinterpret_cast<const char *>(desc) + sizeof(RawFieldDescriptor) +
        static_cast<size_t>(index) * desc->fieldRecordSize;
    return reinterpret_cast<const RawFieldRecord *>(bytes);
}

/// Metadata::getGenericArgs (Metadata.h:454-466) by hand, avoiding the resilient-arm header trap. Structs and enums
/// keep the area at a fixed word (Metadata.h:1420-1422, :1506-1508), classes at the immediate members.
const void *const *genericArgumentsOf(const void *metadata) {
    auto *words = reinterpret_cast<const void *const *>(metadata);
    if (auto *desc = structDescriptor(metadata)) {
        if (!desc->isGeneric())
            return nullptr;
        return words + StructMetadata::getGenericArgumentOffset();
    }
    if (auto *desc = enumDescriptor(metadata)) {
        if (!desc->isGeneric())
            return nullptr;
        return words + EnumMetadata::getGenericArgumentOffset();
    }
    if (auto *desc = classDescriptor(metadata)) {
        int32_t immediateMembers = 0;
        if (!desc->isGeneric() || !classImmediateMembersOffsetInWords(desc, immediateMembers))
            return nullptr;
        return words + immediateMembers;
    }
    return nullptr;
}

} // namespace

bool classFieldOffsetVectorIndex(const ClassDescriptor *desc, uint32_t& out) {
    return classFieldOffsetVectorWordIndexImpl(desc, out);
}

uint32_t typeNumFields(const void *metadata) {
    if (auto *desc = structDescriptor(metadata))
        return desc->NumFields;
    if (auto *desc = classDescriptor(metadata))
        return desc->NumFields;
    return 0;
}

FieldInfo typeField(const void *metadata, uint32_t index) {
    FieldInfo info{};
    const void *typeDescriptor = nullptr;

    if (auto *desc = structDescriptor(metadata)) {
        if (index >= desc->NumFields)
            return info;
        auto *st = reinterpret_cast<const StructMetadata *>(metadata);
        const uint32_t *offsets = st->getFieldOffsets();
        if (!offsets)
            return info;
        info.offset = offsets[index];
        info.hasOffset = true;
        typeDescriptor = desc;
    } else if (auto *desc = classDescriptor(metadata)) {
        if (index >= desc->NumFields)
            return info;
        if (classUsesNativeSwiftRefcounting(metadata)) {
            uint32_t vectorWordIndex = 0;
            if (!classFieldOffsetVectorWordIndexImpl(desc, vectorWordIndex))
                return info;
            // A class's field offsets are pointer-sized, a struct's 32-bit (Metadata.h:1095-1102 versus
            // :1369-1376).
            auto *words = reinterpret_cast<const uintptr_t *const *>(metadata);
            auto *offsets = reinterpret_cast<const uintptr_t *>(words + vectorWordIndex);
            info.offset = offsets[index];
            info.hasOffset = true;
        }
        // With Objective-C heritage the offset stays unread, but the record is still described.
        typeDescriptor = desc;
    } else {
        return info;
    }

    info.present = true;

    const RawFieldRecord *record = fieldRecordAt(fieldDescriptorOf(typeDescriptor), index);
    if (!record)
        return info; // offset only: the type has no reflection metadata

    info.hasReflectionMetadata = true;
    info.name = resolveRelative(&record->fieldName);
    info.isVar = (record->flags & kFieldRecordIsVar) != 0;

    if (const char *mangled = resolveRelative(&record->mangledTypeName)) {
        size_t length = symbolicMangledNameLength(mangled);
        if (length > 0) {
            info.typeName = mangled;
            info.typeNameLength = length;
            // Resolved in the owning type's context with its generic arguments, so symbolic references
            // resolve and `T` in `Box<Int>` resolves to Int.
            info.type = swiftrt::swift_getTypeByMangledNameInContext(
                mangled,
                length,
                reinterpret_cast<const void *>(typeDescriptor),
                genericArgumentsOf(metadata)
            );
            // Reference storage is the mangling's last two bytes, which the resolver drops.
            if (length >= 2 && mangled[length - 2] == 'X') {
                switch (mangled[length - 1]) {
                case 'w': info.referenceStorage = 1; break;
                case 'o': info.referenceStorage = 2; break;
                case 'u': info.referenceStorage = 3; break;
                default: break;
                }
            }
        }
    }
    return info;
}

ContextInfo contextDescribe(const void *descriptor) {
    ContextInfo info;
    if (!descriptor)
        return info;
    auto *base = reinterpret_cast<const char *>(descriptor);
    // Flags at +0, Parent (indirectable) at +4, and Name at +8 for modules, protocols, and types.
    uint32_t flags = *reinterpret_cast<const uint32_t *>(base);
    auto kind = static_cast<ContextDescriptorKind>(flags & 0x1F);

    switch (kind) {
    case ContextDescriptorKind::Module: info.kind = 'M'; break;
    case ContextDescriptorKind::Protocol: info.kind = 'P'; break;
    case ContextDescriptorKind::Class: info.kind = 'C'; break;
    case ContextDescriptorKind::Struct: info.kind = 'V'; break;
    case ContextDescriptorKind::Enum: info.kind = 'O'; break;
    default: return info; // extension/anonymous/opaque: no composable identity
    }

    info.name = resolveRelative(reinterpret_cast<const int32_t *>(base + 8));

    info.parent = contextReferent(reinterpret_cast<const int32_t *>(base + 4));
    return info;
}

ValueWitnessInfo valueWitnesses(const void *metadata) {
    ValueWitnessInfo info{};
    auto *md = asMetadata(metadata);
    auto *vwt = md->getValueWitnesses();
    info.size = static_cast<size_t>(vwt->getSize());
    info.stride = static_cast<size_t>(vwt->getStride());
    info.alignment = static_cast<size_t>(vwt->getAlignment());
    info.isPOD = vwt->isPOD();
    info.isBitwiseTakable = vwt->isBitwiseTakable();
    info.isInline = vwt->isValueInline();
    return info;
}


const EnumDescriptor *enumDescriptor(const void *metadata) {
    auto *md = asMetadata(metadata);
    auto kind = md->getKind();
    if (kind != MetadataKind::Enum && kind != MetadataKind::Optional)
        return nullptr;
    auto *en = reinterpret_cast<const EnumMetadata *>(md);
    return en->getDescription();
}

const void *conformingTypeDescriptor(const void *metadata) {
    switch (asMetadata(metadata)->getKind()) {
    case MetadataKind::Class: return classDescriptor(metadata);
    case MetadataKind::Struct: return structDescriptor(metadata);
    case MetadataKind::Enum:
    case MetadataKind::Optional: return enumDescriptor(metadata);
    default: return nullptr;
    }
}

uint32_t enumNumPayloadCases(const EnumDescriptor *desc) {
    return desc ? desc->getNumPayloadCases() : 0;
}

uint32_t enumNumEmptyCases(const EnumDescriptor *desc) {
    return desc ? desc->getNumEmptyCases() : 0;
}

uint32_t enumNumCases(const void *metadata) {
    auto *desc = enumDescriptor(metadata);
    return desc ? desc->getNumCases() : 0;
}

EnumCaseInfo enumCase(const void *metadata, uint32_t index) {
    EnumCaseInfo info{};
    auto *desc = enumDescriptor(metadata);
    if (!desc || index >= desc->getNumCases())
        return info;
    info.present = true;

    // An enum's field descriptor lists its cases in tag order.
    const RawFieldRecord *record = fieldRecordAt(fieldDescriptorOf(desc), index);
    if (!record)
        return info; // count only: the enum has no reflection metadata

    info.hasReflectionMetadata = true;
    info.name = resolveRelative(&record->fieldName);
    info.isIndirect = (record->flags & kFieldRecordIsIndirectCase) != 0;
    if (const char *mangled = resolveRelative(&record->mangledTypeName)) {
        size_t length = symbolicMangledNameLength(mangled);
        if (length > 0) {
            info.payloadTypeName = {mangled, length};
            info.payloadType = swiftrt::swift_getTypeByMangledNameInContext(
                mangled,
                length,
                reinterpret_cast<const void *>(desc),
                genericArgumentsOf(metadata)
            );
        }
    }
    return info;
}

bool enumPayloadSize(const void *metadata, size_t& out) {
    auto *desc = enumDescriptor(metadata);
    if (!desc || !desc->hasPayloadSizeOffset())
        return false;
    out = static_cast<size_t>(reinterpret_cast<const EnumMetadata *>(metadata)->getPayloadSize());
    return true;
}

bool enumTag(const void *metadata, const void *value, uint32_t& out) {
    if (!enumDescriptor(metadata) || !value)
        return false;
    auto *vwt = asMetadata(metadata)->getValueWitnesses();
    // An enum with no cases has plain value witnesses (ValueWitnessTable.h:231-266).
    if (!vwt->flags.hasEnumWitnesses())
        return false;
    out = vwt->_asEVWT()->getEnumTag(reinterpret_cast<const OpaqueValue *>(value), asMetadata(metadata));
    return true;
}

bool enumProject(const void *metadata, void *value) {
    if (!enumDescriptor(metadata) || !value)
        return false;
    auto *vwt = asMetadata(metadata)->getValueWitnesses();
    if (!vwt->flags.hasEnumWitnesses())
        return false;
    vwt->_asEVWT()->destructiveProjectEnumData(reinterpret_cast<OpaqueValue *>(value), asMetadata(metadata));
    return true;
}

bool enumInject(const void *metadata, void *value, uint32_t tag) {
    auto *desc = enumDescriptor(metadata);
    if (!desc || !value)
        return false;
    if (tag >= enumNumPayloadCases(desc) + enumNumEmptyCases(desc))
        return false;
    auto *vwt = asMetadata(metadata)->getValueWitnesses();
    if (!vwt->flags.hasEnumWitnesses())
        return false;
    vwt->_asEVWT()->destructiveInjectEnumTag(reinterpret_cast<OpaqueValue *>(value), tag, asMetadata(metadata));
    return true;
}

void *boxProject(void *box) {
    if (!box)
        return nullptr;
    return swift_projectBox(reinterpret_cast<HeapObject *>(box));
}

void boxRelease(void *box) {
    if (box)
        swift_release(reinterpret_cast<HeapObject *>(box));
}

void boxDealloc(void *box) {
    if (box)
        swift_deallocBox(reinterpret_cast<HeapObject *>(box));
}

bool boxAlloc(const void *payloadMetadata, void **outBox, void **outPayload) {
    if (!payloadMetadata || !outBox || !outPayload)
        return false;
    BoxPair box = swift_allocBox(asMetadata(payloadMetadata));
    *outBox = box.object;
    *outPayload = box.buffer;
    return true;
}


const ProtocolDescriptor *protocolFromExistential(const void *metadata) {
    auto *md = asMetadata(metadata);
    if (md->getKind() != MetadataKind::Existential)
        return nullptr;
    auto *ex = reinterpret_cast<const ExistentialTypeMetadata *>(md);
    auto protocols = ex->getProtocols();
    // A composition has no single descriptor, and the first one would test less than was asked. A class constraint
    // is not in the protocol list, so `any A & AnyObject` still resolves to A.
    if (protocols.size() != 1)
        return nullptr;
    auto ref = protocols[0];
    if (ref.isObjC())
        return nullptr; // no Swift protocol descriptor for an @objc protocol
    return ref.getSwiftProtocol();
}

uint32_t protocolNumRequirements(const ProtocolDescriptor *proto) {
    return proto ? proto->NumRequirements : 0;
}

uint32_t protocolNumRequirementsInSignature(const ProtocolDescriptor *proto) {
    return proto ? proto->NumRequirementsInSignature : 0;
}

RequirementInfo protocolRequirement(const ProtocolDescriptor *proto, uint32_t index) {
    RequirementInfo info;
    if (!proto || index >= proto->NumRequirements)
        return info;
    auto& r = proto->getRequirements()[index];
    info.kind = static_cast<uint32_t>(r.Flags.getKind());
    info.isInstance = r.Flags.isInstance();
    info.isCalleeAllocatedCoroutine = r.Flags.isCalleeAllocatedCoroutine();
    info.extraDiscriminator = r.Flags.getExtraDiscriminator();
    info.hasDefaultImplementation = r.getDefaultImplementation() != nullptr;
    return info;
}

const void *protocolRequirementDefaultImplementation(const ProtocolDescriptor *proto, uint32_t index) {
    if (!proto || index >= proto->NumRequirements)
        return nullptr;
    const ProtocolRequirement& requirement = proto->getRequirements()[index];
    return codeOrDataOut(requirement.getDefaultImplementation(), witnessSlotTakesDataKey(requirement.Flags));
}

ProtocolFlagsInfo protocolFlags(const ProtocolDescriptor *proto) {
    ProtocolFlagsInfo info{};
    if (!proto)
        return info;
    auto flags = proto->getProtocolContextDescriptorFlags();
    info.isClassConstrained = flags.getClassConstraint() == ProtocolClassConstraint::Class;
    info.isResilient = flags.isResilient();
    info.specialProtocol = static_cast<uint8_t>(flags.getSpecialProtocol());
    return info;
}

const char *protocolAssociatedTypeNames(const ProtocolDescriptor *proto) {
    return proto ? proto->AssociatedTypeNames.get() : nullptr; // nullable RD: null when none
}


const WitnessTable *conformanceLookup(const void *typeMetadata, const ProtocolDescriptor *proto) {
    if (!proto)
        return nullptr;
    return swiftrt::swift_conformsToProtocol(asMetadata(typeMetadata), proto);
}

const void *conformanceDescriptorOf(const WitnessTable *wt) {
    return wt ? wt->getDescription() : nullptr;
}

const Metadata *conformanceAssociatedType(
    const WitnessTable *table,
    const void *conformingType,
    const ProtocolDescriptor *proto,
    uint32_t index
) {
    if (!table || !conformingType || !proto || index >= proto->NumRequirements)
        return nullptr;
    auto& requirement = proto->getRequirements()[index];
    if (requirement.Flags.getKind() != ProtocolRequirementFlags::Kind::AssociatedTypeAccessFunction)
        return nullptr;
    // The requirement base is the array minus WitnessTableFirstRequirementOffset (Metadata.h:3383-3387).
    constexpr size_t blockingCompleteRequest = 0;
    auto response = swiftrt::swift_getAssociatedTypeWitness(
        blockingCompleteRequest,
        table,
        asMetadata(conformingType),
        proto->getRequirementBaseDescriptor(),
        &requirement
    );
    return response.state == 0 ? response.value : nullptr;
}

ConformanceInfo conformanceInfo(const void *conformanceDescriptor) {
    ConformanceInfo info{};
    if (!conformanceDescriptor)
        return info;
    auto *desc = reinterpret_cast<const ProtocolConformanceDescriptor *>(conformanceDescriptor);
    info.present = true;
    info.protocol = desc->getProtocol();
    info.typeReferenceKind = static_cast<rdsm_type_reference_kind_t>(desc->getTypeKind());
    // getRetroactiveContext returns the wrong type as vendored (Metadata.h:2906-2911), so read Flags at byte 12
    // (Metadata.h:2853-2863).
    uint32_t rawFlags = *reinterpret_cast<const uint32_t *>(reinterpret_cast<const char *>(desc) + 12);
    info.isRetroactive = ConformanceFlags(rawFlags).isRetroactive();
    // hasResilientWitnesses means a non-empty witness array, so a resilient conformance with no witnesses reads
    // false.
    info.numConditionalRequirements = static_cast<uint32_t>(desc->getConditionalRequirements().size());
    info.hasResilientWitnesses = !desc->getResilientWitnesses().empty();
    info.hasGenericWitnessTable = desc->getGenericWitnessTable() != nullptr;

    // The Objective-C class kinds have no descriptor, and each accessor asserts its kind
    // (MetadataValues.h:489-515).
    switch (desc->getTypeKind()) {
    case TypeReferenceKind::DirectTypeDescriptor:
    case TypeReferenceKind::IndirectTypeDescriptor: info.typeDescriptor = desc->getTypeDescriptor(); break;
    case TypeReferenceKind::DirectObjCClassName: info.objcClassName = desc->getDirectObjCClassName(); break;
    case TypeReferenceKind::IndirectObjCClass:
        if (auto *cell = desc->getIndirectObjCClass())
            info.indirectObjCClass = *cell;
        break;
    }
    // The retroactive context is the first trailing object, an indirectable pointer at byte 16
    // (Metadata.h:2819-2828).
    if (info.isRetroactive)
        info.retroactiveContext =
            contextReferent(reinterpret_cast<const int32_t *>(reinterpret_cast<const char *>(desc) + 16));
    info.witnessTablePattern = desc->getWitnessTablePattern();
    info.numResilientWitnesses = static_cast<uint32_t>(desc->getResilientWitnesses().size());
    info.numConditionalPackShapeDescriptors = ConformanceFlags(rawFlags).getNumConditionalPackShapeDescriptors();
    info.isSynthesizedNonUnique = desc->isSynthesizedNonUnique();
    info.hasGlobalActorIsolation = desc->hasGlobalActorIsolation();
    if (const GenericWitnessTable *table = desc->getGenericWitnessTable())
        info.witnessTablePrivateSize = table->getWitnessTablePrivateSizeInWords();
    return info;
}

bool conformanceNeedsInstantiation(const void *conformanceDescriptor) {
    auto *desc = reinterpret_cast<const ProtocolConformanceDescriptor *>(conformanceDescriptor);
    const GenericWitnessTable *table = desc->getGenericWitnessTable();
    if (!table)
        return false;
    const ProtocolDescriptor *proto = desc->getProtocol();
    return table->requiresInstantiation() || !desc->getResilientWitnesses().empty() || !proto ||
        table->WitnessTableSizeInWords != proto->NumRequirements + WitnessTableFirstRequirementOffset ||
        !table->Instantiator.isNull() || table->getWitnessTablePrivateSizeInWords() > 0;
}

ResilientWitnessInfo conformanceResilientWitness(const void *conformanceDescriptor, uint32_t index) {
    ResilientWitnessInfo info{};
    info.requirementIndex = -1;
    if (!conformanceDescriptor)
        return info;
    auto *desc = reinterpret_cast<const ProtocolConformanceDescriptor *>(conformanceDescriptor);
    auto witnesses = desc->getResilientWitnesses();
    if (index >= witnesses.size())
        return info;
    const auto& witness = witnesses[index];
    info.present = true;
    auto *requirement = witness.Requirement.get();
    info.requirement = requirement;
    // The requirement's flags choose the union arm (Metadata.h:2614-2628).
    if (requirement)
        info.impl = codeOrDataOut(witness.getWitness(requirement->Flags), witnessSlotTakesDataKey(requirement->Flags));
    // Only an address that is one of the protocol's requirement records becomes an index.
    if (const ProtocolDescriptor *proto = desc->getProtocol()) {
        auto requirements = proto->getRequirements();
        auto *base = reinterpret_cast<const char *>(requirements.data());
        auto *bytes = reinterpret_cast<const char *>(requirement);
        if (requirement && bytes >= base && bytes < base + requirements.size() * sizeof(ProtocolRequirement) &&
            static_cast<size_t>(bytes - base) % sizeof(ProtocolRequirement) == 0)
            info.requirementIndex = static_cast<int32_t>((bytes - base) / sizeof(ProtocolRequirement));
    }
    return info;
}


const TypeContextDescriptor *typeDescriptor(const void *metadata) {
    if (!metadata)
        return nullptr;
    // Metadata.h:421-447 rejects pure Objective-C and artificial classes itself.
    return asMetadata(metadata)->getTypeContextDescriptor();
}


namespace {

const TupleTypeMetadata *asTupleMetadata(const void *metadata) {
    if (!metadata)
        return nullptr;
    auto *md = asMetadata(metadata);
    return md->getKind() == MetadataKind::Tuple ? reinterpret_cast<const TupleTypeMetadata *>(md) : nullptr;
}

} // namespace

TupleInfo tupleInfo(const void *metadata) {
    TupleInfo info{};
    auto *tuple = asTupleMetadata(metadata);
    if (!tuple)
        return info;
    info.present = true;
    info.numElements = static_cast<uint32_t>(tuple->NumElements);
    info.labels = tuple->Labels;
    return info;
}

TupleElementInfo tupleElement(const void *metadata, uint32_t index) {
    TupleElementInfo info{};
    auto *tuple = asTupleMetadata(metadata);
    if (!tuple || index >= tuple->NumElements)
        return info;
    const auto& element = tuple->getElement(index);
    info.present = true;
    info.type = element.Type;
    info.offset = static_cast<size_t>(element.Offset);
    return info;
}


const void *metatypeInstanceType(const void *metadata) {
    if (!metadata)
        return nullptr;
    auto *md = asMetadata(metadata);
    if (md->getKind() != MetadataKind::Metatype)
        return nullptr;
    return reinterpret_cast<const MetatypeMetadata *>(md)->InstanceType;
}

ExistentialMetatypeInfo existentialMetatypeInfo(const void *metadata) {
    ExistentialMetatypeInfo info{};
    if (!metadata)
        return info;
    auto *md = asMetadata(metadata);
    if (md->getKind() != MetadataKind::ExistentialMetatype)
        return info;
    auto *em = reinterpret_cast<const ExistentialMetatypeMetadata *>(md);
    info.present = true;
    info.instanceType = em->InstanceType;
    info.numWitnessTables = em->Flags.getNumWitnessTables();
    info.isClassBounded = em->isClassBounded();
    return info;
}


namespace {

const ExistentialTypeMetadata *asExistentialMetadata(const void *metadata) {
    if (!metadata)
        return nullptr;
    auto *md = asMetadata(metadata);
    return md->getKind() == MetadataKind::Existential ? reinterpret_cast<const ExistentialTypeMetadata *>(md) : nullptr;
}

ProtocolRefInfo describeProtocolRef(ProtocolDescriptorRef ref) {
    ProtocolRefInfo info{};
    if (!ref)
        return info;
    info.present = true;
    info.isObjC = ref.isObjC();
    if (info.isObjC)
        info.objcProtocol = ref.getObjCProtocol();
    else
        info.swiftProtocol = ref.getSwiftProtocol();
    return info;
}

} // namespace

ExistentialInfo existentialInfo(const void *metadata) {
    ExistentialInfo info{};
    auto *ex = asExistentialMetadata(metadata);
    if (!ex)
        return info;
    info.present = true;
    info.numWitnessTables = ex->Flags.getNumWitnessTables();
    info.isClassBounded = ex->isClassBounded();
    info.hasSuperclassConstraint = ex->Flags.hasSuperclassConstraint();
    info.superclass = ex->getSuperclassConstraint();
    info.specialProtocol = static_cast<uint8_t>(ex->Flags.getSpecialProtocol());
    info.numProtocols = ex->NumProtocols;
    return info;
}

ProtocolRefInfo existentialProtocol(const void *metadata, uint32_t index) {
    auto *ex = asExistentialMetadata(metadata);
    if (!ex)
        return {};
    auto protocols = ex->getProtocols();
    if (index >= protocols.size())
        return {};
    return describeProtocolRef(protocols[index]);
}


namespace {

const ExtendedExistentialTypeMetadata *asExtendedExistentialMetadata(const void *metadata) {
    if (!metadata)
        return nullptr;
    auto *md = asMetadata(metadata);
    return md->getKind() == MetadataKind::ExtendedExistential
        ? reinterpret_cast<const ExtendedExistentialTypeMetadata *>(md)
        : nullptr;
}

// The shape's trailing objects (Metadata.h:2105-2127), located by hand: getReqSigParams and getGenSigParams reference
// ImplicitGenericParamDescriptors, which libswiftCore does not export.
static_assert(sizeof(ExtendedExistentialTypeShape) == 16, "shape header: Flags + ExistentialType + ReqSigHeader");

struct ShapeLayout {
    const GenericContextDescriptorHeader *genSigHeader = nullptr; // null without a generalization signature
    const GenericParamDescriptor *reqSigParams = nullptr;         // null when implicit
    const GenericParamDescriptor *genSigParams = nullptr;         // null when implicit or absent
    const GenericRequirementDescriptor *reqSigRequirements = nullptr;
    const GenericRequirementDescriptor *genSigRequirements = nullptr;
};

ShapeLayout layoutShape(const ExtendedExistentialTypeShape *shape) {
    ShapeLayout layout;
    auto *cursor = reinterpret_cast<const char *>(shape) + sizeof(ExtendedExistentialTypeShape);
    if (shape->Flags.hasGeneralizationSignature()) {
        layout.genSigHeader = reinterpret_cast<const GenericContextDescriptorHeader *>(cursor);
        cursor += sizeof(GenericContextDescriptorHeader);
    }
    if (shape->Flags.hasTypeExpression())
        cursor += sizeof(int32_t); // TargetExistentialTypeExpression: one relative pointer
    if (shape->Flags.hasSuggestedValueWitnesses())
        cursor += sizeof(int32_t); // one relative indirectable pointer
    auto *params = reinterpret_cast<const GenericParamDescriptor *>(cursor);
    size_t explicitParams = 0;
    if (!shape->Flags.hasImplicitReqSigParams()) {
        layout.reqSigParams = params;
        explicitParams += shape->getNumReqSigParams();
    }
    if (layout.genSigHeader && !shape->Flags.hasImplicitGenSigParams()) {
        layout.genSigParams = params + explicitParams;
        explicitParams += layout.genSigHeader->NumParams;
    }
    // The public requirement accessors are safe to instantiate, and must agree with the hand layout.
    layout.reqSigRequirements = shape->getReqSigRequirements();
    assert(
        reinterpret_cast<const char *>(layout.reqSigRequirements) ==
            reinterpret_cast<const char *>(cursor + ((explicitParams + 3) & ~size_t(3))) &&
        "extended existential shape layout drifted from TrailingObjects"
    );
    if (layout.genSigHeader)
        layout.genSigRequirements = layout.reqSigRequirements + shape->getNumReqSigRequirements();
    return layout;
}

} // namespace

ExtendedExistentialInfo extendedExistentialInfo(const void *metadata) {
    ExtendedExistentialInfo info{};
    auto *ex = asExtendedExistentialMetadata(metadata);
    if (!ex)
        return info;
    const ExtendedExistentialTypeShape *shape = ex->Shape;
    info.present = true;
    info.shape = shape;
    info.specialKind = static_cast<uint8_t>(shape->Flags.getSpecialKind());
    info.hasGeneralizationSignature = shape->hasGeneralizationSignature();
    info.hasTypeExpression = shape->Flags.hasTypeExpression();
    info.hasSuggestedValueWitnesses = shape->Flags.hasSuggestedValueWitnesses();
    info.existentialType = mangledNameAt(shape->ExistentialType.get());
    if (auto *expression = shape->getTypeExpression())
        info.typeExpression = mangledNameAt(expression->name.get());
    info.numGeneralizationArguments = shape->getGenSigArgumentLayoutSizeInWords();
    return info;
}


const void *objcClassWrapperClass(const void *metadata) {
    if (!metadata)
        return nullptr;
    auto *md = asMetadata(metadata);
    if (md->getKind() != MetadataKind::ObjCClassWrapper)
        return nullptr;
    return reinterpret_cast<const ObjCClassWrapperMetadata *>(md)->Class;
}

ForeignClassInfo foreignClassInfo(const void *metadata) {
    ForeignClassInfo info{};
    if (!metadata)
        return info;
    auto *md = asMetadata(metadata);
    switch (md->getKind()) {
    case MetadataKind::ForeignClass: {
        auto *fc = reinterpret_cast<const ForeignClassMetadata *>(md);
        info.present = true;
        info.descriptor = fc->getDescription();
        info.superclass = fc->Superclass;
        break;
    }
    case MetadataKind::ForeignReferenceType: {
        auto *fr = reinterpret_cast<const ForeignReferenceTypeMetadata *>(md);
        info.present = true;
        info.isReferenceType = true;
        info.descriptor = fr->getDescription();
        break;
    }
    default: break;
    }
    return info;
}


FixedArrayInfo fixedArrayInfo(const void *metadata) {
    FixedArrayInfo info{};
    if (!metadata)
        return info;
    auto *md = asMetadata(metadata);
    if (md->getKind() != MetadataKind::FixedArray)
        return info;
    auto *array = reinterpret_cast<const FixedArrayTypeMetadata *>(md);
    info.present = true;
    info.count = static_cast<intptr_t>(array->Count);
    info.element = array->Element;
    return info;
}


namespace {

GenericSignatureInfo describeSignature(
    const GenericContextDescriptorHeader& header,
    const GenericParamDescriptor *params,
    const GenericRequirementDescriptor *requirements,
    GenericPackShapeHeader packHeader,
    const GenericPackShapeDescriptor *packShapes,
    GenericValueHeader valueHeader,
    const GenericValueDescriptor *values
) {
    GenericSignatureInfo info{};
    info.present = true;
    info.numParams = header.NumParams;
    info.numRequirements = header.NumRequirements;
    info.numKeyArguments = header.NumKeyArguments;
    info.hasTypePacks = header.Flags.hasTypePacks();
    info.hasValues = header.Flags.hasValues();
    info.hasConditionalInvertedProtocols = header.Flags.hasConditionalInvertedProtocols();
    info.numPacks = packHeader.NumPacks;
    info.numShapeClasses = packHeader.NumShapeClasses;
    info.numValues = valueHeader.NumValues;
    info.params = params;
    info.requirements = requirements;
    info.packShapes = packShapes;
    info.values = values;
    return info;
}

GenericSignatureInfo describeSignature(
    const RuntimeGenericSignature<InProcess>& signature,
    const GenericContextDescriptorHeader& header
) {
    return describeSignature(
        header,
        signature.getParams().data(),
        signature.getRequirements().data(),
        signature.getGenericPackShapeHeader(),
        signature.getGenericPackShapeDescriptors().data(),
        signature.getGenericValueHeader(),
        signature.getGenericValueDescriptors().data()
    );
}

} // namespace

GenericSignatureInfo contextGenericSignature(const void *contextDescriptor) {
    if (!contextDescriptor)
        return {};
    auto *context = reinterpret_cast<const ContextDescriptor *>(contextDescriptor);
    if (!context->isGeneric())
        return {};
    // Metadata.h:5052-5083: null for kinds without a generic context.
    auto *generics = context->getGenericContext();
    if (!generics)
        return {};
    return describeSignature(generics->getGenericSignature(), generics->getGenericContextHeader());
}

GenericSignatureInfo protocolRequirementSignature(const ProtocolDescriptor *proto) {
    if (!proto)
        return {};
    // A requirement signature is requirements only; its sole parameter, Self, is implicit (Metadata.h:3361-3368).
    GenericSignatureInfo info{};
    info.present = true;
    info.numRequirements = static_cast<uint16_t>(proto->NumRequirementsInSignature);
    info.requirements = proto->getRequirementSignature().data();
    return info;
}

GenericSignatureInfo extendedExistentialRequirementSignature(const void *metadata) {
    auto *ex = asExtendedExistentialMetadata(metadata);
    if (!ex)
        return {};
    const ExtendedExistentialTypeShape *shape = ex->Shape;
    ShapeLayout layout = layoutShape(shape);
    // A requirement signature has no pack-shape or value trailers (Metadata.h:2223-2226).
    return describeSignature(
        shape->ReqSigHeader,
        layout.reqSigParams,
        layout.reqSigRequirements,
        {0, 0},
        nullptr,
        {0},
        nullptr
    );
}

GenericSignatureInfo extendedExistentialGeneralizationSignature(const void *metadata) {
    auto *ex = asExtendedExistentialMetadata(metadata);
    if (!ex)
        return {};
    const ExtendedExistentialTypeShape *shape = ex->Shape;
    if (!shape->hasGeneralizationSignature())
        return {};
    ShapeLayout layout = layoutShape(shape);
    return describeSignature(
        *layout.genSigHeader,
        layout.genSigParams,
        layout.genSigRequirements,
        shape->getGenSigPackShapeHeader(),
        shape->getGenSigPackShapeDescriptors(),
        {0},
        nullptr
    );
}

GenericSignatureInfo conformanceConditionalRequirements(const void *conformanceDescriptor) {
    if (!conformanceDescriptor)
        return {};
    auto *desc = reinterpret_cast<const ProtocolConformanceDescriptor *>(conformanceDescriptor);
    auto requirements = desc->getConditionalRequirements();
    GenericSignatureInfo info{};
    info.present = true;
    info.numRequirements = static_cast<uint16_t>(requirements.size());
    info.requirements = requirements.data();
    auto packShapes = desc->getConditionalPackShapeDescriptors();
    info.numPacks = static_cast<uint16_t>(packShapes.size());
    info.packShapes = packShapes.data();
    return info;
}

GenericParamInfo genericParam(const GenericSignatureInfo& signature, uint32_t index) {
    GenericParamInfo info{};
    if (!signature.present || index >= signature.numParams)
        return info;
    info.present = true;
    if (!signature.params) {
        // GenericParamDescriptor::implicit(), a key type parameter (MetadataValues.h:2279-2284).
        info.kind = rdsm_generic_param_kind_type;
        info.hasKeyArgument = true;
        return info;
    }
    const auto& param = reinterpret_cast<const GenericParamDescriptor *>(signature.params)[index];
    info.kind = static_cast<rdsm_generic_param_kind_t>(param.getKind());
    info.hasKeyArgument = param.hasKeyArgument();
    return info;
}

GenericRequirementInfo genericRequirement(const GenericSignatureInfo& signature, uint32_t index) {
    GenericRequirementInfo info{};
    if (!signature.present || !signature.requirements || index >= signature.numRequirements)
        return info;
    const auto& requirement = reinterpret_cast<const GenericRequirementDescriptor *>(signature.requirements)[index];
    info.present = true;
    auto flags = requirement.getFlags();
    info.kind = static_cast<rdsm_generic_requirement_kind_t>(flags.getKind());
    info.hasKeyArgument = flags.hasKeyArgument();
    info.isPackRequirement = flags.isPackRequirement();
    info.isValueRequirement = flags.isValueRequirement();
    // getParam would call makeSymbolicMangledNameStringRef, which is not linkable here.
    info.param = mangledNameAt(requirement.Param.get());
    switch (flags.getKind()) {
    case GenericRequirementKind::SameType:
    case GenericRequirementKind::BaseClass:
    case GenericRequirementKind::SameShape: info.type = mangledNameAt(requirement.Type.get()); break;
    case GenericRequirementKind::Protocol: info.protocol = describeProtocolRef(requirement.getProtocol()); break;
    case GenericRequirementKind::SameConformance: info.conformance = requirement.getConformance(); break;
    case GenericRequirementKind::Layout:
        info.layoutKind = static_cast<rdsm_generic_requirement_layout_kind_t>(requirement.getLayout());
        break;
    case GenericRequirementKind::InvertedProtocols:
        info.invertedProtocols = requirement.getInvertedProtocols().rawBits();
        info.invertedGenericParamIndex = requirement.getInvertedProtocolsGenericParamIndex();
        break;
    }
    return info;
}


namespace {

/// Classifies word `index` of an argument area laid out for `signature` (MetadataCache.h:423-511).
GenericArgumentInfo classifyGenericArgument(
    const GenericSignatureInfo& signature,
    const void *const *args,
    uint32_t index
) {
    GenericArgumentInfo info{};
    if (!signature.present || !args || index >= signature.numKeyArguments)
        return info;
    info.present = true;
    info.raw = reinterpret_cast<uintptr_t>(args[index]);

    auto packLength = [&]() -> uint32_t {
        // A pack's shape class names its length word; its Index counts the shape-class words too
        // (Demangle.cpp).
        for (uint32_t p = 0; p < signature.numPacks; ++p) {
            const auto& shape = reinterpret_cast<const GenericPackShapeDescriptor *>(signature.packShapes)[p];
            if (shape.Index == index && shape.ShapeClass < signature.numShapeClasses)
                return static_cast<uint32_t>(reinterpret_cast<uintptr_t>(args[shape.ShapeClass]));
        }
        return 0;
    };

    if (index < signature.numShapeClasses) {
        info.kind = rdsm_generic_argument_kind_shape_class;
        return info;
    }
    uint32_t position = signature.numShapeClasses;
    for (uint32_t p = 0; p < signature.numParams; ++p) {
        auto param = genericParam(signature, p);
        if (!param.hasKeyArgument)
            continue;
        if (position == index) {
            switch (static_cast<GenericParamKind>(param.kind)) {
            case GenericParamKind::TypePack:
                info.kind = rdsm_generic_argument_kind_type_pack;
                info.packCount = packLength();
                break;
            case GenericParamKind::Value: info.kind = rdsm_generic_argument_kind_value; break;
            default: info.kind = rdsm_generic_argument_kind_type; break;
            }
            return info;
        }
        ++position;
    }
    for (uint32_t r = 0; r < signature.numRequirements; ++r) {
        auto requirement = genericRequirement(signature, r);
        if (!requirement.hasKeyArgument || requirement.kind != static_cast<uint8_t>(GenericRequirementKind::Protocol))
            continue;
        if (position == index) {
            if (requirement.isPackRequirement) {
                info.kind = rdsm_generic_argument_kind_witness_table_pack;
                info.packCount = packLength();
            } else {
                info.kind = rdsm_generic_argument_kind_witness_table;
            }
            return info;
        }
        ++position;
    }
    // Beyond what the signature accounts for: not something to hand out.
    info.present = false;
    return info;
}

} // namespace

uint32_t typeNumGenericArguments(const void *metadata) {
    if (!genericArgumentsOf(metadata))
        return 0;
    auto signature = contextGenericSignature(typeDescriptor(metadata));
    return signature.numKeyArguments;
}

GenericArgumentInfo typeGenericArgument(const void *metadata, uint32_t index) {
    const void *const *args = genericArgumentsOf(metadata);
    if (!args)
        return {};
    return classifyGenericArgument(contextGenericSignature(typeDescriptor(metadata)), args, index);
}

GenericArgumentInfo extendedExistentialGeneralizationArgument(const void *metadata, uint32_t index) {
    auto *ex = asExtendedExistentialMetadata(metadata);
    if (!ex)
        return {};
    return classifyGenericArgument(
        extendedExistentialGeneralizationSignature(metadata),
        ex->getGeneralizationArguments(),
        index
    );
}


ContextDetail contextDetail(const void *descriptor) {
    ContextDetail info{};
    if (!descriptor)
        return info;
    auto *context = reinterpret_cast<const ContextDescriptor *>(descriptor);
    auto *base = reinterpret_cast<const char *>(descriptor);
    info.present = true;
    info.kind = static_cast<uint8_t>(context->getKind());
    info.isGeneric = context->isGeneric();
    info.isUnique = context->isUnique();
    info.hasInvertibleProtocols = context->hasInvertibleProtocols();
    info.parent = contextReferent(reinterpret_cast<const int32_t *>(base + 4));
    info.numGenericParams = static_cast<uint16_t>(context->getNumGenericParams());

    switch (context->getKind()) {
    case ContextDescriptorKind::Module:
    case ContextDescriptorKind::Protocol:
        // Name follows the common header at offset 8 (Metadata.h:3147, :3341).
        info.name = resolveRelative(reinterpret_cast<const int32_t *>(base + 8));
        break;
    case ContextDescriptorKind::Extension: {
        // ExtendedContext is at offset 8 (Metadata.h:3196-3204) and non-nullable, so test the offset.
        auto *slot = reinterpret_cast<const int32_t *>(base + 8);
        if (*slot != 0) {
            info.mangledName = mangledNameAt(resolveRelative(slot));
        }
        break;
    }
    case ContextDescriptorKind::Anonymous: {
        auto *anonymous = llvm::cast<AnonymousContextDescriptor>(context);
        if (const char *mangled = anonymous->getMangledName()) {
            info.mangledName = mangledNameAt(mangled);
        }
        break;
    }
    case ContextDescriptorKind::Class:
    case ContextDescriptorKind::Struct:
    case ContextDescriptorKind::Enum: {
        auto *type = llvm::cast<TypeContextDescriptor>(context);
        info.name = type->Name.get();
        info.isReflectable = type->isReflectable();
        auto flags = type->getTypeContextDescriptorFlags();
        info.hasImportInfo = flags.hasImportInfo();
        info.metadataInitializationKind = static_cast<uint8_t>(flags.getMetadataInitialization());
        info.accessFunction = reinterpret_cast<const void *>(type->AccessFunctionPtr.get());
        break;
    }
    default: break; // opaque type, and any future kind: the common header only
    }
    return info;
}

} // namespace abi
} // namespace rdsm

#endif  // defined(__LP64__)
