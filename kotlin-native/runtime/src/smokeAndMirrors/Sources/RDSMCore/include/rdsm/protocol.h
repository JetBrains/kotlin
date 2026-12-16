// Builds a Swift protocol and makes types conform to it.

#ifndef RDSM_PROTOCOL_H
#define RDSM_PROTOCOL_H

#if defined(__LP64__)

#include "rdsm/core.h"
#include "rdsm/allocator.h"
#include "rdsm/reflect.h"

RDSM_ASSUME_NONNULL_BEGIN

/// Refinements come first, then associated types, then requirements; validation rejects any other order.
RDSM_OBJECT(rdsm_protocol_builder);

RDSM_EXTERN rdsm_protocol_builder_t rdsm_protocol_builder_create(
    const char *_Nullable name,
    const char *_Nullable module
) RDSM_RETURNS_RETAINED;

/// Nests the protocol inside `parentType`, a non-generic type, superseding its module.
RDSM_EXTERN void rdsm_protocol_builder_set_parent_type(
    rdsm_protocol_builder_t builder,
    rdsm_metadata_t _Nullable parentType
);

RDSM_EXTERN void rdsm_protocol_builder_refine(rdsm_protocol_builder_t builder, rdsm_protocol_t _Nullable base);

/// Adds a requirement of `kind` and returns its index in the requirement array.
/// A settable property takes three: a getter or read coroutine, a setter, and a modify coroutine. These kinds number
/// the coroutines differently from `rdsm_method_kind_t`.
RDSM_EXTERN uint32_t rdsm_protocol_builder_add_requirement(
    rdsm_protocol_builder_t builder,
    rdsm_protocol_requirement_kind_t kind,
    bool isInstance
);

/// Declares an unconstrained associated type named `name` and returns its index in the requirement array.
RDSM_EXTERN uint32_t rdsm_protocol_builder_add_associated_type(rdsm_protocol_builder_t builder, const char *name);

RDSM_EXTERN bool rdsm_protocol_builder_validate(rdsm_protocol_builder_t builder, rdsm_error_t *_Nullable error);

/// A name commits once; committing it again fails.
RDSM_EXTERN rdsm_protocol_t _Nullable rdsm_protocol_builder_commit(
    rdsm_protocol_builder_t builder,
    rdsm_allocator_t _Nullable allocator,
    rdsm_error_t *_Nullable error
) RDSM_WARN_UNUSED;

/// Returns the metadata of `any P` for `protocol`, class-constrained when `classConstrained` is true.
RDSM_EXTERN rdsm_metadata_t _Nullable rdsm_protocol_existential_metadata(
    rdsm_protocol_t _Nullable protocol,
    bool classConstrained,
    rdsm_error_t *_Nullable error
);

/// Makes `type` conform to `protocol`, a fabricated protocol with no member requirements.
/// `type` must already conform to every protocol it refines. Registration follows `rdsm_registry_set_auto_flush`.
/// A type and protocol commit once; committing the pair again fails.
RDSM_EXTERN bool rdsm_protocol_conform(
    rdsm_metadata_t type,
    rdsm_protocol_t protocol,
    rdsm_allocator_t _Nullable allocator,
    rdsm_error_t *_Nullable error
);

typedef struct rdsm_fabricated_witness {
    /// The index `rdsm_protocol_builder_add_requirement` returned.
    uint32_t requirementIndex;
    /// The witness body, in `rdsm_conformance_builder_set_witness`'s convention.
    const void *implementation;
} rdsm_fabricated_witness_t;

typedef struct rdsm_fabricated_associated_type {
    /// The value `rdsm_protocol_builder_add_associated_type` returned.
    uint32_t requirementIndex;
    rdsm_metadata_t binding;
} rdsm_fabricated_associated_type_t;

/// Makes `type` conform to a fabricated `protocol` with requirements, from explicit witnesses and bindings.
/// Every requirement and associated type must be covered. Base protocols resolve from `type`'s own conformances.
/// A type and protocol commit once; committing the pair again fails.
RDSM_EXTERN bool rdsm_protocol_conform_witnessed(
    rdsm_metadata_t type,
    rdsm_protocol_t protocol,
    const rdsm_fabricated_witness_t *_Nullable witnesses,
    size_t witnessCount,
    const rdsm_fabricated_associated_type_t *_Nullable associatedTypes,
    size_t associatedTypeCount,
    rdsm_allocator_t _Nullable allocator,
    rdsm_error_t *_Nullable error
);

RDSM_ASSUME_NONNULL_END

#endif  // defined(__LP64__)

#endif // RDSM_PROTOCOL_H
