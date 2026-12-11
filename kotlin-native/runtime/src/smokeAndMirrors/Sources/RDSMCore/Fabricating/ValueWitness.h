// Value-witness tables for fabricated structs: a matching builtin one, or one that recurses into each field's.

#ifndef RDSM_CORE_VALUE_WITNESS_H
#define RDSM_CORE_VALUE_WITNESS_H

#include "Fabricating/Allocator.h"

#include "Util/VendoredABI.h"

#include <cstdint>
#include <vector>

namespace rdsm {
namespace vwt {

struct FieldWitnessEntry {
    uint32_t offset;
    const swift::Metadata *metadata;
};

/// Returns a builtin table that serves `fields` exactly, or else a fabricated one over them. Never fails.
const swift::ValueWitnessTable *chooseValueWitnessTable(
    Allocator& allocator,
    std::vector<FieldWitnessEntry> fields,
    uint64_t size,
    uint64_t stride,
    uint64_t alignment,
    bool isPOD,
    bool isBitwiseTakable
);

} // namespace vwt
} // namespace rdsm

#endif // RDSM_CORE_VALUE_WITNESS_H
