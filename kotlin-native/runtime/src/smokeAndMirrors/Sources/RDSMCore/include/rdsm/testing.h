// Test hooks and debug switches. Any declaration here may change without notice.

#ifndef RDSM_TESTING_H
#define RDSM_TESTING_H

#if defined(__LP64__)

#include "rdsm/allocator.h"

RDSM_ASSUME_NONNULL_BEGIN


/// Routes every code reference this thread builds through a veneer, however near its target. Off by default.
RDSM_EXTERN void rdsm_debug_force_veneers(bool enabled);

RDSM_EXTERN bool rdsm_debug_veneers_forced(void);


/// Emits `size` bytes aligned to `align`. Aborts if the allocator is exhausted.
RDSM_EXTERN void *_rdsm_test_allocator_emit(rdsm_allocator_t _Nullable allocator, size_t size, size_t align);

RDSM_EXTERN const char *_rdsm_test_allocator_emit_cstring(rdsm_allocator_t _Nullable allocator, const char *s);

RDSM_EXTERN void *_rdsm_test_allocator_emit_cell(rdsm_allocator_t _Nullable allocator, const void *_Nullable value);

RDSM_EXTERN intptr_t _rdsm_test_allocator_image_anchor(void);

/// Reports an allocator's region as `[base, base + size)`, or zeros if it is not yet placed.
RDSM_EXTERN void _rdsm_test_allocator_region(rdsm_allocator_t _Nullable allocator, uintptr_t *base, uint64_t *size);

RDSM_ASSUME_NONNULL_END

#endif  // defined(__LP64__)

#endif // RDSM_TESTING_H
