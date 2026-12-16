#if defined(__LP64__)

#include "rdsm/enum.h"

#include "Fabricating/Allocator.h"
#include "Fabricating/EnumBuilder.h"
#include "Fabricating/FabricatedModule.h"
#include <rdsm/object.hpp>

#include <string_view>

namespace {

rdsm::EnumBuilder& impl(rdsm_enum_builder_t builder) {
    return *rdsm::stateOf<rdsm::EnumBuilder>(builder);
}

} // namespace

extern "C" rdsm_enum_builder_t rdsm_enum_builder_create(const char *name, const char *module) {
    return static_cast<rdsm_enum_builder_t>(
        rdsm::newObject<rdsm::EnumBuilder>(rdsm::view(name), rdsm::moduleOrCaller(module, __builtin_return_address(0)))
    );
}

extern "C" void rdsm_enum_builder_set_parent_type(rdsm_enum_builder_t builder, rdsm_metadata_t parentType) {
    impl(builder).setParentContext(parentType);
}

extern "C" uint32_t rdsm_enum_builder_add_case(
    rdsm_enum_builder_t builder,
    const char *name,
    rdsm_metadata_t payloadType
) {
    return impl(builder).addCase(rdsm::view(name), payloadType);
}

extern "C" bool rdsm_enum_builder_validate(rdsm_enum_builder_t builder, rdsm_error_t *error) {
    return rdsm::report(impl(builder).validate(), error);
}

extern "C" rdsm_metadata_t rdsm_enum_builder_commit(
    rdsm_enum_builder_t builder,
    rdsm_allocator_t allocator,
    rdsm_error_t *out
) {
    rdsm::Status status;
    const void *result = impl(builder).commit(rdsm::resolveAllocator(allocator), &status);
    rdsm::report(status, out);
    return result;
}

#endif  // defined(__LP64__)
