// What a fabricated struct and enum share: their identity, the descriptor's leading fields, and the end of a commit.

#ifndef RDSM_CORE_VALUE_TYPE_BUILDER_H
#define RDSM_CORE_VALUE_TYPE_BUILDER_H

#include "Fabricating/Allocator.h"
#include "Fabricating/FabricatedModule.h"
#include "Fabricating/FieldDescriptor.h"

#include "Util/VendoredABI.h"

#include <cstdint>
#include <string>
#include <string_view>
#include <vector>

namespace rdsm {

// Mirrors, since the vendored descriptor types can't be default-constructed.

/// The fields a struct and an enum descriptor start with.
struct RawValueDescriptor {
    uint32_t Flags = 0;
    int32_t Parent = 0;            // RI, self-relative -> module or parent type descriptor
    int32_t Name = 0;              // RD, self-relative -> allocator C string
    int32_t AccessFunctionPtr = 0; // RD fn -> access trampoline
    int32_t Fields = 0;            // RD, nullable
};
static_assert(sizeof(RawValueDescriptor) == 20, "layout drift");

/// Metadata words: -1 the value witness table, 0 the kind (the address point), 1 the descriptor.
/// The pointers have the qualifiers of the runtime's metadata fields, so arm64e signs them where they are stored.
struct RawValueMetadataPrefix {
    const void *__ptrauth_swift_value_witness_table_pointer valueWitnesses = nullptr;
    uintptr_t kind = 0;
    const void *__ptrauth_swift_type_descriptor description = nullptr;
};
static_assert(sizeof(RawValueMetadataPrefix) == 24, "layout drift");

/// The strings and failure sites that differ between a struct and an enum.
struct ValueTypeTraits {
    char mangling; // 'V' or 'O'
    swift::ContextDescriptorKind kind;
    const char *emptyName;
    int32_t emptyNameCode;
    int32_t emptyModuleCode;
    const char *alreadyFabricated;
    int32_t alreadyFabricatedCode;
    int32_t typeExistsCode;
    const char *alreadyCommitted;
    int32_t alreadyCommittedCode;
    int32_t accessFunctionCode;
    int32_t lostRaceCode;
};

/// The base of a builder for one non-generic value type. A builder commits at most once.
class ValueTypeBuilder {
  public:
    void setParentContext(const void *parentTypeMetadata) { parentContext_ = parentTypeMetadata; }

  protected:
    ValueTypeBuilder(std::string_view name, std::string_view module, const ValueTypeTraits& traits);

    /// Checks the name, the module, and that nothing in the process has taken them.
    Status validateIdentity() const;

    /// Rejects a second commit, then returns `validation` or the parent chain's failure.
    Status prepareCommit(Status validation, ParentChain& chain) const;

    std::string mangledName(const ParentChain& chain) const;

    /// The headroom a commit needs, apart from its own layout.
    size_t reservationBytes(
        const ParentChain& chain,
        const std::string& mangled,
        const std::vector<FieldSpec>& specs
    ) const;

    /// Fills `descriptor`'s leading fields, emitting the parent reference and the name. `fieldDescriptor` may be
    /// null.
    void fillDescriptor(
        RawValueDescriptor& descriptor,
        Allocator& target,
        const ParentChain& chain,
        const void *fieldDescriptor
    ) const;

    /// Binds the access function, claims the name, and registers the type, which another thread can then find.
    /// The last fallible steps of a commit; a failed name claim returns the trampoline to its pool.
    Status publish(
        RawValueDescriptor& descriptor,
        Allocator& target,
        const void *metadata,
        const std::string& mangled
    ) const;

    /// A commit attempt consumes the builder from here on, whether or not it succeeds.
    void markCommitted() { committed_ = true; }

    std::string name_;

  private:
    std::string module_;
    const void *parentContext_ = nullptr;
    bool committed_ = false;
    const ValueTypeTraits& traits_;
};

} // namespace rdsm

#endif // RDSM_CORE_VALUE_TYPE_BUILDER_H
