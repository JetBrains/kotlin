#if defined(__LP64__)

#include "Fabricating/ValueTypeBuilder.h"

#include "Fabricating/Registry.h"
#include "Fabricating/Trampoline.h"

#include <mutex>
#include <unordered_set>

using namespace swift;

namespace rdsm {

namespace {

std::mutex& nameRegistryMutex() {
    static std::mutex m;
    return m;
}

std::unordered_set<std::string>& nameRegistry() {
    static std::unordered_set<std::string> names;
    return names;
}

bool nameAlreadyUsed(const std::string& name) {
    std::lock_guard<std::mutex> lock(nameRegistryMutex());
    return nameRegistry().count(name) != 0;
}

/// This, not validation, decides a race between commits.
bool tryReserveName(const std::string& name) {
    std::lock_guard<std::mutex> lock(nameRegistryMutex());
    return nameRegistry().insert(name).second;
}

} // namespace

/// The access function of every fabricated value type, bound per type to its metadata through a ReplaceSelf trampoline.
/// It returns Complete for every request: nothing can call it before a commit completes the metadata.
extern "C" SWIFT_CC(
    swift
) MetadataResponse rdsm_value_type_shared_access(MetadataRequest request, SWIFT_CONTEXT const void *metadata) {
    (void)request;
    return MetadataResponse{reinterpret_cast<const Metadata *>(metadata), MetadataState::Complete};
}

ValueTypeBuilder::ValueTypeBuilder(std::string_view name, std::string_view module, const ValueTypeTraits& traits)
    : name_(name), module_(module), traits_(traits) {}

std::string ValueTypeBuilder::mangledName(const ParentChain& chain) const {
    return mangledNestedTypeName(chain, name_, traits_.mangling);
}

Status ValueTypeBuilder::validateIdentity() const {
    if (Status s = validateIdentifier(name_, traits_.emptyName, traits_.emptyNameCode); !s.ok())
        return s;
    ParentChain chain;
    if (Status s = resolveParentChain(parentContext_, module_, chain); !s.ok())
        return s;
    if (Status s = validateIdentifier(chain.module, "module name must not be empty", traits_.emptyModuleCode); !s.ok())
        return s;
    std::string mangled = mangledName(chain);
    if (nameAlreadyUsed(mangled))
        return Status{traits_.alreadyFabricated, traits_.alreadyFabricatedCode};
    // A name that already resolves would leave this type unfindable.
    if (typeNameAlreadyResolves(mangled))
        return Status{"a type with this module and name already exists in this process", traits_.typeExistsCode};
    return Status{};
}

Status ValueTypeBuilder::prepareCommit(Status validation, ParentChain& chain) const {
    if (committed_)
        return Status{traits_.alreadyCommitted, traits_.alreadyCommittedCode};
    if (!validation.ok())
        return validation;
    return resolveParentChain(parentContext_, module_, chain);
}

size_t ValueTypeBuilder::reservationBytes(
    const ParentChain& chain,
    const std::string& mangled,
    const std::vector<FieldSpec>& specs
) const {
    return headroom::kBase + headroom::forString(name_) + headroom::forString(chain.module) +
        fieldDescriptorBound(mangled, specs);
}

void ValueTypeBuilder::fillDescriptor(
    RawValueDescriptor& descriptor,
    Allocator& target,
    const ParentChain& chain,
    const void *fieldDescriptor
) const {
    const void *moduleDescriptor =
        chain.parentTypeDescriptor ? nullptr : fabricatedModuleDescriptor(target, chain.module);
    const void **parentCell =
        chain.parentTypeDescriptor ? target.emitDescriptorCell(chain.parentTypeDescriptor) : nullptr;
    const char *nameCopy = target.emitCString(name_);

    TypeContextDescriptorFlags typeFlags;
    typeFlags.setMetadataInitialization(TypeContextDescriptorFlags::NoMetadataInitialization);
    ContextDescriptorFlags flags(
        traits_.kind,
        /*isGeneric*/ false,
        /*isUnique*/ true,
        /*hasInvertibleProtocols*/ false,
        typeFlags.getOpaqueValue()
    );
    descriptor.Flags = flags.getIntValue();
    descriptor.Parent = parentCell ? Allocator::relativeIndirectable(&descriptor.Parent, parentCell)
                                   : Allocator::relativeDirect(&descriptor.Parent, moduleDescriptor);
    descriptor.Name = Allocator::relativeDirect(&descriptor.Name, nameCopy);
    descriptor.AccessFunctionPtr = 0;
    descriptor.Fields = fieldDescriptor ? Allocator::relativeDirect(&descriptor.Fields, fieldDescriptor) : 0;
}

Status ValueTypeBuilder::publish(
    RawValueDescriptor& descriptor,
    Allocator& target,
    const void *metadata,
    const std::string& mangled
) const {
    Status bound;
    const void *accessor = target.trampolines().make(
        TrampolineKind::ReplaceSelf,
        reinterpret_cast<const void *>(&rdsm_value_type_shared_access),
        metadata,
        bound
    );
    if (!accessor)
        return relabeled(bound, "could not bind the metadata access function", traits_.accessFunctionCode);
    descriptor.AccessFunctionPtr = Allocator::relativeDirect(&descriptor.AccessFunctionPtr, accessor);

    if (!tryReserveName(mangled)) {
        target.trampolines().dispose(accessor);
        return Status{traits_.alreadyFabricated, traits_.lostRaceCode};
    }
    registerTypeMetadataRecord(target, &descriptor);
    return Status{};
}

} // namespace rdsm

#endif // defined(__LP64__)
