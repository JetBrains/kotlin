// Trampolines are remapped copies of code pages signed at build time; making one writes no executable memory.

#ifndef RDSM_TRAMPOLINE_H
#define RDSM_TRAMPOLINE_H

#if defined(__LP64__)

#include "rdsm/core.h"
#include "rdsm/allocator.h"

RDSM_ASSUME_NONNULL_BEGIN

/// What a trampoline does with the incoming `self` before reaching the target.
/// Kinds that install the context in the context register serve synchronous entry points only.
typedef RDSM_CLOSED_ENUM(uint8_t, rdsm_trampoline_kind_t){
    /// Discards `self` and installs the context in the context register.
    rdsm_trampoline_kind_replace_self = 0,
    /// Passes `self` as the first argument and installs the context in the context register.
    /// The shift leaves room for seven integer register arguments on arm64 and five on x86_64, including a
    /// witness's trailing Self metadata and witness table. Arguments beyond that are lost without a diagnostic.
    rdsm_trampoline_kind_self_first = 1,
    /// Branches to the target, clobbering only x16 on arm64. Use it to reach a target beyond relative-pointer
    /// range.
    rdsm_trampoline_kind_passthrough = 2,
    /// Replaces the second integer argument with the context, so an Objective-C IMP receives it in place of
    /// `_cmd`.
    /// Under x86_64's struct-return convention the second argument is `self`.
    rdsm_trampoline_kind_replace_second_argument = 3,
};

/// Class fabrication and conditional conformances require it.
RDSM_EXTERN bool rdsm_trampoline_available(void);

/// Returns a new C function pointer that branches to `target`, binding `context` as `kind` describes.
/// `target` must follow the convention `kind` implies; a mismatch corrupts memory. `context` is not retained. A
/// relative pointer from anything fabricated in `allocator` can reach `rdsm_raw_code_address` of the result.
RDSM_EXTERN const void *_Nullable rdsm_trampoline_make(
    rdsm_trampoline_kind_t kind,
    const void *_Nullable target,
    const void *_Nullable context,
    rdsm_allocator_t _Nullable allocator,
    rdsm_error_t *_Nullable error
);

/// Returns a trampoline to its allocator's pool for reuse.
/// No reference to it may remain, and one installed in a witness table always does. Returns false if `trampoline` is
/// not a live trampoline from this allocator.
RDSM_EXTERN bool rdsm_trampoline_dispose(const void *trampoline, rdsm_allocator_t _Nullable allocator);

RDSM_EXTERN uint64_t rdsm_trampoline_live_count(rdsm_allocator_t _Nullable allocator);
RDSM_EXTERN uint64_t rdsm_trampoline_pool_count(rdsm_allocator_t _Nullable allocator);
/// Returns the number of trampolines of a kind that fit in one page pair, or 0 for an unknown kind.
RDSM_EXTERN uint64_t rdsm_trampoline_entries_per_page(rdsm_trampoline_kind_t kind);

RDSM_ASSUME_NONNULL_END

#endif  // defined(__LP64__)

#endif // RDSM_TRAMPOLINE_H
