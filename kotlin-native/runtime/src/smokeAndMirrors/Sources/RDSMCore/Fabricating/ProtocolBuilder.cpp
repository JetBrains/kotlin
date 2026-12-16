#if defined(__LP64__)

#include "Fabricating/ProtocolBuilder.h"
#include "rdsm/internal.h"

#include "Fabricating/FabricatedModule.h" // module descriptors + naming

#include "Reflecting/AbiReaders.h"
#include "Fabricating/Allocator.h"
#include "Fabricating/ConformanceLayout.h"
#include "Fabricating/Registry.h"

#include "Util/VendoredABI.h"

#include <cassert>
#include <cstdint>
#include <mutex>
#include <unordered_set>
#include <vector>

using namespace swift;

namespace rdsm {

// Declared here because swift/Runtime/Metadata.h pulls in stdlib-internal headers. Neither is swiftcall.
namespace swiftrt {

// Metadata.h:978-981. A ProtocolRecord is one 4-byte relative pointer (Metadata.h:2767-2776).
extern "C" void swift_registerProtocols(const void *begin, const void *end);

// swift_getExistentialTypeMetadata (Metadata.h:827-835).
extern "C" const void *swift_getExistentialTypeMetadata(
    ProtocolClassConstraint classConstraint,
    const void *superclassConstraint,
    size_t numProtocols,
    const ProtocolDescriptorRef *protocols
);

} // namespace swiftrt

// Byte-layout mirrors, since the vendored types cannot be copied. A non-generic protocol descriptor is 24 bytes:
//
//   +0 Flags, +4 Parent (RI), +8 Name, +12 NumRequirementsInSignature, +16 NumRequirements, +20 AssociatedTypeNames
//
// Then, in TrailingObjects order (Metadata.h:3311-3314), the requirement signature, one `x: Base` entry per
// refinement, and the requirement array, whose base-protocol slot i takes its protocol from signature entry i.

namespace {

// TargetProtocolDescriptor's non-generic base (Metadata.h:3341-3355).
struct RawProtocolDescriptorBase {
    uint32_t flags;                      // ContextDescriptorFlags            @0
    int32_t parent;                      // RI(direct) -> module descriptor   @4
    int32_t name;                        // RD -> allocator C string              @8
    uint32_t numRequirementsInSignature; // @12
    uint32_t numRequirements;            // @16
    int32_t associatedTypeNames;         // RD, nullable; null here         @20
};
static_assert(sizeof(RawProtocolDescriptorBase) == 24, "protocol descriptor base is 24 bytes (Metadata.h:3341-3355)");

// TargetProtocolRequirement (Metadata.h:1825-1842): a requirement-array entry.
struct RawProtocolRequirement {
    uint32_t flags;      // ProtocolRequirementFlags (Kind::BaseProtocol here)
    int32_t defaultImpl; // RD, nullable; null (no default impl on a BaseProtocol slot)
};
static_assert(sizeof(RawProtocolRequirement) == 8, "protocol requirement is 8 bytes");

// TargetProtocolRecord (Metadata.h:2767-2776), as swift_registerProtocols takes them.
struct RawProtocolRecord {
    int32_t protocolRef; // RI(direct) -> the protocol descriptor
};
static_assert(sizeof(RawProtocolRecord) == 4, "protocol record is 4 bytes");

std::mutex& protocolCacheMutex() {
    static std::mutex m;
    return m;
}

std::unordered_set<std::string>& protocolCache() {
    static std::unordered_set<std::string> cache;
    return cache;
}

// `slots` holds one value per requirement, in the protocol's order.
const void *writeFabricatedConformance(
    const void *targetDescriptor,
    const ProtocolDescriptor *proto,
    const std::vector<const void *>& slots,
    Allocator& allocator
) {

    size_t wtWords = 1 + slots.size(); // word 0 = descriptor
    auto *wtCopy = static_cast<const void **>(allocator.allocate(wtWords * sizeof(void *), alignof(void *)));
    llvm::ArrayRef<ProtocolRequirement> requirements = proto->getRequirements();
    for (size_t i = 0; i < slots.size(); ++i)
        initWitnessSlot(&wtCopy[1 + i], slots[i], requirements[i].Flags);

    auto *desc = allocator.emit<RawConformanceDescriptor>();
    initConformanceSlot(&wtCopy[0], desc);
    fillConformanceDescriptor(desc, allocator, proto, targetDescriptor, wtCopy, ConformanceFlags());
    return desc;
}

} // namespace


ProtocolBuilder::ProtocolBuilder(std::string_view name, std::string_view module) : name_(name), module_(module) {}

void ProtocolBuilder::setParentContext(const void *parentTypeMetadata) {
    parentContext_ = parentTypeMetadata;
}

void ProtocolBuilder::refine(const void *baseProtocol) {
    if (!associatedTypes_.empty() || !members_.empty())
        orderViolation_ = true;
    bases_.push_back(baseProtocol);
}

uint32_t ProtocolBuilder::addAssociatedType(std::string_view name) {
    if (!members_.empty())
        orderViolation_ = true;
    associatedTypes_.push_back(std::string(name));
    // Associated-type slots follow every base slot; validate() enforces the order.
    return static_cast<uint32_t>(bases_.size() + associatedTypes_.size()) - 1;
}

void ProtocolBuilder::addRequirement(uint32_t kind, bool isInstance) {
    members_.push_back(MemberRequirement{kind, isInstance});
}

Status ProtocolBuilder::validate() const {
    if (Status s = validateIdentifier(name_, "protocol name must not be empty", RDSM_ERRORS_PROTOCOL + 1); !s.ok())
        return {s.message, s.code};
    ParentChain chain;
    if (Status s = resolveParentChain(parentContext_, module_, chain); !s.ok())
        return {s.message, s.code};
    if (Status s = validateIdentifier(chain.module, "module name must not be empty", RDSM_ERRORS_PROTOCOL + 2); !s.ok())
        return {s.message, s.code};
    if (orderViolation_) {
        return {
            "refinements must come before associated types, and associated types before requirements",
            RDSM_ERRORS_PROTOCOL + 3
        };
    }
    for (const void *base : bases_) {
        if (!base)
            return {"refined base protocol must not be null", RDSM_ERRORS_PROTOCOL + 4};
    }
    for (size_t i = 0; i < associatedTypes_.size(); ++i) {
        Status s =
            validateIdentifier(associatedTypes_[i], "associated type name must not be empty", RDSM_ERRORS_PROTOCOL + 5);
        if (!s.ok())
            return {s.message, s.code};
        for (size_t j = 0; j < i; ++j) {
            if (associatedTypes_[j] == associatedTypes_[i])
                return {"duplicate associated type name", RDSM_ERRORS_PROTOCOL + 6};
        }
    }
    for (const MemberRequirement& member : members_) {
        switch (static_cast<ProtocolRequirementFlags::Kind>(member.kind)) {
        case ProtocolRequirementFlags::Kind::Method:
        case ProtocolRequirementFlags::Kind::Init:
        case ProtocolRequirementFlags::Kind::Getter:
        case ProtocolRequirementFlags::Kind::Setter:
        case ProtocolRequirementFlags::Kind::ReadCoroutine:
        case ProtocolRequirementFlags::Kind::ModifyCoroutine: break;
        case ProtocolRequirementFlags::Kind::BaseProtocol:
            // A base slot's protocol comes from the requirement-signature entry that refine() emits.
            return {"a base protocol is added by refining, not as a requirement", RDSM_ERRORS_PROTOCOL + 7};
        case ProtocolRequirementFlags::Kind::AssociatedTypeAccessFunction:
            return {"an associated type is declared on its own, not as a requirement", RDSM_ERRORS_PROTOCOL + 8};
        case ProtocolRequirementFlags::Kind::AssociatedConformanceAccessFunction:
            return {"constrained associated types are not supported", RDSM_ERRORS_PROTOCOL + 9};
        default: return {"unknown protocol requirement kind", RDSM_ERRORS_PROTOCOL + 10};
        }
    }
    std::lock_guard<std::mutex> lock(protocolCacheMutex());
    if (protocolCache().count(mangledNestedTypeName(chain, name_, 'P')) != 0)
        return {"a protocol with this module and name has already been fabricated", RDSM_ERRORS_PROTOCOL + 30};
    return {};
}

const void *ProtocolBuilder::commit(Allocator& target, Status *out) {
    Status err = validate();
    if (err.message) {
        return failed(err, out);
    }

    ParentChain chain;
    if (Status chainStatus = resolveParentChain(parentContext_, module_, chain); !chainStatus.ok()) {
        return failed(chainStatus, out);
    }

    // One lock covers the build from the cache check to registration.
    std::lock_guard<std::mutex> lock(protocolCacheMutex());
    auto& cache = protocolCache();
    // Keyed by the mangled spelling; the key is never used for a runtime lookup.
    std::string cacheKey = mangledNestedTypeName(chain, name_, 'P');
    if (cache.count(cacheKey) != 0) {
        Status lost{"a protocol with this module and name has already been fabricated", RDSM_ERRORS_PROTOCOL + 31};
        return failed(lost, out);
    }

    auto& allocator = target;

    size_t bound = headroom::kBase + headroom::forString(name_) + headroom::forString(chain.module) +
        (bases_.size() + members_.size()) * headroom::kPerMember;
    for (const std::string& associatedType : associatedTypes_)
        bound += headroom::kPerMember + headroom::forString(associatedType);
    Status room;
    Allocator::Reservation reservation(allocator, bound, room);
    if (!reservation) {
        return failed({room.message, room.code}, out);
    }

    const void *moduleDescriptor =
        chain.parentTypeDescriptor ? nullptr : fabricatedModuleDescriptor(allocator, chain.module);
    const void **parentCell =
        chain.parentTypeDescriptor ? allocator.emitDescriptorCell(chain.parentTypeDescriptor) : nullptr;
    const char *nameCStr = allocator.emitCString(name_);
    // `x` is the mangling of Self, depth 0 index 0 (vendored Demangler.cpp:1118). Every signature entry shares this
    // one string.
    const char *selfParamName = allocator.emitCString("x");

    size_t numBases = bases_.size();
    // The requirement signature lists only the bases; an unconstrained associated type adds nothing to it.
    size_t numAssociated = associatedTypes_.size();
    size_t numMembers = members_.size();
    size_t numRequirements = numBases + numAssociated + numMembers;
    size_t totalBytes = sizeof(RawProtocolDescriptorBase) + numBases * sizeof(RawGenericRequirementDescriptor) +
        numRequirements * sizeof(RawProtocolRequirement);

    auto *raw = static_cast<unsigned char *>(allocator.allocate(totalBytes, alignof(RawProtocolDescriptorBase)));
    auto *base = reinterpret_cast<RawProtocolDescriptorBase *>(raw);
    auto *reqSig = reinterpret_cast<RawGenericRequirementDescriptor *>(raw + sizeof(RawProtocolDescriptorBase));
    auto *reqArr = reinterpret_cast<RawProtocolRequirement *>(
        raw + sizeof(RawProtocolDescriptorBase) + numBases * sizeof(RawGenericRequirementDescriptor)
    );

    ProtocolContextDescriptorFlags protoFlags;
    protoFlags.setIsResilient(false);
    protoFlags.setClassConstraint(ProtocolClassConstraint::Any);
    protoFlags.setSpecialProtocol(SpecialProtocol::None);

    ContextDescriptorFlags ctxFlags(
        ContextDescriptorKind::Protocol,
        /*isGeneric*/ false,
        /*isUnique*/ true,
        /*hasInvertibleProtocols*/ false,
        protoFlags.getOpaqueValue()
    );
    base->flags = ctxFlags.getIntValue();
    base->parent = parentCell ? Allocator::relativeIndirectable(&base->parent, parentCell)
                              : Allocator::relativeDirect(&base->parent, moduleDescriptor);
    base->name = Allocator::relativeDirect(&base->name, nameCStr);
    base->numRequirementsInSignature = static_cast<uint32_t>(numBases);
    base->numRequirements = static_cast<uint32_t>(numRequirements);
    if (associatedTypes_.empty()) {
        base->associatedTypeNames = 0;
    } else {
        // Space-separated, in requirement-array order (Metadata.h:3353-3355).
        std::string joined;
        for (size_t i = 0; i < associatedTypes_.size(); ++i) {
            if (i)
                joined += ' ';
            joined += associatedTypes_[i];
        }
        base->associatedTypeNames =
            Allocator::relativeDirect(&base->associatedTypeNames, allocator.emitCString(joined));
    }

    for (size_t i = 0; i < numBases; ++i) {
        GenericRequirementFlags sigFlags(
            GenericRequirementKind::Protocol,
            /*hasKeyArgument*/ true,
            /*isPackRequirement*/ false,
            /*isValueRequirement*/ false
        );
        reqSig[i].flags = sigFlags.getIntValue();
        reqSig[i].param = Allocator::relativeDirect(&reqSig[i].param, selfParamName);
        const void **baseCell = allocator.emitDescriptorCell(bases_[i]);
        reqSig[i].protocolRef = Allocator::relativeIndirectable(&reqSig[i].protocolRef, baseCell);

        ProtocolRequirementFlags reqFlags(ProtocolRequirementFlags::Kind::BaseProtocol);
        reqArr[i].flags = reqFlags.getIntValue();
        reqArr[i].defaultImpl = 0;
    }

    // An associated-type slot holds only its kind, since the witness is data.
    for (size_t i = 0; i < numAssociated; ++i) {
        ProtocolRequirementFlags reqFlags(ProtocolRequirementFlags::Kind::AssociatedTypeAccessFunction);
        reqArr[numBases + i].flags = reqFlags.getIntValue();
        reqArr[numBases + i].defaultImpl = 0;
    }

    // Member slots have no default implementations: the runtime reads those only for resilient tables.
    for (size_t i = 0; i < numMembers; ++i) {
        const MemberRequirement& member = members_[i];
        ProtocolRequirementFlags reqFlags(static_cast<ProtocolRequirementFlags::Kind>(member.kind));
        reqArr[numBases + numAssociated + i].flags = reqFlags.withIsInstance(member.isInstance).getIntValue();
        reqArr[numBases + numAssociated + i].defaultImpl = 0;
    }

    // The vendored accessors must agree with the offsets computed here.
    [[maybe_unused]] auto *pd = reinterpret_cast<const ProtocolDescriptor *>(base);
    assert(
        reinterpret_cast<const char *>(pd->getRequirementSignature().data()) == reinterpret_cast<const char *>(reqSig)
    );
    assert(reinterpret_cast<const char *>(pd->getRequirements().data()) == reinterpret_cast<const char *>(reqArr));

    auto *record = allocator.emit<RawProtocolRecord>();
    record->protocolRef = Allocator::relativeDirect(&record->protocolRef, base);
    swiftrt::swift_registerProtocols(record, record + 1);
    // Noted after registration, so a sweep never lists what the runtime cannot find yet.
    noteFabricatedProtocolDescriptor(base);

    cache.insert(cacheKey);
    if (out)
        *out = {};
    return base;
}


const void *existentialTypeMetadata(const void *protocol, bool classConstrained, Status *out) {
    if (!protocol) {
        return failed({"protocol descriptor must not be null", RDSM_ERRORS_PROTOCOL + 12}, out);
    }
    auto *proto = reinterpret_cast<const ProtocolDescriptor *>(protocol);
    ProtocolDescriptorRef ref = ProtocolDescriptorRef::forSwift(proto);
    ProtocolClassConstraint constraint =
        classConstrained ? ProtocolClassConstraint::Class : ProtocolClassConstraint::Any;

    const void *metadata = swiftrt::swift_getExistentialTypeMetadata(
        constraint,
        /*superclassConstraint*/ nullptr,
        /*numProtocols*/ 1,
        &ref
    );

    if (out)
        *out = {};
    return metadata;
}


Status attachEmptyConformance(
    const void *typeMetadata,
    const void *typeDescriptor,
    const void *emptyProtocol,
    Allocator& allocator
) {
    return attachConformance(
        typeMetadata,
        typeDescriptor,
        emptyProtocol,
        /*witnesses*/ nullptr,
        /*witnessCount*/ 0,
        /*associatedTypes*/ nullptr,
        /*associatedTypeCount*/ 0,
        allocator
    );
}

Status attachConformance(
    const void *typeMetadata,
    const void *typeDescriptor,
    const void *protocol,
    const FabricatedWitness *witnesses,
    size_t witnessCount,
    const FabricatedAssociatedType *associatedTypes,
    size_t associatedTypeCount,
    Allocator& allocator
) {
    if (!typeDescriptor) {
        return {"the type is not a class, struct, or enum with a context descriptor", RDSM_ERRORS_PROTOCOL + 13};
    }
    if (!protocol) {
        return {"null protocol descriptor", RDSM_ERRORS_PROTOCOL + 14};
    }
    if (!typeMetadata) {
        return {"null target metadata", RDSM_ERRORS_PROTOCOL + 15};
    }

    auto *proto = reinterpret_cast<const ProtocolDescriptor *>(protocol);
    llvm::ArrayRef<GenericRequirementDescriptor> reqSig = proto->getRequirementSignature();
    uint32_t numRequirements = proto->NumRequirements;

    for (size_t i = 0; i < witnessCount; ++i) {
        if (witnesses[i].requirementIndex >= numRequirements) {
            return {"a witness index is past the protocol's last requirement", RDSM_ERRORS_PROTOCOL + 16};
        }
        if (!witnesses[i].implementation) {
            return {"a witness has a null implementation address", RDSM_ERRORS_PROTOCOL + 17};
        }
    }
    for (size_t i = 0; i < associatedTypeCount; ++i) {
        if (associatedTypes[i].requirementIndex >= numRequirements) {
            return {"an associated-type index is past the protocol's last requirement", RDSM_ERRORS_PROTOCOL + 18};
        }
        if (!associatedTypes[i].typeMetadata) {
            return {"an associated-type binding is null", RDSM_ERRORS_PROTOCOL + 19};
        }
        abi::RequirementInfo bound = abi::protocolRequirement(proto, associatedTypes[i].requirementIndex);
        if (bound.kind != static_cast<uint32_t>(ProtocolRequirementFlags::Kind::AssociatedTypeAccessFunction)) {
            return {
                "an associated-type binding names a requirement that is not an associated type",
                RDSM_ERRORS_PROTOCOL + 20
            };
        }
    }

    // Base slot k pairs with signature entry k, read from the array rather than assumed from a count.
    std::vector<const void *> slots;
    slots.reserve(numRequirements);
    size_t basesSeen = 0;

    for (uint32_t index = 0; index < numRequirements; ++index) {
        abi::RequirementInfo info = abi::protocolRequirement(proto, index);
        bool isBase = info.kind == static_cast<uint32_t>(ProtocolRequirementFlags::Kind::BaseProtocol);

        const void *supplied = nullptr;
        for (size_t i = 0; i < witnessCount; ++i) {
            if (witnesses[i].requirementIndex == index)
                supplied = witnesses[i].implementation; // last one wins
        }

        if (isBase) {
            if (supplied) {
                return {
                    "a base-protocol requirement takes no witness; it resolves from the "
                    "type's own conformance",
                    RDSM_ERRORS_PROTOCOL + 21
                };
            }
            if (basesSeen >= reqSig.size()) {
                return {
                    "the protocol has more base protocols than requirement-signature entries",
                    RDSM_ERRORS_PROTOCOL + 22
                };
            }
            const GenericRequirementDescriptor& req = reqSig[basesSeen++];
            if (req.getKind() != GenericRequirementKind::Protocol) {
                return {
                    "a base protocol's requirement-signature entry is not a protocol "
                    "requirement",
                    RDSM_ERRORS_PROTOCOL + 23
                };
            }
            ProtocolDescriptorRef baseRef = req.getProtocol();
            if (baseRef.isObjC()) {
                return {"refining an @objc protocol is not supported", RDSM_ERRORS_PROTOCOL + 24};
            }
            const WitnessTable *baseWT = abi::conformanceLookup(typeMetadata, baseRef.getSwiftProtocol());
            if (!baseWT) {
                return {
                    "the type does not conform to a protocol this one refines; add that "
                    "conformance first",
                    RDSM_ERRORS_PROTOCOL + 25
                };
            }
            slots.push_back(baseWT);
            continue;
        }

        if (info.kind == static_cast<uint32_t>(ProtocolRequirementFlags::Kind::AssociatedTypeAccessFunction)) {
            if (supplied) {
                return {"an associated type takes a binding, not a witness", RDSM_ERRORS_PROTOCOL + 26};
            }
            const void *binding = nullptr;
            for (size_t i = 0; i < associatedTypeCount; ++i) {
                if (associatedTypes[i].requirementIndex == index)
                    binding = associatedTypes[i].typeMetadata; // last one wins
            }
            if (!binding) {
                return {"every associated type must be bound", RDSM_ERRORS_PROTOCOL + 27};
            }
            slots.push_back(binding);
            continue;
        }
        if (info.kind == static_cast<uint32_t>(ProtocolRequirementFlags::Kind::AssociatedConformanceAccessFunction)) {
            return {"constrained associated types are not supported", RDSM_ERRORS_PROTOCOL + 28};
        }

        if (!supplied) {
            return {"every requirement needs a witness", RDSM_ERRORS_PROTOCOL + 29};
        }
        slots.push_back(supplied);
    }

    return Registry::shared().commit(
        Registry::BatchItem{
            typeDescriptor,
            protocol,
            &allocator,
            [] { return Status{}; }, // every check that can fail already ran above
            [&] { return headroom::kBase + slots.size() * headroom::kPerMember; },
            [&](Status&) -> const void * { return writeFabricatedConformance(typeDescriptor, proto, slots, allocator); }
        }
    );
}

} // namespace rdsm

#endif // defined(__LP64__)
