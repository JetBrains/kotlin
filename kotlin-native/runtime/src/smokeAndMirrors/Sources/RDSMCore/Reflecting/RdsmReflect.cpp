// RdsmReflect.cpp: implements rdsm/reflect.h and two rdsm/core.h functions over rdsm::abi.

#if defined(__LP64__)

#include "rdsm/core.h"
#include "rdsm/reflect.h"

#include "Fabricating/ConformanceLayout.h"
#include "Reflecting/AbiReaders.h"
#include "Util/PointerAuth.h"

#include "Util/VendoredABI.h"

#include <ptrauth.h>
using namespace swift;


extern "C" rdsm_metadata_kind_t rdsm_metadata_kind(rdsm_metadata_t metadata) {
    auto *md = reinterpret_cast<const Metadata *>(metadata);
    // getKind() reports every Objective-C class as Class.
    return static_cast<rdsm_metadata_kind_t>(static_cast<uint32_t>(md->getKind()));
}

extern "C" const char *rdsm_type_descriptor_name(rdsm_metadata_t metadata) {
    auto *desc = rdsm::abi::typeDescriptor(metadata);
    return desc ? desc->Name.get() : nullptr;
}


extern "C" bool rdsm_class_is_artificial(rdsm_metadata_t classMetadata) {
    return rdsm::abi::classDescriptor(classMetadata) == nullptr;
}

extern "C" bool rdsm_class_is_swift(rdsm_metadata_t classMetadata) {
    return rdsm::abi::classIsSwift(classMetadata);
}

extern "C" const void *rdsm_class_descriptor(rdsm_metadata_t classMetadata) {
    return rdsm::abi::classDescriptor(classMetadata);
}

extern "C" rdsm_metadata_t rdsm_class_superclass(rdsm_metadata_t classMetadata) {
    return rdsm::abi::classSuperclass(classMetadata);
}

extern "C" size_t rdsm_class_instance_size(rdsm_metadata_t classMetadata) {
    return rdsm::abi::classInstanceSize(classMetadata);
}

extern "C" size_t rdsm_class_instance_align_mask(rdsm_metadata_t classMetadata) {
    return rdsm::abi::classInstanceAlignMask(classMetadata);
}

extern "C" const void *rdsm_class_destroyer(rdsm_metadata_t classMetadata) {
    if (!classMetadata || !rdsm::abi::classIsSwift(classMetadata))
        return nullptr;
    // The heap metadata header before the address point: destroy, then value witnesses.
    auto *words = reinterpret_cast<const void *const *>(classMetadata);
    return words[-2];
}

extern "C" rdsm_class_flags_t rdsm_class_flags(rdsm_metadata_t classMetadata) {
    return rdsm::abi::classFlags(rdsm::abi::classDescriptor(classMetadata));
}

extern "C" uint32_t rdsm_class_num_immediate_members(rdsm_metadata_t classMetadata) {
    return rdsm::abi::classNumImmediateMembers(rdsm::abi::classDescriptor(classMetadata));
}

extern "C" bool rdsm_class_immediate_members_offset(rdsm_metadata_t classMetadata, int32_t *outWords) {
    int32_t words = 0;
    if (!outWords || !rdsm::abi::classImmediateMembersOffsetInWords(rdsm::abi::classDescriptor(classMetadata), words))
        return false;
    *outWords = words;
    return true;
}

extern "C" rdsm_mangled_name_t rdsm_class_superclass_type_name(rdsm_metadata_t classMetadata) {
    return rdsm::abi::classSuperclassTypeName(rdsm::abi::classDescriptor(classMetadata));
}

extern "C" uint16_t rdsm_type_context_inverted_protocols(const void *descriptor) {
    auto *context = reinterpret_cast<const ContextDescriptor *>(descriptor);
    if (!context || !context->hasInvertibleProtocols())
        return 0;
    switch (context->getKind()) {
    case ContextDescriptorKind::Struct:
        return reinterpret_cast<const StructDescriptor *>(descriptor)->getInvertedProtocols().rawBits();
    case ContextDescriptorKind::Enum:
        return reinterpret_cast<const EnumDescriptor *>(descriptor)->getInvertedProtocols().rawBits();
    default: return 0;
    }
}

extern "C" rdsm_mangled_name_t rdsm_class_descriptor_superclass_type_name(const void *descriptor) {
    auto *context = reinterpret_cast<const ContextDescriptor *>(descriptor);
    if (!context || context->getKind() != ContextDescriptorKind::Class)
        return {nullptr, 0};
    return rdsm::abi::classSuperclassTypeName(reinterpret_cast<const ClassDescriptor *>(descriptor));
}

extern "C" rdsm_singleton_init_t rdsm_class_singleton_init(rdsm_metadata_t classMetadata) {
    return rdsm::abi::classSingletonInit(rdsm::abi::classDescriptor(classMetadata));
}


extern "C" uint32_t rdsm_class_num_vtable_entries(rdsm_metadata_t classMetadata) {
    return rdsm::abi::classNumVTableEntries(rdsm::abi::classDescriptor(classMetadata));
}

extern "C" uint32_t rdsm_class_vtable_offset(rdsm_metadata_t classMetadata) {
    return rdsm::abi::classVTableOffsetInWords(rdsm::abi::classDescriptor(classMetadata));
}

extern "C" rdsm_method_info_t rdsm_class_vtable_method(rdsm_metadata_t classMetadata, uint32_t index) {
    return rdsm::abi::classVTableMethod(rdsm::abi::classDescriptor(classMetadata), index);
}

extern "C" const void *rdsm_class_vtable_slot(rdsm_metadata_t classMetadata, uint32_t index) {
    return rdsm::abi::classVTableSlot(classMetadata, index);
}


extern "C" uint32_t rdsm_class_num_overrides(rdsm_metadata_t classMetadata) {
    return rdsm::abi::classNumOverrides(rdsm::abi::classDescriptor(classMetadata));
}

extern "C" rdsm_override_info_t rdsm_class_override(rdsm_metadata_t classMetadata, uint32_t index) {
    return rdsm::abi::classOverride(rdsm::abi::classDescriptor(classMetadata), index);
}

extern "C" uint32_t rdsm_class_num_default_overrides(rdsm_metadata_t classMetadata) {
    return rdsm::abi::classNumDefaultOverrides(rdsm::abi::classDescriptor(classMetadata));
}

extern "C" rdsm_default_override_info_t rdsm_class_default_override(rdsm_metadata_t classMetadata, uint32_t index) {
    return rdsm::abi::classDefaultOverride(rdsm::abi::classDescriptor(classMetadata), index);
}


extern "C" rdsm_function_type_info_t rdsm_function_type_info(rdsm_metadata_t metadata) {
    return rdsm::abi::functionTypeInfo(metadata);
}

extern "C" rdsm_function_parameter_t rdsm_function_parameter(rdsm_metadata_t metadata, uint32_t index) {
    return rdsm::abi::functionParameter(metadata, index);
}


extern "C" rdsm_tuple_info_t rdsm_tuple_info(rdsm_metadata_t metadata) {
    return rdsm::abi::tupleInfo(metadata);
}

extern "C" rdsm_tuple_element_t rdsm_tuple_element(rdsm_metadata_t metadata, uint32_t index) {
    return rdsm::abi::tupleElement(metadata, index);
}


extern "C" rdsm_metadata_t rdsm_metatype_instance_type(rdsm_metadata_t metadata) {
    return rdsm::abi::metatypeInstanceType(metadata);
}

extern "C" rdsm_existential_metatype_info_t rdsm_existential_metatype_info(rdsm_metadata_t metadata) {
    return rdsm::abi::existentialMetatypeInfo(metadata);
}


extern "C" rdsm_existential_info_t rdsm_existential_info(rdsm_metadata_t metadata) {
    return rdsm::abi::existentialInfo(metadata);
}

extern "C" rdsm_protocol_ref_t rdsm_existential_protocol(rdsm_metadata_t metadata, uint32_t index) {
    return rdsm::abi::existentialProtocol(metadata, index);
}

extern "C" rdsm_extended_existential_info_t rdsm_extended_existential_info(rdsm_metadata_t metadata) {
    return rdsm::abi::extendedExistentialInfo(metadata);
}


extern "C" const void *rdsm_objc_class_wrapper_class(rdsm_metadata_t metadata) {
    return rdsm::abi::objcClassWrapperClass(metadata);
}

extern "C" rdsm_foreign_class_info_t rdsm_foreign_class_info(rdsm_metadata_t metadata) {
    return rdsm::abi::foreignClassInfo(metadata);
}


extern "C" rdsm_fixed_array_info_t rdsm_fixed_array_info(rdsm_metadata_t metadata) {
    return rdsm::abi::fixedArrayInfo(metadata);
}


extern "C" uint32_t rdsm_type_num_fields(rdsm_metadata_t metadata) {
    return rdsm::abi::typeNumFields(metadata);
}

extern "C" rdsm_field_info_t rdsm_type_field(rdsm_metadata_t metadata, uint32_t index) {
    return rdsm::abi::typeField(metadata, index);
}

// The unknown-object variants handle native and Objective-C referents alike.
extern "C" {
void *swift_unknownObjectWeakLoadStrong(void *ref);
void *swift_unknownObjectWeakAssign(void *ref, void *value);
void *swift_unknownObjectUnownedLoadStrong(void *ref);
void *swift_unknownObjectUnownedAssign(void *ref, void *value);
void *swift_unknownObjectRetain(void *value);
void swift_unknownObjectRelease(void *value);
}

extern "C" void *rdsm_reference_storage_load(rdsm_reference_storage_t storage, void *slot) {
    switch (storage) {
    case rdsm_reference_storage_weak: return swift_unknownObjectWeakLoadStrong(slot);
    case rdsm_reference_storage_unowned: return swift_unknownObjectUnownedLoadStrong(slot);
    case rdsm_reference_storage_unmanaged:
    case rdsm_reference_storage_strong: {
        void *object = *static_cast<void **>(slot);
        return object ? swift_unknownObjectRetain(object) : nullptr;
    }
    }
    return nullptr;
}

extern "C" void rdsm_reference_storage_store(rdsm_reference_storage_t storage, void *slot, void *object) {
    switch (storage) {
    case rdsm_reference_storage_weak: swift_unknownObjectWeakAssign(slot, object); return;
    case rdsm_reference_storage_unowned: swift_unknownObjectUnownedAssign(slot, object); return;
    case rdsm_reference_storage_unmanaged: *static_cast<void **>(slot) = object; return;
    case rdsm_reference_storage_strong: {
        void *previous = *static_cast<void **>(slot);
        if (object)
            swift_unknownObjectRetain(object);
        *static_cast<void **>(slot) = object;
        if (previous)
            swift_unknownObjectRelease(previous);
        return;
    }
    }
}

extern "C" rdsm_value_witness_info_t rdsm_type_value_witnesses(rdsm_metadata_t metadata) {
    return rdsm::abi::valueWitnesses(metadata);
}


extern "C" uint32_t rdsm_enum_num_payload_cases(rdsm_metadata_t enumMetadata) {
    return rdsm::abi::enumNumPayloadCases(rdsm::abi::enumDescriptor(enumMetadata));
}

extern "C" uint32_t rdsm_enum_num_empty_cases(rdsm_metadata_t enumMetadata) {
    return rdsm::abi::enumNumEmptyCases(rdsm::abi::enumDescriptor(enumMetadata));
}

extern "C" uint32_t rdsm_enum_num_cases(rdsm_metadata_t enumMetadata) {
    return rdsm::abi::enumNumCases(enumMetadata);
}

extern "C" rdsm_enum_case_info_t rdsm_enum_case(rdsm_metadata_t enumMetadata, uint32_t index) {
    return rdsm::abi::enumCase(enumMetadata, index);
}

extern "C" bool rdsm_enum_payload_size(rdsm_metadata_t enumMetadata, size_t *outSize) {
    size_t size = 0;
    if (!outSize || !rdsm::abi::enumPayloadSize(enumMetadata, size))
        return false;
    *outSize = size;
    return true;
}

extern "C" bool rdsm_enum_tag(rdsm_metadata_t enumMetadata, const void *value, uint32_t *outTag) {
    uint32_t tag = 0;
    if (!outTag || !rdsm::abi::enumTag(enumMetadata, value, tag))
        return false;
    *outTag = tag;
    return true;
}

extern "C" bool rdsm_enum_project(rdsm_metadata_t enumMetadata, void *value) {
    return rdsm::abi::enumProject(enumMetadata, value);
}

extern "C" bool rdsm_enum_inject(rdsm_metadata_t enumMetadata, void *value, uint32_t tag) {
    return rdsm::abi::enumInject(enumMetadata, value, tag);
}


extern "C" void *rdsm_box_project(void *boxReference) {
    return rdsm::abi::boxProject(boxReference);
}

extern "C" void rdsm_box_release(void *boxReference) {
    rdsm::abi::boxRelease(boxReference);
}

extern "C" void rdsm_box_dealloc(void *boxReference) {
    rdsm::abi::boxDealloc(boxReference);
}

extern "C" bool rdsm_box_alloc(rdsm_metadata_t payloadMetadata, void **outBox, void **outPayload) {
    return rdsm::abi::boxAlloc(payloadMetadata, outBox, outPayload);
}


extern "C" const void *rdsm_type_descriptor(rdsm_metadata_t metadata) {
    return rdsm::abi::typeDescriptor(metadata);
}


extern "C" rdsm_protocol_t rdsm_protocol_from_existential(rdsm_metadata_t existentialMetadata) {
    return rdsm::abi::protocolFromExistential(existentialMetadata);
}

extern "C" const char *rdsm_protocol_name(rdsm_protocol_t protocol) {
    auto *p = reinterpret_cast<const ProtocolDescriptor *>(protocol);
    return p ? p->Name.get() : nullptr;
}

extern "C" uint32_t rdsm_protocol_num_requirements(rdsm_protocol_t protocol) {
    return rdsm::abi::protocolNumRequirements(reinterpret_cast<const ProtocolDescriptor *>(protocol));
}

extern "C" uint32_t rdsm_protocol_num_requirements_in_signature(rdsm_protocol_t protocol) {
    return rdsm::abi::protocolNumRequirementsInSignature(reinterpret_cast<const ProtocolDescriptor *>(protocol));
}

extern "C" uint32_t rdsm_protocol_requirement_kind(rdsm_protocol_t protocol, uint32_t index) {
    auto info = rdsm::abi::protocolRequirement(reinterpret_cast<const ProtocolDescriptor *>(protocol), index);
    return info.kind;
}

extern "C" bool rdsm_protocol_requirement_is_instance(rdsm_protocol_t protocol, uint32_t index) {
    auto info = rdsm::abi::protocolRequirement(reinterpret_cast<const ProtocolDescriptor *>(protocol), index);
    return info.isInstance;
}

extern "C" bool rdsm_protocol_requirement_is_callee_allocated_coroutine(rdsm_protocol_t protocol, uint32_t index) {
    auto info = rdsm::abi::protocolRequirement(reinterpret_cast<const ProtocolDescriptor *>(protocol), index);
    return info.isCalleeAllocatedCoroutine;
}

extern "C" const void *rdsm_protocol_requirement_default_implementation(rdsm_protocol_t protocol, uint32_t index) {
    return rdsm::abi::protocolRequirementDefaultImplementation(
        reinterpret_cast<const ProtocolDescriptor *>(protocol),
        index
    );
}

extern "C" const void *rdsm_protocol_requirement_address(rdsm_protocol_t protocol, uint32_t index) {
    auto *proto = reinterpret_cast<const ProtocolDescriptor *>(protocol);
    if (!proto || index >= proto->NumRequirements)
        return nullptr;
    return &proto->getRequirements()[index];
}

extern "C" rdsm_protocol_flags_t rdsm_protocol_flags(rdsm_protocol_t protocol) {
    return rdsm::abi::protocolFlags(reinterpret_cast<const ProtocolDescriptor *>(protocol));
}

namespace {

/// Walks the space-separated associated-type names (Metadata.h:3353-3355) in place. False past the end.
bool associatedTypeName(const char *names, uint32_t index, const char **outName, size_t *outLength) {
    if (!names)
        return false;
    const char *cursor = names;
    for (uint32_t i = 0;; ++i) {
        const char *end = cursor;
        while (*end != '\0' && *end != ' ')
            ++end;
        if (i == index) {
            *outName = cursor;
            *outLength = static_cast<size_t>(end - cursor);
            return true;
        }
        if (*end == '\0')
            return false;
        cursor = end + 1;
    }
}

}  // namespace

extern "C" uint32_t rdsm_protocol_num_associated_types(rdsm_protocol_t protocol) {
    const char *names = rdsm::abi::protocolAssociatedTypeNames(reinterpret_cast<const ProtocolDescriptor *>(protocol));
    if (!names || !*names)
        return 0;
    uint32_t count = 1;
    for (const char *c = names; *c; ++c)
        if (*c == ' ')
            ++count;
    return count;
}

extern "C" bool rdsm_protocol_associated_type_name(
    rdsm_protocol_t protocol,
    uint32_t index,
    const char **outName,
    size_t *outLength
) {
    const char *names = rdsm::abi::protocolAssociatedTypeNames(reinterpret_cast<const ProtocolDescriptor *>(protocol));
    const char *name = nullptr;
    size_t length = 0;
    if (!names || !*names || !associatedTypeName(names, index, &name, &length)) {
        if (outName)
            *outName = nullptr;
        if (outLength)
            *outLength = 0;
        return false;
    }
    if (outName)
        *outName = name;
    if (outLength)
        *outLength = length;
    return true;
}


extern "C" rdsm_witness_table_t rdsm_conformance_lookup(rdsm_metadata_t type, rdsm_protocol_t protocol) {
    return rdsm::abi::conformanceLookup(type, reinterpret_cast<const ProtocolDescriptor *>(protocol));
}

extern "C" const void *rdsm_witness_table_conformance_descriptor(rdsm_witness_table_t witnessTable) {
    return rdsm::abi::conformanceDescriptorOf(reinterpret_cast<const WitnessTable *>(witnessTable));
}

extern "C" const void *rdsm_witness_table_entry(
    rdsm_witness_table_t witnessTable,
    rdsm_protocol_t protocol,
    uint32_t requirementIndex
) {
    auto *proto = reinterpret_cast<const ProtocolDescriptor *>(protocol);
    if (!witnessTable || !proto || requirementIndex >= proto->NumRequirements)
        return nullptr;
    auto *slot = reinterpret_cast<const void *const *>(witnessTable) + 1 + requirementIndex;
    return rdsm::readWitnessSlot(slot, proto->getRequirements()[requirementIndex].Flags);
}

extern "C" void rdsm_witness_table_set_entry(
    void *witnessTable,
    rdsm_protocol_t protocol,
    uint32_t requirementIndex,
    const void *witness
) {
    auto *proto = reinterpret_cast<const ProtocolDescriptor *>(protocol);
    if (!witnessTable || !proto || requirementIndex >= proto->NumRequirements)
        return;
    auto *slot = static_cast<const void **>(witnessTable) + 1 + requirementIndex;
    rdsm::initWitnessSlot(slot, witness, proto->getRequirements()[requirementIndex].Flags);
}

extern "C" const void *rdsm_block_isa(const void *object) {
    return ptrauth_strip(*static_cast<const void *const *>(object), ptrauth_key_process_independent_data);
}

// libclosure's Block_layout, 64-bit: isa, flags, reserved, invoke, descriptor.
extern "C" rdsm_block_header_t rdsm_block_header(const void *block) {
    auto *words = static_cast<const void *const *>(block);
    return rdsm_block_header_t{
        ptrauth_strip(words[0], ptrauth_key_process_independent_data),
        *reinterpret_cast<const uint32_t *>(words + 1),
        rdsm::cFunctionPointer(rdsm::rawCodeAddress(words[2])),
        ptrauth_strip(words[3], ptrauth_key_process_independent_data)
    };
}

extern "C" const void *rdsm_indirect_context_descriptor(const void *cell) {
    return cell ? *reinterpret_cast<const void *__ptrauth_swift_type_descriptor const *>(cell) : nullptr;
}

extern "C" const void *rdsm_raw_code_address(const void *code) {
    return code ? rdsm::rawCodeAddress(code) : nullptr;
}

extern "C" rdsm_metadata_t rdsm_conformance_associated_type(
    rdsm_witness_table_t table,
    rdsm_metadata_t conformingType,
    rdsm_protocol_t protocol,
    uint32_t requirementIndex
) {
    return rdsm::abi::conformanceAssociatedType(
        reinterpret_cast<const WitnessTable *>(table),
        conformingType,
        reinterpret_cast<const ProtocolDescriptor *>(protocol),
        requirementIndex
    );
}

extern "C" rdsm_conformance_info_t rdsm_conformance_info(const void *conformanceDescriptor) {
    return rdsm::abi::conformanceInfo(conformanceDescriptor);
}

extern "C" rdsm_resilient_witness_t rdsm_conformance_resilient_witness(
    const void *conformanceDescriptor,
    uint32_t index
) {
    return rdsm::abi::conformanceResilientWitness(conformanceDescriptor, index);
}


extern "C" rdsm_generic_signature_t rdsm_type_generic_signature(rdsm_metadata_t metadata) {
    return rdsm::abi::contextGenericSignature(rdsm::abi::typeDescriptor(metadata));
}

extern "C" rdsm_generic_signature_t rdsm_context_generic_signature(const void *contextDescriptor) {
    return rdsm::abi::contextGenericSignature(contextDescriptor);
}

extern "C" rdsm_generic_signature_t rdsm_protocol_requirement_signature(rdsm_protocol_t protocol) {
    return rdsm::abi::protocolRequirementSignature(reinterpret_cast<const ProtocolDescriptor *>(protocol));
}

extern "C" rdsm_generic_signature_t rdsm_extended_existential_requirement_signature(rdsm_metadata_t metadata) {
    return rdsm::abi::extendedExistentialRequirementSignature(metadata);
}

extern "C" rdsm_generic_signature_t rdsm_extended_existential_generalization_signature(rdsm_metadata_t metadata) {
    return rdsm::abi::extendedExistentialGeneralizationSignature(metadata);
}

extern "C" rdsm_generic_signature_t rdsm_conformance_conditional_requirements(const void *conformanceDescriptor) {
    return rdsm::abi::conformanceConditionalRequirements(conformanceDescriptor);
}

extern "C" rdsm_generic_param_t rdsm_generic_param(rdsm_generic_signature_t signature, uint32_t index) {
    return rdsm::abi::genericParam(signature, index);
}

extern "C" rdsm_generic_requirement_t rdsm_generic_requirement(rdsm_generic_signature_t signature, uint32_t index) {
    return rdsm::abi::genericRequirement(signature, index);
}


extern "C" uint32_t rdsm_type_num_generic_arguments(rdsm_metadata_t metadata) {
    return rdsm::abi::typeNumGenericArguments(metadata);
}

extern "C" rdsm_generic_argument_t rdsm_type_generic_argument(rdsm_metadata_t metadata, uint32_t index) {
    return rdsm::abi::typeGenericArgument(metadata, index);
}

extern "C" rdsm_generic_argument_t rdsm_extended_existential_generalization_argument(
    rdsm_metadata_t metadata,
    uint32_t index
) {
    return rdsm::abi::extendedExistentialGeneralizationArgument(metadata, index);
}


extern "C" rdsm_context_detail_t rdsm_context_detail(const void *descriptor) {
    return rdsm::abi::contextDetail(descriptor);
}

#endif  // defined(__LP64__)
