// Builds a non-generic Swift actor as a fabricated subclass of a custom-executor actor.

#ifndef RDSM_ACTOR_H
#define RDSM_ACTOR_H

#if defined(__LP64__)

#include "rdsm/class.h"

RDSM_ASSUME_NONNULL_BEGIN

/// The specification of a fabricated actor: the Swift half of `rdsm_class_spec_t`, over an actor base.
typedef struct rdsm_actor_spec {
    /// The actor's name, which shares the class name space.
    const char *name;
    const char *_Nullable module;
    /// A custom-executor actor class, compiled or fabricated.
    rdsm_metadata_t baseActor;
    const rdsm_method_override_t *_Nullable overrides;
    size_t overrideCount;
    const rdsm_stored_field_t *_Nullable fields;
    size_t fieldCount;
    /// A type to nest the actor inside, which supersedes `module`.
    rdsm_metadata_t _Nullable parentType;
} rdsm_actor_spec_t;

/// A default actor is rejected as a base.
RDSM_EXTERN bool rdsm_actor_validate(const rdsm_actor_spec_t *spec, rdsm_error_t *_Nullable error);

/// Fabricates a non-generic Swift actor from `spec`. A (module, name) pair builds once; building it again fails.
/// No initializer of the base runs, so whoever creates an instance must initialize the base's executor before
/// anything can hop to it.
RDSM_EXTERN rdsm_metadata_t _Nullable rdsm_actor_build(
    const rdsm_actor_spec_t *spec,
    rdsm_allocator_t _Nullable allocator,
    rdsm_error_t *_Nullable error
) RDSM_WARN_UNUSED;

RDSM_ASSUME_NONNULL_END

#endif  // defined(__LP64__)

#endif // RDSM_ACTOR_H
