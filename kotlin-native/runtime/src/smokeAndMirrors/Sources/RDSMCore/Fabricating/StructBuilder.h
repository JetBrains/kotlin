// A non-generic struct's descriptor and metadata are emitted complete, with no runtime instantiation call.

#ifndef RDSM_CORE_STRUCT_BUILDER_H
#define RDSM_CORE_STRUCT_BUILDER_H

#include "Fabricating/ValueTypeBuilder.h"

#include <string>
#include <string_view>
#include <vector>

namespace rdsm {

/// Fabricates one non-generic Swift struct.
class StructBuilder : public ValueTypeBuilder {
  public:
    /// `module` is never empty; the C surface resolves the default first.
    StructBuilder(std::string_view name, std::string_view module);

    uint32_t addStored(std::string_view fieldName, const void *fieldTypeMetadata);

    Status validate() const;

    const void *commit(Allocator& allocator, Status *out);

  private:
    struct Field {
        std::string name;
        const void *typeMetadata;
    };

    std::vector<Field> fields_;
};

} // namespace rdsm
#endif // RDSM_CORE_STRUCT_BUILDER_H
