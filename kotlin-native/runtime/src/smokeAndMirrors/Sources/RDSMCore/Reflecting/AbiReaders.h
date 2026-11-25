// AbiReaders.h: read-only, allocation-free views over live Swift runtime metadata.

#ifndef RDSM_CORE_ABI_READERS_H
#define RDSM_CORE_ABI_READERS_H

// ABI-typed C++; nothing Swift-visible may include it.


#include "rdsm/reflect.h"

#include "Util/VendoredABI.h"

#include <cstddef>
#include <cstdint>

namespace rdsm {
namespace abi {

/// The length of a possibly symbolic mangled name, whose embedded offsets may contain zero bytes.
/// Demangle::makeSymbolicMangledNameStringRef (Demangler.cpp:167-181) does this, but is not linkable here.
size_t symbolicMangledNameLength(const char *base);


/// Null for non-class metadata or an artificial subclass (Metadata.h:965-972).
const swift::ClassDescriptor *classDescriptor(const void *metadata);

/// The `Data & SWIFT_CLASS_IS_SWIFT_MASK` test, which tells an artificial subclass from a pure Objective-C class.
bool classIsSwift(const void *metadata);

/// The Superclass field (Metadata.h:833-836), or null.
const void *classSuperclass(const void *metadata);

/// getInstanceSize and getInstanceAlignMask (Metadata.h:1042-1067); 0 for non-class metadata.
size_t classInstanceSize(const void *metadata);
size_t classInstanceAlignMask(const void *metadata);

using ClassFlagsInfo = rdsm_class_flags_t;
/// The class-specific descriptor flags (MetadataValues.h:1966-2007).
ClassFlagsInfo classFlags(const swift::ClassDescriptor *desc);

/// Metadata.h:4362.
uint32_t classNumImmediateMembers(const swift::ClassDescriptor *desc);
using SingletonInitInfo = rdsm_singleton_init_t;
/// Metadata.h:3937-3961.
SingletonInitInfo classSingletonInit(const swift::ClassDescriptor *desc);

/// Arithmetic for a non-resilient superclass; for a resilient one, the bounds the runtime cached in the descriptor.
/// False before the runtime has cached them.
bool classImmediateMembersOffsetInWords(const swift::ClassDescriptor *desc, int32_t& out);

using MangledNameInfo = rdsm_mangled_name_t;
/// SuperclassType (Metadata.h:4329-4331), which the runtime demangles to install a resilient class's superclass.
MangledNameInfo classSuperclassTypeName(const swift::ClassDescriptor *desc);

// TargetVTableDescriptorHeader (Metadata.h:605-637) and TargetMethodDescriptor (:578-601).

/// VTableDescriptorHeader::VTableSize, or 0.
uint32_t classNumVTableEntries(const swift::ClassDescriptor *desc);

/// VTableDescriptorHeader::getVTableOffset, which adds ImmediateMembersOffset under a resilient superclass.
uint32_t classVTableOffsetInWords(const swift::ClassDescriptor *desc);

using MethodInfo = rdsm_method_info_t;

MethodInfo classVTableMethod(const swift::ClassDescriptor *desc, uint32_t index);

const void *classVTableSlot(const void *metadata, uint32_t index);


struct OverrideTargetInfo {
    /// False when `methodDescriptor` is not one of `desc`'s own; installOverrideInVTable would fatalError on it
    /// (Metadata.cpp).
    bool present = false;
    /// MethodDescriptorFlags::Kind (MetadataValues.h:384-391).
    uint32_t kind = 0;
    bool isInstance = false;
    bool isAsync = false;
    /// MethodDescriptorFlags::isData (Metadata.h:724-734): `Impl` points at an async or coroutine function pointer
    /// record, which a code veneer would corrupt.
    bool implIsData = false;
    uint16_t extraDiscriminator = 0;
    uint32_t index = 0;
};

OverrideTargetInfo overrideTarget(const swift::ClassDescriptor *desc, const void *methodDescriptor);

// Class override tables (Metadata.h:659-745), read only by swift_initClassMetadata2.

uint32_t classNumOverrides(const swift::ClassDescriptor *desc);

using OverrideInfo = rdsm_override_info_t;
OverrideInfo classOverride(const swift::ClassDescriptor *desc, uint32_t index);

uint32_t classNumDefaultOverrides(const swift::ClassDescriptor *desc);

using DefaultOverrideInfo = rdsm_default_override_info_t;
DefaultOverrideInfo classDefaultOverride(const swift::ClassDescriptor *desc, uint32_t index);

// TargetFunctionTypeMetadata (Metadata.h:1529-1710).

using FunctionTypeInfo = rdsm_function_type_info_t;
FunctionTypeInfo functionTypeInfo(const void *metadata);

using FunctionParameterInfo = rdsm_function_parameter_t;
FunctionParameterInfo functionParameter(const void *metadata, uint32_t index);


const swift::StructDescriptor *structDescriptor(const void *metadata);

// Offsets come from the field-offset vector, which every type has; names and types from the optional field descriptor.

using FieldInfo = rdsm_field_info_t;

/// A context descriptor for name composition: its mangling letter ('C', 'V', 'O', 'P', 'M' for a module, 0 for
/// none), its name, and its parent.
struct ContextInfo {
    char kind = 0;
    const char *name = nullptr;
    const void *parent = nullptr;
};
ContextInfo contextDescribe(const void *descriptor);

/// getFieldOffsetVectorOffset, computed without calling it, since that method traps on the vendored headers under a
/// resilient superclass.
bool classFieldOffsetVectorIndex(const swift::ClassDescriptor *desc, uint32_t& out);

uint32_t typeNumFields(const void *metadata);

FieldInfo typeField(const void *metadata, uint32_t index);

using ValueWitnessInfo = rdsm_value_witness_info_t;
/// ValueWitnessTable.h:165-189. The table pointer is at word -1 of every metadata.
ValueWitnessInfo valueWitnesses(const void *metadata);


const swift::EnumDescriptor *enumDescriptor(const void *metadata);

/// The context descriptor of a class, struct, or enum's metadata, or null for anything else or an artificial subclass.
const void *conformingTypeDescriptor(const void *metadata);

/// Metadata.h:4961-4967.
uint32_t enumNumPayloadCases(const swift::EnumDescriptor *desc);
uint32_t enumNumEmptyCases(const swift::EnumDescriptor *desc);

/// One case, in tag order: payload cases first, as IRGen's FieldTypeMetadataBuilder::layoutEnum records them.
using EnumCaseInfo = rdsm_enum_case_info_t;
uint32_t enumNumCases(const void *metadata);
EnumCaseInfo enumCase(const void *metadata, uint32_t index);

/// TargetEnumMetadata::getPayloadSize (Metadata.h:1444-1458), when the descriptor records it.
bool enumPayloadSize(const void *metadata, size_t& out);

/// Through the getEnumTag value witness (ValueWitness.def:258-266). An enum with no cases has no enum witnesses.
bool enumTag(const void *metadata, const void *value, uint32_t& out);

bool enumProject(const void *metadata, void *value);

bool enumInject(const void *metadata, void *value, uint32_t tag);

void *boxProject(void *box);

/// swift_release; the Objective-C runtime rejects a box's isa.
void boxRelease(void *box);

/// swift_deallocBox: frees a uniquely owned box without destroying its moved-out payload.
void boxDealloc(void *box);

bool boxAlloc(const void *payloadMetadata, void **outBox, void **outPayload);

// Requirement kinds are ProtocolRequirementFlags::Kind (MetadataValues.h:624-634).

/// The protocol of `(any P).self`'s metadata (Metadata.h:1933-2048). Null for `Any` and for an `@objc` first
/// protocol, which has no Swift descriptor.
const swift::ProtocolDescriptor *protocolFromExistential(const void *metadata);

/// Metadata.h:3345-3351.
uint32_t protocolNumRequirements(const swift::ProtocolDescriptor *proto);
uint32_t protocolNumRequirementsInSignature(const swift::ProtocolDescriptor *proto);

struct RequirementInfo {
    uint32_t kind = 0;
    bool isInstance = false;
    bool isCalleeAllocatedCoroutine = false;
    uint16_t extraDiscriminator = 0;
    bool hasDefaultImplementation = false;
};
RequirementInfo protocolRequirement(const swift::ProtocolDescriptor *proto, uint32_t index);

const void *protocolRequirementDefaultImplementation(const swift::ProtocolDescriptor *proto, uint32_t index);

using ProtocolFlagsInfo = rdsm_protocol_flags_t;
ProtocolFlagsInfo protocolFlags(const swift::ProtocolDescriptor *proto);

/// One space-separated string, in requirement-signature order (Metadata.h:3353-3355), or null.
const char *protocolAssociatedTypeNames(const swift::ProtocolDescriptor *proto);


/// swift_conformsToProtocol (Casting.h:243-245).
const swift::WitnessTable *conformanceLookup(const void *typeMetadata, const swift::ProtocolDescriptor *proto);

/// Witness-table word 0 (Metadata.h:1860-1870); requirement witnesses start at word 1.
const void *conformanceDescriptorOf(const swift::WitnessTable *wt);

/// Through swift_getAssociatedTypeWitness (Runtime/Metadata.h:378-392), which resolves mangled-name slots and may
/// cache the result in the table.
const swift::Metadata *conformanceAssociatedType(
    const swift::WitnessTable *table,
    const void *conformingType,
    const swift::ProtocolDescriptor *proto,
    uint32_t index
);

using ConformanceInfo = rdsm_conformance_info_t;
ConformanceInfo conformanceInfo(const void *conformanceDescriptor);

/// Whether swift_getWitnessTable instantiates a new table from the pattern, the negation of the runtime's
/// doesNotRequireInstantiation.
bool conformanceNeedsInstantiation(const void *conformanceDescriptor);

using ResilientWitnessInfo = rdsm_resilient_witness_t;
ResilientWitnessInfo conformanceResilientWitness(const void *conformanceDescriptor, uint32_t index);


/// Metadata::getTypeContextDescriptor (Metadata.h:421-447).
const swift::TypeContextDescriptor *typeDescriptor(const void *metadata);

// TargetTupleTypeMetadata (Metadata.h:1745-1808): a count, a labels string, then (type, offset) pairs.

using TupleInfo = rdsm_tuple_info_t;
TupleInfo tupleInfo(const void *metadata);

using TupleElementInfo = rdsm_tuple_element_t;
TupleElementInfo tupleElement(const void *metadata, uint32_t index);


/// TargetMetatypeMetadata (Metadata.h:1712-1722).
const void *metatypeInstanceType(const void *metadata);

/// `(any P).Type` (TargetExistentialMetatypeMetadata, Metadata.h:2518-2543).
using ExistentialMetatypeInfo = rdsm_existential_metatype_info_t;
ExistentialMetatypeInfo existentialMetatypeInfo(const void *metadata);

// TargetExistentialTypeMetadata (Metadata.h:1924-2048). A protocol reference's low bit marks an Objective-C protocol
// (MetadataRef.h:125-265).

using ExistentialInfo = rdsm_existential_info_t;
ExistentialInfo existentialInfo(const void *metadata);

/// Exactly one of the two pointers is set.
using ProtocolRefInfo = rdsm_protocol_ref_t;
ProtocolRefInfo existentialProtocol(const void *metadata, uint32_t index);

/// TargetExtendedExistentialTypeMetadata (Metadata.h:2444-2495) and its shape (MetadataValues.h:968-1116).
using ExtendedExistentialInfo = rdsm_extended_existential_info_t;
ExtendedExistentialInfo extendedExistentialInfo(const void *metadata);


/// The class an ObjCClassWrapper wraps (Metadata.h:1230-1242), or null.
const void *objcClassWrapperClass(const void *metadata);

/// ForeignClass and ForeignReferenceType metadata (Metadata.h:1244-1327).
using ForeignClassInfo = rdsm_foreign_class_info_t;
ForeignClassInfo foreignClassInfo(const void *metadata);


/// `Builtin.FixedArray<N, T>` (Metadata.h:1724-1743). A negative count means no values and zero size.
using FixedArrayInfo = rdsm_fixed_array_info_t;
FixedArrayInfo fixedArrayInfo(const void *metadata);


using GenericSignatureInfo = rdsm_generic_signature_t;

GenericSignatureInfo contextGenericSignature(const void *contextDescriptor);

GenericSignatureInfo protocolRequirementSignature(const swift::ProtocolDescriptor *proto);

GenericSignatureInfo extendedExistentialRequirementSignature(const void *metadata);
GenericSignatureInfo extendedExistentialGeneralizationSignature(const void *metadata);

GenericSignatureInfo conformanceConditionalRequirements(const void *conformanceDescriptor);

using GenericParamInfo = rdsm_generic_param_t;
GenericParamInfo genericParam(const GenericSignatureInfo& signature, uint32_t index);

using GenericRequirementInfo = rdsm_generic_requirement_t;
GenericRequirementInfo genericRequirement(const GenericSignatureInfo& signature, uint32_t index);

// Laid out as GenericSignatureLayout (runtime/MetadataCache.h:423-511): shape-class pack lengths, then key parameters,
// then key conformances. The header comment on NumKeyArguments is wrong about value parameters and packs.


using GenericArgumentInfo = rdsm_generic_argument_t;

uint32_t typeNumGenericArguments(const void *metadata);
GenericArgumentInfo typeGenericArgument(const void *metadata, uint32_t index);

GenericArgumentInfo extendedExistentialGeneralizationArgument(const void *metadata, uint32_t index);


using ContextDetail = rdsm_context_detail_t;
ContextDetail contextDetail(const void *descriptor);

} // namespace abi
} // namespace rdsm

#endif // RDSM_CORE_ABI_READERS_H
