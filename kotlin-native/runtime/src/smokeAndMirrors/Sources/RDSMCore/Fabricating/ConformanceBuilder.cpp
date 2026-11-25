// Byte offsets follow TargetProtocolConformanceDescriptor (Metadata.h:2812-3051).

#if defined(__LP64__)

#include "Fabricating/ConformanceBuilder.h"
#include "rdsm/internal.h"

#include "Reflecting/AbiReaders.h"
#include "Fabricating/Allocator.h"
#include "Fabricating/ConformanceLayout.h"
#include "Fabricating/Trampoline.h"

#include <cassert>

using namespace swift;

namespace rdsm {

namespace {

// TargetGenericWitnessTable (Metadata.h:2676-2715).
struct RawGenericWitnessTable {
    uint16_t witnessTableSizeInWords;
    uint16_t privateSizeInWordsAndRequiresInstantiation;
    int32_t instantiator;  // RD fn, nullable -> the shared no-op instantiator
    int32_t privateData;   // RD -> zeroed NumGenericMetadataPrivateDataWords cell
};
static_assert(sizeof(RawGenericWitnessTable) == 12, "generic witness table is 12 bytes");

/// The mangling of depth-0 generic parameter `index`: `x`, `q_`, or `q0_` (vendored Demangler.cpp:1118, 2872-2885).
const char *mangledDepth0ParamName(Allocator& allocator, uint16_t index) {
    switch (index) {
    case 0: return allocator.emitCString("x");
    case 1: return allocator.emitCString("q_");
    case 2: return allocator.emitCString("q0_");
    default: return nullptr;
    }
}

} // namespace

/// The instantiator of every conditional conformance to an empty protocol.
/// The pattern's one word, the descriptor, is already correct, so there is nothing to do.
extern "C" void rdsm_conformance_empty_instantiator(WitnessTable *, const Metadata *, const void *const *) {}

ConformanceBuilder::ConformanceBuilder(const void *targetDescriptor, const ProtocolDescriptor *protocol)
    : targetDescriptor_(targetDescriptor), protocol_(protocol) {}

void ConformanceBuilder::setDonorWitnessTable(const WitnessTable *donor) {
    donorWT_ = donor;
}

void ConformanceBuilder::addConditionalRequirement(const ProtocolDescriptor *constraintProtocol, uint16_t paramIndex) {
    conditionalRequirements_.push_back(ConditionalRequirement{constraintProtocol, paramIndex});
}

void ConformanceBuilder::setWitnessOverride(uint32_t requirementIndex, const void *impl) {
    for (WitnessOverride& existing : witnessOverrides_) {
        if (existing.requirementIndex == requirementIndex) {
            existing.impl = impl;
            return;
        }
    }
    witnessOverrides_.push_back(WitnessOverride{requirementIndex, impl});
}

void ConformanceBuilder::setAssociatedType(uint32_t requirementIndex, const void *typeMetadata) {
    for (AssociatedBinding& existing : associatedTypes_) {
        if (existing.requirementIndex == requirementIndex) {
            existing.value = typeMetadata;
            return;
        }
    }
    associatedTypes_.push_back(AssociatedBinding{requirementIndex, typeMetadata});
}

void ConformanceBuilder::setAssociatedConformance(uint32_t requirementIndex, const void *witnessTable) {
    for (AssociatedBinding& existing : associatedConformances_) {
        if (existing.requirementIndex == requirementIndex) {
            existing.value = witnessTable;
            return;
        }
    }
    associatedConformances_.push_back(AssociatedBinding{requirementIndex, witnessTable});
}

const void *ConformanceBuilder::bindingFor(const std::vector<AssociatedBinding>& bindings, uint32_t requirementIndex) {
    for (const AssociatedBinding& b : bindings) {
        if (b.requirementIndex == requirementIndex)
            return b.value;
    }
    return nullptr;
}

const void *ConformanceBuilder::overrideFor(uint32_t requirementIndex) const {
    for (const WitnessOverride& o : witnessOverrides_) {
        if (o.requirementIndex == requirementIndex)
            return o.impl;
    }
    return nullptr;
}

Status ConformanceBuilder::validate() const {
    Status status = validateShape();
    if (status.ok() && Registry::shared().hasCommitted(targetDescriptor_, protocol_))
        return Status{Registry::kAlreadyCommitted, RDSM_ERRORS_CONFORMANCE + 29};
    return status;
}

Status ConformanceBuilder::validateShape() const {
    if (!targetDescriptor_) {
        return Status{
            "the type is not a class, struct, or enum with a context descriptor",
            RDSM_ERRORS_CONFORMANCE + 1
        };
    }
    if (!protocol_) {
        return Status{"null protocol descriptor", RDSM_ERRORS_CONFORMANCE + 2};
    }

    // With conditional requirements, the donor is ignored.
    if (!conditionalRequirements_.empty()) {
        // The generic witness table's Instantiator is reached through a veneer, and write() cannot report a
        // failure.
        if (!TrampolinePool::available()) {
            return Status{
                "conditional conformances require trampolines, "
                "which this build cannot make",
                RDSM_ERRORS_CONFORMANCE + 3
            };
        }
        if (!witnessOverrides_.empty()) {
            return Status{
                "explicit witnesses cannot be combined with conditional "
                "requirements",
                RDSM_ERRORS_CONFORMANCE + 4
            };
        }
        if (!associatedTypes_.empty() || !associatedConformances_.empty()) {
            return Status{
                "associated-type and associated-conformance bindings "
                "cannot be combined with conditional requirements",
                RDSM_ERRORS_CONFORMANCE + 5
            };
        }
        if (abi::protocolNumRequirements(protocol_) != 0) {
            return Status{
                "a conditional conformance is supported only to a "
                "empty protocol, and this protocol has requirements",
                RDSM_ERRORS_CONFORMANCE + 6
            };
        }
        for (const ConditionalRequirement& cr : conditionalRequirements_) {
            if (!cr.protocol) {
                return Status{"a conditional requirement's protocol is null", RDSM_ERRORS_CONFORMANCE + 7};
            }
            if (cr.paramIndex > 2) {
                return Status{
                    "a conditional requirement's paramIndex "
                    "must be 0, 1, or 2",
                    RDSM_ERRORS_CONFORMANCE + 8
                };
            }
        }
        return Status{};
    }

    uint32_t numReq = abi::protocolNumRequirements(protocol_);

    // An override past the table would corrupt the next allocation.
    llvm::ArrayRef<ProtocolRequirement> requirements = protocol_->getRequirements();
    for (const WitnessOverride& o : witnessOverrides_) {
        if (o.requirementIndex >= numReq) {
            return Status{"a witness index is past the protocol's last requirement", RDSM_ERRORS_CONFORMANCE + 9};
        }
        if (!o.impl) {
            return Status{"a witness implementation is null", RDSM_ERRORS_CONFORMANCE + 10};
        }
        // isFunctionImpl admits callee-allocated coroutines, whose slots hold data records.
        ProtocolRequirementFlags flags = requirements[o.requirementIndex].Flags;
        if (!flags.isFunctionImpl() || flags.isData()) {
            return Status{
                "a witness is set for an associated type, associated conformance, async or callee-allocated coroutine "
                "requirement",
                RDSM_ERRORS_CONFORMANCE + 11
            };
        }
    }
    for (const AssociatedBinding& b : associatedTypes_) {
        if (b.requirementIndex >= numReq) {
            return Status{
                "an associated-type index is past the protocol's last requirement",
                RDSM_ERRORS_CONFORMANCE + 12
            };
        }
        if (!b.value) {
            return Status{"an associated-type binding is null", RDSM_ERRORS_CONFORMANCE + 13};
        }
        if (requirements[b.requirementIndex].Flags.getKind() !=
            ProtocolRequirementFlags::Kind::AssociatedTypeAccessFunction) {
            return Status{
                "an associated-type binding names a requirement that is "
                "not an associated type",
                RDSM_ERRORS_CONFORMANCE + 14
            };
        }
    }
    for (const AssociatedBinding& b : associatedConformances_) {
        if (b.requirementIndex >= numReq) {
            return Status{
                "an associated-conformance index is past the protocol's "
                "last requirement",
                RDSM_ERRORS_CONFORMANCE + 15
            };
        }
        if (!b.value) {
            return Status{"an associated-conformance binding is null", RDSM_ERRORS_CONFORMANCE + 16};
        }
        if (requirements[b.requirementIndex].Flags.getKind() !=
            ProtocolRequirementFlags::Kind::AssociatedConformanceAccessFunction) {
            return Status{
                "an associated-conformance binding names a requirement "
                "that is not an associated conformance",
                RDSM_ERRORS_CONFORMANCE + 17
            };
        }
    }

    // With no donor, every slot must be covered: a hole is a null witness that the first call branches through.
    if (!donorWT_) {
        if (witnessOverrides_.empty() && associatedTypes_.empty() && associatedConformances_.empty() && numReq > 0) {
            return Status{
                "set a donor witness table, or a witness for every requirement",
                RDSM_ERRORS_CONFORMANCE + 18
            };
        }
        for (uint32_t i = 0; i < numReq; ++i) {
            ProtocolRequirementFlags flags = requirements[i].Flags;
            switch (flags.getKind()) {
            case ProtocolRequirementFlags::Kind::AssociatedTypeAccessFunction:
                if (!bindingFor(associatedTypes_, i)) {
                    return Status{"without a donor, every associated type must be bound", RDSM_ERRORS_CONFORMANCE + 19};
                }
                continue;
            case ProtocolRequirementFlags::Kind::AssociatedConformanceAccessFunction:
                if (!bindingFor(associatedConformances_, i)) {
                    return Status{
                        "without a donor, every associated conformance "
                        "must be bound",
                        RDSM_ERRORS_CONFORMANCE + 20
                    };
                }
                continue;
            case ProtocolRequirementFlags::Kind::BaseProtocol:
                return Status{"a refining protocol needs a donor witness table", RDSM_ERRORS_CONFORMANCE + 21};
            default: break;
            }
            if (flags.isData()) {
                // Async and callee-allocated coroutine slots hold data records that no explicit
                // witness can supply.
                return Status{
                    "without a donor, an async or callee-allocated coroutine requirement cannot be witnessed",
                    RDSM_ERRORS_CONFORMANCE + 22
                };
            }
            if (!overrideFor(i)) {
                return Status{"without a donor, every requirement needs a witness", RDSM_ERRORS_CONFORMANCE + 23};
            }
        }
        return Status{};
    }

    const void *donorConfDesc = abi::conformanceDescriptorOf(donorWT_);
    if (!donorConfDesc) {
        return Status{
            "donor witness table has no "
            "conformance descriptor at word 0",
            RDSM_ERRORS_CONFORMANCE + 24
        };
    }

    abi::ConformanceInfo info = abi::conformanceInfo(donorConfDesc);

    if (info.protocol != protocol_) {
        return Status{"the donor conformance is to a different protocol", RDSM_ERRORS_CONFORMANCE + 25};
    }
    // The copy starts at word 0, so it leaves behind the tables the runtime stores before the table.
    if (info.witnessTablePrivateSize != 0) {
        return Status{
            "the donor conformance's conditional requirements have witness tables, which a copy leaves behind",
            RDSM_ERRORS_CONFORMANCE + 26
        };
    }
    // A pattern the runtime instantiates may hold slots that only instantiation fills.
    if (static_cast<const void *>(donorWT_) == info.witnessTablePattern &&
        abi::conformanceNeedsInstantiation(donorConfDesc)) {
        return Status{
            "the donor table is a pattern the runtime has yet to complete; pass the table the runtime returns",
            RDSM_ERRORS_CONFORMANCE + 31
        };
    }

    return Status{};
}

size_t ConformanceBuilder::emissionBound() const {
    return headroom::kBase +
        (abi::protocolNumRequirements(protocol_) + conditionalRequirements_.size()) * headroom::kPerMember;
}

const void *ConformanceBuilder::write(Allocator& allocator, Status& status) const {
    if (!conditionalRequirements_.empty())
        return writeConditional(allocator, status);
    return writeFixedTable(allocator);
}

const void *ConformanceBuilder::writeFixedTable(Allocator& allocator) const {

    uint32_t numReq = abi::protocolNumRequirements(protocol_);
    size_t wtWords = 1 + static_cast<size_t>(numReq); // word 0 is the descriptor (MetadataValues.h:1812)

    auto *wtCopy = static_cast<const void **>(allocator.allocate(wtWords * sizeof(void *), alignof(void *)));

    // Null when every slot is explicit; validate() guarantees it is never indexed then.
    auto *donorWords = reinterpret_cast<const void *const *>(donorWT_);
    llvm::ArrayRef<ProtocolRequirement> requirements = protocol_->getRequirements();
    for (uint32_t i = 0; i < numReq; ++i) {
        ProtocolRequirementFlags flags = requirements[i].Flags;
        if (const void *assocMeta = bindingFor(associatedTypes_, i)) {
            initWitnessSlot(&wtCopy[1 + i], assocMeta, flags);
        } else if (const void *assocWT = bindingFor(associatedConformances_, i)) {
            initWitnessSlot(&wtCopy[1 + i], assocWT, flags);
        } else if (const void *impl = overrideFor(i)) {
            initWitnessSlot(&wtCopy[1 + i], impl, flags);
        } else {
            // validate() requires a donor for every slot without a witness.
            copyWitnessSlot(&wtCopy[1 + i], &donorWords[1 + i], flags);
        }
    }

    auto *desc = allocator.emit<RawConformanceDescriptor>();
    initConformanceSlot(&wtCopy[0], desc);
    // A fabricated descriptor is never conditional, resilient, or generic. The retroactive bit only aids conflict
    // diagnostics, so it stays unset.
    fillConformanceDescriptor(desc, allocator, protocol_, targetDescriptor_, wtCopy, ConformanceFlags());
    return desc;
}

const void *ConformanceBuilder::writeConditional(Allocator& allocator, Status& status) const {

    // The pattern is one word, the descriptor, which is right for every instantiation of an empty protocol.
    auto *wtPattern = static_cast<const void **>(allocator.allocate(sizeof(void *), alignof(void *)));

    size_t numCond = conditionalRequirements_.size();
    size_t totalBytes = sizeof(RawConformanceDescriptor) + numCond * sizeof(RawGenericRequirementDescriptor) +
        sizeof(RawGenericWitnessTable);
    auto *raw = static_cast<unsigned char *>(allocator.allocate(totalBytes, alignof(RawConformanceDescriptor)));
    auto *desc = reinterpret_cast<RawConformanceDescriptor *>(raw);
    auto *condReqs = reinterpret_cast<RawGenericRequirementDescriptor *>(raw + sizeof(RawConformanceDescriptor));
    auto *gwt = reinterpret_cast<RawGenericWitnessTable *>(
        raw + sizeof(RawConformanceDescriptor) + numCond * sizeof(RawGenericRequirementDescriptor)
    );
    // The conditional requirements follow the 16-byte header, then the generic witness table
    // (Metadata.h:2819-2828).

    wtPattern[0] = desc;

    fillConformanceDescriptor(
        desc,
        allocator,
        protocol_,
        targetDescriptor_,
        wtPattern,
        ConformanceFlags()
            .withNumConditionalRequirements(static_cast<unsigned>(numCond))
            .withHasGenericWitnessTable(true)
    );

    for (size_t i = 0; i < numCond; ++i) {
        const ConditionalRequirement& cr = conditionalRequirements_[i];
        GenericRequirementFlags reqFlags(
            GenericRequirementKind::Protocol,
            /*hasKeyArgument*/ true,
            /*isPackRequirement*/ false,
            /*isValueRequirement*/ false
        );
        condReqs[i].flags = reqFlags.getIntValue();
        const char *paramName = mangledDepth0ParamName(allocator, cr.paramIndex);
        condReqs[i].param = Allocator::relativeDirect(&condReqs[i].param, paramName);
        const void **constraintCell = allocator.emitDescriptorCell(cr.protocol);
        condReqs[i].protocolRef = Allocator::relativeIndirectable(&condReqs[i].protocolRef, constraintCell);
    }

    gwt->witnessTableSizeInWords = 1;
    // No private words, and requiresInstantiation, which the compiler always sets for a generic witness table.
    gwt->privateSizeInWordsAndRequiresInstantiation = 1;
    const void *instantiatorTarget = allocator.reachableCode(
        &gwt->instantiator,
        reinterpret_cast<const void *>(&rdsm_conformance_empty_instantiator),
        status
    );
    if (!instantiatorTarget)
        return nullptr;
    gwt->instantiator = Allocator::relativeDirect(&gwt->instantiator, instantiatorTarget);
    void *privateData = allocator.allocate(swift::NumGenericMetadataPrivateDataWords * sizeof(void *), alignof(void *));
    gwt->privateData = Allocator::relativeDirect(&gwt->privateData, privateData);

    // The vendored accessors must agree with the offsets computed here.
    [[maybe_unused]] auto *pcd = reinterpret_cast<const ProtocolConformanceDescriptor *>(desc);
    assert(
        reinterpret_cast<const char *>(pcd->getConditionalRequirements().data()) ==
        reinterpret_cast<const char *>(condReqs)
    );
    assert(reinterpret_cast<const char *>(pcd->getGenericWitnessTable()) == reinterpret_cast<const char *>(gwt));

    return desc;
}

Status ConformanceBuilder::commit(Allocator& allocator) {
    return Registry::shared().commit(asBatchItem(allocator));
}

} // namespace rdsm

#endif // defined(__LP64__)
