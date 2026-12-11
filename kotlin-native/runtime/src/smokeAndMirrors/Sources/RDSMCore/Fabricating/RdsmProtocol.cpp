#if defined(__LP64__)

#include "rdsm/core.h"
#include "rdsm/protocol.h"

#include "Reflecting/AbiReaders.h"
#include "Fabricating/Allocator.h"
#include "Fabricating/FabricatedModule.h"
#include "Fabricating/ProtocolBuilder.h"
#include <rdsm/object.hpp>
using namespace swift;

extern "C" rdsm_protocol_builder_t rdsm_protocol_builder_create(const char *name, const char *module) {
    return static_cast<rdsm_protocol_builder_t>(rdsm::newObject<rdsm::ProtocolBuilder>(
        rdsm::view(name),
        rdsm::moduleOrCaller(module, __builtin_return_address(0))
    ));
}

extern "C" void rdsm_protocol_builder_set_parent_type(rdsm_protocol_builder_t builder, rdsm_metadata_t parentType) {
    rdsm::stateOf<rdsm::ProtocolBuilder>(builder)->setParentContext(parentType);
}

extern "C" void rdsm_protocol_builder_refine(rdsm_protocol_builder_t builder, rdsm_protocol_t base) {
    rdsm::stateOf<rdsm::ProtocolBuilder>(builder)->refine(base);
}

extern "C" uint32_t rdsm_protocol_builder_add_associated_type(rdsm_protocol_builder_t builder, const char *name) {
    return rdsm::stateOf<rdsm::ProtocolBuilder>(builder)->addAssociatedType(rdsm::view(name));
}

extern "C" uint32_t rdsm_protocol_builder_add_requirement(
    rdsm_protocol_builder_t builder,
    uint32_t kind,
    bool isInstance
) {
    auto *b = rdsm::stateOf<rdsm::ProtocolBuilder>(builder);
    b->addRequirement(kind, isInstance);
    // Member slots follow every base slot, so this index holds only while refine() calls come first.
    return static_cast<uint32_t>(b->stagedRequirementCount()) - 1;
}

extern "C" bool rdsm_protocol_builder_validate(rdsm_protocol_builder_t builder, rdsm_error_t *error) {
    return rdsm::report(rdsm::stateOf<rdsm::ProtocolBuilder>(builder)->validate(), error);
}

extern "C" rdsm_protocol_t rdsm_protocol_builder_commit(
    rdsm_protocol_builder_t builder,
    rdsm_allocator_t allocator,
    rdsm_error_t *error
) {
    rdsm::Status status;
    const void *descriptor =
        rdsm::stateOf<rdsm::ProtocolBuilder>(builder)->commit(rdsm::resolveAllocator(allocator), &status);
    rdsm::report(status, error);
    return descriptor;
}

extern "C" rdsm_metadata_t rdsm_protocol_existential_metadata(
    rdsm_protocol_t protocol,
    bool classConstrained,
    rdsm_error_t *error
) {
    rdsm::Status status;
    const void *metadata = rdsm::existentialTypeMetadata(protocol, classConstrained, &status);
    rdsm::report(status, error);
    return metadata;
}

extern "C" bool rdsm_protocol_conform(
    rdsm_metadata_t type,
    rdsm_protocol_t protocol,
    rdsm_allocator_t allocator,
    rdsm_error_t *error
) {
    const void *targetDescriptor = rdsm::abi::conformingTypeDescriptor(type);
    return rdsm::report(
        rdsm::attachEmptyConformance(type, targetDescriptor, protocol, rdsm::resolveAllocator(allocator)),
        error
    );
}

extern "C" bool rdsm_protocol_conform_witnessed(
    rdsm_metadata_t type,
    rdsm_protocol_t protocol,
    const rdsm_fabricated_witness_t *witnesses,
    size_t witnessCount,
    const rdsm_fabricated_associated_type_t *associatedTypes,
    size_t associatedTypeCount,
    rdsm_allocator_t allocator,
    rdsm_error_t *error
) {
    const void *targetDescriptor = rdsm::abi::conformingTypeDescriptor(type);
    // The C structs mirror their rdsm:: counterparts field for field, keeping rdsm/protocol.h free of C++.
    static_assert(
        sizeof(rdsm_fabricated_witness_t) == sizeof(rdsm::FabricatedWitness),
        "the C witness struct must mirror rdsm::FabricatedWitness"
    );
    static_assert(
        sizeof(rdsm_fabricated_associated_type_t) == sizeof(rdsm::FabricatedAssociatedType),
        "the C associated-type struct must mirror rdsm::FabricatedAssociatedType"
    );
    return rdsm::report(
        rdsm::attachConformance(
            type,
            targetDescriptor,
            protocol,
            reinterpret_cast<const rdsm::FabricatedWitness *>(witnesses),
            witnessCount,
            reinterpret_cast<const rdsm::FabricatedAssociatedType *>(associatedTypes),
            associatedTypeCount,
            rdsm::resolveAllocator(allocator)
        ),
        error
    );
}

#endif  // defined(__LP64__)
