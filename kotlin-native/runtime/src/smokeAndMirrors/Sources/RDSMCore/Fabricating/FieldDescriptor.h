#ifndef RDSM_CORE_FIELD_DESCRIPTOR_H
#define RDSM_CORE_FIELD_DESCRIPTOR_H

#include "Fabricating/Allocator.h"

#include <cstdint>
#include <string_view>
#include <vector>

namespace rdsm {

struct FieldSpec {
    std::string_view name;
    const void *typeMetadata;
    /// The stdlib returns a WritableKeyPath only for a `var` field.
    bool isVar = true;
};

/// FieldDescriptorKind (Records.h:146-174). An enum has one record per case, in tag order, and is MultiPayloadEnum
/// with two or more payload cases.
enum class FieldDescriptorKind : uint16_t {
    Struct = 0,
    Class = 1,
    Enum = 2,
    MultiPayloadEnum = 3,
};

/// What emitFieldDescriptor adds to a reservation.
size_t fieldDescriptorBound(std::string_view ownerMangledName, const std::vector<FieldSpec>& fields);

/// Layout never reads it; Mirror and key paths do. A field whose type the runtime cannot mangle gets a null type name.
const void *emitFieldDescriptor(
    Allocator& allocator,
    std::string_view ownerMangledName,
    FieldDescriptorKind kind,
    const std::vector<FieldSpec>& fields
);

} // namespace rdsm

#endif // RDSM_CORE_FIELD_DESCRIPTOR_H
