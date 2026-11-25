#ifndef RDSM_CORE_PROTOCOL_BUILDER_H
#define RDSM_CORE_PROTOCOL_BUILDER_H

#include "Fabricating/Allocator.h"
#include "Fabricating/FabricatedModule.h"

#include <string>
#include <string_view>
#include <vector>

namespace rdsm {

/// Fabricates one protocol. Stage refinements, then associated types, then requirements.
class ProtocolBuilder {
  public:
    /// `module` is never empty; the C surface resolves the default first.
    ProtocolBuilder(std::string_view name, std::string_view module);

    void setParentContext(const void *parentTypeMetadata);

    void refine(const void *baseProtocol);

    /// `kind` is a ProtocolRequirementFlags::Kind. Base slots come first, matching the requirement signature.
    void addRequirement(uint32_t kind, bool isInstance);

    /// Associated-type slots follow the base slots and precede the members, in AssociatedTypeNames order.
    uint32_t addAssociatedType(std::string_view name);

    size_t stagedRequirementCount() const { return bases_.size() + associatedTypes_.size() + members_.size(); }

    Status validate() const;

    /// A name committed before returns the protocol already built, whatever this builder staged.
    const void *commit(Allocator& allocator, Status *out);

  private:
    struct MemberRequirement {
        uint32_t kind;
        bool isInstance;
    };

    std::string name_;
    std::string module_;
    const void *parentContext_ = nullptr;
    std::vector<const void *> bases_;
    std::vector<std::string> associatedTypes_;
    std::vector<MemberRequirement> members_;
    bool orderViolation_ = false;
};

struct FabricatedWitness {
    /// Witness-table word `1 + requirementIndex`.
    uint32_t requirementIndex;
    const void *implementation;
};

struct FabricatedAssociatedType {
    /// The value addAssociatedType returned.
    uint32_t requirementIndex;
    const void *typeMetadata;
};

const void *existentialTypeMetadata(const void *protocol, bool classConstrained, Status *out);

/// Attaches `typeMetadata` to `emptyProtocol`, filling each base slot from its own conformance to that base.
Status attachEmptyConformance(
    const void *typeMetadata,
    const void *typeDescriptor,
    const void *emptyProtocol,
    Allocator& allocator
);

/// The form of attachEmptyConformance for a protocol with members, filled from `witnesses` and `associatedTypes`.
/// Every member and associated-type slot must be covered; an unfilled slot would branch to zero.
Status attachConformance(
    const void *typeMetadata,
    const void *typeDescriptor,
    const void *protocol,
    const FabricatedWitness *witnesses,
    size_t witnessCount,
    const FabricatedAssociatedType *associatedTypes,
    size_t associatedTypeCount,
    Allocator& allocator
);

} // namespace rdsm
#endif // RDSM_CORE_PROTOCOL_BUILDER_H
