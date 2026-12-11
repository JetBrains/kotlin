// The runtime's swift_initEnumMetadata* functions lay the enum out; none of them covers an enum with no cases.

#ifndef RDSM_CORE_ENUM_BUILDER_H
#define RDSM_CORE_ENUM_BUILDER_H

#include "Fabricating/ValueTypeBuilder.h"

#include <cstdint>
#include <string>
#include <string_view>
#include <vector>

namespace rdsm {

/// Fabricates one non-generic Swift enum.
class EnumBuilder : public ValueTypeBuilder {
  public:
    /// `module` is never empty; the C surface resolves the default first.
    EnumBuilder(std::string_view name, std::string_view module);

    uint32_t addCase(std::string_view caseName, const void *payloadTypeMetadata);

    Status validate() const;

    const void *commit(Allocator& allocator, Status *out);

  private:
    struct Case {
        std::string name;
        const void *payloadTypeMetadata;
    };

    std::vector<Case> cases_;
};

} // namespace rdsm
#endif // RDSM_CORE_ENUM_BUILDER_H
