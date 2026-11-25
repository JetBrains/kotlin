// Attaches a protocol conformance to an existing type and registers it with the Swift runtime.

#ifndef RDSM_CONFORMANCE_H
#define RDSM_CONFORMANCE_H

#if defined(__LP64__)

#include "rdsm/core.h"
#include "rdsm/allocator.h"

RDSM_ASSUME_NONNULL_BEGIN

/// A donor witness table fills every requirement not set explicitly. Without a donor, every requirement must be set.
RDSM_OBJECT(rdsm_conformance_builder);

/// Creates a builder for a conformance of `type`, an existing class, struct, or enum, to `proto`.
RDSM_EXTERN rdsm_conformance_builder_t rdsm_conformance_builder_create(rdsm_metadata_t type, rdsm_protocol_t proto)
    RDSM_RETURNS_RETAINED;

/// Sets the donor witness table whose entries are copied into the new conformance's table.
/// Pass the table `rdsm_conformance_lookup` returns for a conformance to `proto`. The donor must have the target's
/// layout, and its witnesses and associated types must not depend on its generic arguments.
RDSM_EXTERN void rdsm_conformance_builder_copy_from(rdsm_conformance_builder_t, const void *donorWitnessTable);

/// Sets the witness for the requirement at `requirementIndex`, in place of the donor's.
/// `impl` takes `self` in the context register, Self metadata and witness table as trailing arguments, and any
/// `Self`-dependent parameter indirectly; a mismatch corrupts memory. Async and callee-allocated coroutine
/// requirements take their witnesses only from a donor.
RDSM_EXTERN void rdsm_conformance_builder_set_witness(
    rdsm_conformance_builder_t,
    uint32_t requirementIndex,
    const void *_Nullable impl
);

/// Binds the associated type at `requirementIndex` to `binding`, in place of the donor's.
RDSM_EXTERN void rdsm_conformance_builder_set_associated_type(
    rdsm_conformance_builder_t,
    uint32_t requirementIndex,
    rdsm_metadata_t _Nullable binding
);

/// Binds the associated conformance at `requirementIndex` to the bound type's `witnessTable`, in place of the donor's.
RDSM_EXTERN void rdsm_conformance_builder_set_associated_conformance(
    rdsm_conformance_builder_t,
    uint32_t requirementIndex,
    const void *witnessTable
);

/// Makes the conformance conditional on `type`'s generic parameter `paramIndex` conforming to `constraintProtocol`.
/// Supported only for a protocol with no requirements. `paramIndex` must be 0, 1, or 2.
RDSM_EXTERN void rdsm_conformance_builder_add_conditional_requirement(
    rdsm_conformance_builder_t,
    rdsm_protocol_t _Nullable constraintProtocol,
    uint16_t paramIndex
);

RDSM_EXTERN bool rdsm_conformance_builder_validate(rdsm_conformance_builder_t, rdsm_error_t *_Nullable error);

/// Validates the builder, writes the conformance into `allocator`'s region, and registers it with the runtime.
/// A type and protocol commit once; committing the pair again fails.
RDSM_EXTERN void rdsm_conformance_builder_commit(
    rdsm_conformance_builder_t,
    rdsm_allocator_t _Nullable allocator,
    rdsm_error_t *_Nullable out
);

/// Registers every conformance committed while auto-flush was off.
RDSM_EXTERN void rdsm_registry_flush(void);

/// Commits `count` builders in order with no other commit between them, then flushes once whatever the auto-flush
/// setting. A builder that fails leaves the others to commit.
/// `errors` receives one error per builder, in order. `flushesPerformed` receives 0 or 1.
/// The array does not retain its builders: each must stay alive until the call returns. Swift passes the elements as
/// `Unmanaged`, so a Swift caller keeps the builders alive with `withExtendedLifetime`.
RDSM_EXTERN void rdsm_conformance_builder_commit_batch(
    rdsm_conformance_builder_t _Nonnull *_Nonnull builders,
    size_t count,
    rdsm_allocator_t _Nullable allocator,
    rdsm_error_t *_Nullable errors,
    uint64_t *_Nullable flushesPerformed
);

/// Sets whether a commit registers its conformance with the runtime immediately.
/// Process-wide and on by default. While it is off, commits wait for `rdsm_registry_flush`.
RDSM_EXTERN void rdsm_registry_set_auto_flush(bool enabled);

RDSM_ASSUME_NONNULL_END

#endif  // defined(__LP64__)

#endif // RDSM_CONFORMANCE_H
