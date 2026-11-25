// The target is a type context descriptor, referenced through a cell, so it may live in any allocator.

#ifndef RDSM_CORE_CONFORMANCE_BUILDER_H
#define RDSM_CORE_CONFORMANCE_BUILDER_H

#include "Fabricating/Allocator.h"

#include "Fabricating/Registry.h"

#include "Util/VendoredABI.h"

#include <vector>

namespace rdsm {

/// A builder for one (target, protocol) conformance. Setting a slot twice keeps the later value.
class ConformanceBuilder {
  public:
    /// Either argument may be null; validate() then fails.
    ConformanceBuilder(const void *targetDescriptor, const swift::ProtocolDescriptor *protocol);

    void setDonorWitnessTable(const swift::WitnessTable *donor);

    void setWitnessOverride(uint32_t requirementIndex, const void *impl);

    void setAssociatedType(uint32_t requirementIndex, const void *typeMetadata);

    void setAssociatedConformance(uint32_t requirementIndex, const void *witnessTable);

    void addConditionalRequirement(const swift::ProtocolDescriptor *constraintProtocol, uint16_t paramIndex = 0);

    Status validate() const;

    Status commit(Allocator& allocator);

    Registry::BatchItem asBatchItem(Allocator& allocator) {
        return Registry::BatchItem{
            targetDescriptor_,
            protocol_,
            &allocator,
            // The registry calls this under its lock, and checks the pair itself.
            [this] { return validateShape(); },
            [this] { return emissionBound(); },
            [this, &allocator](Status& status) { return write(allocator, status); }
        };
    }

  private:
    Status validateShape() const;

    struct ConditionalRequirement {
        const swift::ProtocolDescriptor *protocol;
        uint16_t paramIndex;
    };

    struct WitnessOverride {
        uint32_t requirementIndex;
        const void *impl;
    };

    struct AssociatedBinding {
        uint32_t requirementIndex;
        const void *value;
    };

    const void *targetDescriptor_;
    const swift::ProtocolDescriptor *protocol_;
    const swift::WitnessTable *donorWT_ = nullptr;
    std::vector<ConditionalRequirement> conditionalRequirements_;
    std::vector<WitnessOverride> witnessOverrides_;
    std::vector<AssociatedBinding> associatedTypes_;
    std::vector<AssociatedBinding> associatedConformances_;

    const void *overrideFor(uint32_t requirementIndex) const;

    static const void *bindingFor(const std::vector<AssociatedBinding>& bindings, uint32_t requirementIndex);

    /// What write() adds to a reservation; valid only after a successful validate().
    size_t emissionBound() const;

    /// Runs under the registry's lock. Returns the descriptor, or NULL with `status` set.
    const void *write(Allocator& allocator, Status& status) const;

    const void *writeFixedTable(Allocator& allocator) const;
    const void *writeConditional(Allocator& allocator, Status& status) const;
};

} // namespace rdsm

#endif // RDSM_CORE_CONFORMANCE_BUILDER_H
