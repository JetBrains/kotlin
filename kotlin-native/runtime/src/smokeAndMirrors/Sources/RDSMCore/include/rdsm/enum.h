// Builds a non-generic Swift enum, without indirect cases or raw values.

#ifndef RDSM_ENUM_H
#define RDSM_ENUM_H

#if defined(__LP64__)

#include "rdsm/core.h"
#include "rdsm/allocator.h"

RDSM_ASSUME_NONNULL_BEGIN

/// It needs at least one case.
RDSM_OBJECT(rdsm_enum_builder);

RDSM_EXTERN rdsm_enum_builder_t rdsm_enum_builder_create(const char *_Nullable name, const char *_Nullable module)
    RDSM_RETURNS_RETAINED;

/// Adds a case with a payload of `payloadType` and returns its staging index.
/// The empty tuple means no payload. Payload cases take the lowest tags, so the staging index is not always the tag.
RDSM_EXTERN uint32_t rdsm_enum_builder_add_case(
    rdsm_enum_builder_t builder,
    const char *_Nullable name,
    rdsm_metadata_t _Nullable payloadType
);

/// Nests the enum inside `parentType`, a non-generic class, struct, or enum, superseding its module.
RDSM_EXTERN void rdsm_enum_builder_set_parent_type(rdsm_enum_builder_t builder, rdsm_metadata_t _Nullable parentType);

RDSM_EXTERN bool rdsm_enum_builder_validate(rdsm_enum_builder_t builder, rdsm_error_t *_Nullable error);

/// A builder commits once. The enum is found by its mangled name from then on.
RDSM_EXTERN rdsm_metadata_t _Nullable rdsm_enum_builder_commit(
    rdsm_enum_builder_t builder,
    rdsm_allocator_t _Nullable allocator,
    rdsm_error_t *_Nullable out
) RDSM_WARN_UNUSED;

RDSM_ASSUME_NONNULL_END

#endif  // defined(__LP64__)

#endif // RDSM_ENUM_H
