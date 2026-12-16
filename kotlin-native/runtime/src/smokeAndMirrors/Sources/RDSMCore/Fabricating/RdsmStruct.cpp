#if defined(__LP64__)

#include "rdsm/struct.h"

#include "Fabricating/Allocator.h"
#include "Fabricating/FabricatedModule.h"
#include "Fabricating/StructBuilder.h"
#include <rdsm/object.hpp>

#include <string_view>

namespace {

rdsm::StructBuilder& impl(rdsm_struct_builder_t builder) {
    return *rdsm::stateOf<rdsm::StructBuilder>(builder);
}

} // namespace

extern "C" rdsm_struct_builder_t rdsm_struct_builder_create(const char *name, const char *module) {
    return static_cast<rdsm_struct_builder_t>(rdsm::newObject<rdsm::StructBuilder>(
        rdsm::view(name),
        rdsm::moduleOrCaller(module, __builtin_return_address(0))
    ));
}

extern "C" void rdsm_struct_builder_set_parent_type(rdsm_struct_builder_t builder, rdsm_metadata_t parentType) {
    impl(builder).setParentContext(parentType);
}

extern "C" uint32_t rdsm_struct_builder_add_stored(
    rdsm_struct_builder_t builder,
    const char *name,
    rdsm_metadata_t fieldType
) {
    return impl(builder).addStored(rdsm::view(name), fieldType);
}

extern "C" bool rdsm_struct_builder_validate(rdsm_struct_builder_t builder, rdsm_error_t *error) {
    return rdsm::report(impl(builder).validate(), error);
}

extern "C" rdsm_metadata_t rdsm_struct_builder_commit(
    rdsm_struct_builder_t builder,
    rdsm_allocator_t allocator,
    rdsm_error_t *out
) {
    rdsm::Status status;
    const void *result = impl(builder).commit(rdsm::resolveAllocator(allocator), &status);
    rdsm::report(status, out);
    return result;
}

#endif  // defined(__LP64__)
