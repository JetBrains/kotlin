#if defined(__LP64__)

#include "rdsm/actor.h"
#include "rdsm/internal.h"

#include "Reflecting/AbiReaders.h"
#include "Fabricating/ActorBuilder.h"
#include "Fabricating/Allocator.h"
#include "Fabricating/FabricatedModule.h"

#include <string_view>

namespace {

using rdsm::view;

// Stages fields and overrides; only resolving an override's defining class can fail here.
bool stage(
    rdsm::ActorBuilder& builder,
    const rdsm_method_override_t *overrides,
    size_t overrideCount,
    const rdsm_stored_field_t *fields,
    size_t fieldCount,
    rdsm_error_t *error
) {
    for (size_t i = 0; i < fieldCount; ++i)
        builder.addStored(view(fields[i].name), fields[i].type, view(fields[i].objcTypeEncoding));
    for (size_t i = 0; i < overrideCount; ++i) {
        const rdsm_method_override_t& o = overrides[i];
        const void *classDescriptor = rdsm::abi::classDescriptor(o.definingClass);
        if (!classDescriptor) {
            if (error)
                *error = {"an override's defining class has no Swift class descriptor", RDSM_ERRORS_ACTOR + 3};
            return false;
        }
        if (!o.methodDescriptor || !o.implementation) {
            if (error)
                *error = {"an override has a null method descriptor or implementation", RDSM_ERRORS_ACTOR + 4};
            return false;
        }
        builder.addOverride(classDescriptor, o.methodDescriptor, o.implementation);
    }
    return true;
}

} // namespace

extern "C" bool rdsm_actor_validate(const rdsm_actor_spec_t *spec, rdsm_error_t *error) {
    if (!spec) {
        if (error)
            *error = {"spec must not be null", RDSM_ERRORS_ACTOR + 5};
        return false;
    }
    rdsm::ActorBuilder builder(
        view(spec->name),
        rdsm::moduleOrCaller(spec->module, __builtin_return_address(0)),
        spec->baseActor
    );
    if (spec->parentType != nullptr)
        builder.setParentContext(spec->parentType);
    if (!stage(builder, spec->overrides, spec->overrideCount, spec->fields, spec->fieldCount, error))
        return false;
    return rdsm::report(builder.validate(), error);
}

extern "C" rdsm_metadata_t rdsm_actor_build(
    const rdsm_actor_spec_t *spec,
    rdsm_allocator_t allocator,
    rdsm_error_t *error
) {
    if (!spec) {
        if (error)
            *error = {"spec must not be null", RDSM_ERRORS_ACTOR + 6};
        return nullptr;
    }
    rdsm::ActorBuilder builder(
        view(spec->name),
        rdsm::moduleOrCaller(spec->module, __builtin_return_address(0)),
        spec->baseActor
    );
    if (spec->parentType != nullptr)
        builder.setParentContext(spec->parentType);
    if (!stage(builder, spec->overrides, spec->overrideCount, spec->fields, spec->fieldCount, error))
        return nullptr;
    rdsm::Status status;
    const void *metadata = builder.commit(rdsm::resolveAllocator(allocator), &status);
    rdsm::report(status, error);
    return metadata;
}

#endif  // defined(__LP64__)
