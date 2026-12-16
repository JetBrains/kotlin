#if defined(__LP64__)

#include "rdsm/core.h"
#include "rdsm/conformance.h"

#include "Reflecting/AbiReaders.h"
#include "Fabricating/Allocator.h"
#include "Fabricating/ConformanceBuilder.h"
#include "Fabricating/Registry.h"
#include <rdsm/object.hpp>

#include <vector>
using namespace swift;

extern "C" rdsm_conformance_builder_t rdsm_conformance_builder_create(rdsm_metadata_t type, rdsm_protocol_t proto) {
    const void *targetDescriptor = rdsm::abi::conformingTypeDescriptor(type);
    auto *protocol = reinterpret_cast<const ProtocolDescriptor *>(proto);
    return static_cast<rdsm_conformance_builder_t>(
        rdsm::newObject<rdsm::ConformanceBuilder>(targetDescriptor, protocol)
    );
}

extern "C" void rdsm_conformance_builder_copy_from(rdsm_conformance_builder_t conf, const void *donorWitnessTable) {
    auto *builder = rdsm::stateOf<rdsm::ConformanceBuilder>(conf);
    builder->setDonorWitnessTable(reinterpret_cast<const WitnessTable *>(donorWitnessTable));
}

extern "C" void rdsm_conformance_builder_set_witness(
    rdsm_conformance_builder_t conf,
    uint32_t requirementIndex,
    const void *impl
) {
    auto *builder = rdsm::stateOf<rdsm::ConformanceBuilder>(conf);
    builder->setWitnessOverride(requirementIndex, impl);
}

extern "C" void rdsm_conformance_builder_set_associated_type(
    rdsm_conformance_builder_t conf,
    uint32_t requirementIndex,
    rdsm_metadata_t binding
) {
    auto *builder = rdsm::stateOf<rdsm::ConformanceBuilder>(conf);
    builder->setAssociatedType(requirementIndex, binding);
}

extern "C" void rdsm_conformance_builder_set_associated_conformance(
    rdsm_conformance_builder_t conf,
    uint32_t requirementIndex,
    const void *witnessTable
) {
    auto *builder = rdsm::stateOf<rdsm::ConformanceBuilder>(conf);
    builder->setAssociatedConformance(requirementIndex, witnessTable);
}

extern "C" void rdsm_conformance_builder_add_conditional_requirement(
    rdsm_conformance_builder_t conf,
    rdsm_protocol_t constraintProtocol,
    uint16_t paramIndex
) {
    auto *builder = rdsm::stateOf<rdsm::ConformanceBuilder>(conf);
    builder->addConditionalRequirement(reinterpret_cast<const ProtocolDescriptor *>(constraintProtocol), paramIndex);
}

extern "C" bool rdsm_conformance_builder_validate(rdsm_conformance_builder_t conf, rdsm_error_t *error) {
    return rdsm::report(rdsm::stateOf<rdsm::ConformanceBuilder>(conf)->validate(), error);
}

extern "C" void rdsm_conformance_builder_commit(
    rdsm_conformance_builder_t conf,
    rdsm_allocator_t allocator,
    rdsm_error_t *out
) {
    rdsm::report(rdsm::stateOf<rdsm::ConformanceBuilder>(conf)->commit(rdsm::resolveAllocator(allocator)), out);
}

extern "C" void rdsm_registry_flush(void) {
    rdsm::Registry::shared().flush();
}

extern "C" void rdsm_conformance_builder_commit_batch(
    rdsm_conformance_builder_t *builders,
    size_t count,
    rdsm_allocator_t allocator,
    rdsm_error_t *errors,
    uint64_t *flushesPerformed
) {
    rdsm::Allocator& target = rdsm::resolveAllocator(allocator);
    std::vector<rdsm::Registry::BatchItem> items;
    items.reserve(count);
    for (size_t i = 0; i < count; ++i) {
        auto *builder = rdsm::stateOf<rdsm::ConformanceBuilder>(builders[i]);
        items.push_back(builder->asBatchItem(target));
    }

    rdsm::Registry::BatchResult result = rdsm::Registry::shared().commitBatch(items);
    if (errors) {
        for (size_t i = 0; i < count; ++i)
            rdsm::report(result.statuses[i], &errors[i]);
    }
    if (flushesPerformed)
        *flushesPerformed = result.flushCountAfter - result.flushCountBefore;
}

extern "C" void rdsm_registry_set_auto_flush(bool enabled) {
    rdsm::Registry::shared().setAutoFlush(enabled);
}

#endif  // defined(__LP64__)
