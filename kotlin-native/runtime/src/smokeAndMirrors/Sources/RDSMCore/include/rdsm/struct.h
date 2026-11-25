// Builds a non-generic Swift struct.

#ifndef RDSM_STRUCT_H
#define RDSM_STRUCT_H

#if defined(__LP64__)

#include "rdsm/core.h"
#include "rdsm/allocator.h"

RDSM_ASSUME_NONNULL_BEGIN

RDSM_OBJECT(rdsm_struct_builder);

RDSM_EXTERN rdsm_struct_builder_t rdsm_struct_builder_create(const char *_Nullable name, const char *_Nullable module)
    RDSM_RETURNS_RETAINED;

RDSM_EXTERN uint32_t rdsm_struct_builder_add_stored(
    rdsm_struct_builder_t builder,
    const char *_Nullable name,
    rdsm_metadata_t _Nullable fieldType
);

/// Nests the struct inside `parentType`, a non-generic class, struct, or enum, superseding its module.
RDSM_EXTERN void rdsm_struct_builder_set_parent_type(
    rdsm_struct_builder_t builder,
    rdsm_metadata_t _Nullable parentType
);

RDSM_EXTERN bool rdsm_struct_builder_validate(rdsm_struct_builder_t builder, rdsm_error_t *_Nullable error);

/// A builder commits once. The struct is found by its mangled name from then on.
RDSM_EXTERN rdsm_metadata_t _Nullable rdsm_struct_builder_commit(
    rdsm_struct_builder_t builder,
    rdsm_allocator_t _Nullable allocator,
    rdsm_error_t *_Nullable out
) RDSM_WARN_UNUSED;

RDSM_ASSUME_NONNULL_END

#endif  // defined(__LP64__)

#endif // RDSM_STRUCT_H
