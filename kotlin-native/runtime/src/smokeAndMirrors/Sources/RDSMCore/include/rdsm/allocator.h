// The address-space regions that fabricated data and trampolines are placed in.

#ifndef RDSM_ALLOCATOR_H
#define RDSM_ALLOCATOR_H

#if defined(__LP64__)

#include "rdsm/core.h"

RDSM_ASSUME_NONNULL_BEGIN

/// A region of at most 2 GB of address space, within which every relative pointer a fabrication emits resolves.
/// Once it has served anything, an allocator lives for the rest of the process. A NULL `rdsm_allocator_t` argument
/// selects `rdsm_allocator_default()`.
RDSM_OBJECT(rdsm_allocator);

/// The reference is immortal. Its region is `RDSM_DEFAULT_ALLOCATOR_ARENA_SIZE` bytes, a value fixed when the library
/// is built, which is 2 GB on macOS and Mac Catalyst and 64 MB elsewhere unless the build sets it.
RDSM_EXTERN rdsm_allocator_t rdsm_allocator_default(void) RDSM_RETURNS_NOT_RETAINED;

/// How `rdsm_allocator_create` reserves a region. Zero-initialize it, then set fields.
/// A zero field selects its default.
typedef struct rdsm_allocator_options {
    /// The region's size in bytes, rounded down to a multiple of 16 KB and capped at 2 GB. Below 2 MB is rejected.
    /// 0 selects 2 GB.
    uint64_t size;
} rdsm_allocator_options_t;

/// Reserves a new region, for when the default one fills. NULL `options` selects every default.
/// Allocators mix freely: references between them go through cells and trampolines. Returns NULL when the size is
/// rejected or the address space is exhausted.
RDSM_EXTERN rdsm_allocator_t _Nullable rdsm_allocator_create(
    const rdsm_allocator_options_t *_Nullable options,
    rdsm_error_t *_Nullable error
) RDSM_RETURNS_RETAINED;

/// One consistent reading of an allocator's counters, with `reserved >= committed >= used`.
typedef struct rdsm_allocator_stats {
    /// Bytes reserved; 0 until the region is placed.
    uint64_t reserved;
    /// Bytes made writable, or mapped for trampolines.
    uint64_t committed;
    /// Bytes handed out, including trampoline pages.
    uint64_t used;
    /// Trampoline page pairs mapped so far. Each costs 16 KB of memory, since its code half maps a resident page.
    uint64_t stubPages;
    /// Distinct code targets that needed a veneer.
    uint64_t veneers;
    /// Bytes still allocatable; optimistic until the region is placed.
    uint64_t headroom;
} rdsm_allocator_stats_t;

RDSM_EXTERN void rdsm_allocator_stats(rdsm_allocator_t _Nullable allocator, rdsm_allocator_stats_t *out);

RDSM_EXTERN bool rdsm_allocator_has_headroom(rdsm_allocator_t _Nullable allocator, uint64_t bytes);

/// False only when its region could not be placed; `rdsm_trampoline_available` reports the build's support.
RDSM_EXTERN bool rdsm_allocator_can_host_stubs(rdsm_allocator_t _Nullable allocator);

RDSM_ASSUME_NONNULL_END

#endif  // defined(__LP64__)

#endif // RDSM_ALLOCATOR_H
