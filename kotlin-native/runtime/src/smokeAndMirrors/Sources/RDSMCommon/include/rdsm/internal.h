// rdsm/internal.h: creating objects and numbering errors, for the package's own cores. Not part of `import RDSMCommon`.

#ifndef RDSM_INTERNAL_H
#define RDSM_INTERNAL_H

#include "rdsm/object.h"

RDSM_ASSUME_NONNULL_BEGIN

/// Returns a new object at +1, with `state_size` bytes of zeroed, 16-byte-aligned state.
///
/// `destroy` runs on the state, on the releasing thread, when the last reference goes.
RDSM_EXTERN void *_Nullable rdsm_object_create(size_t state_size, void (*_Nullable destroy)(void *state));

/// Returns the state block of an object created by `rdsm_object_create`.
RDSM_EXTERN void *rdsm_object_state(rdsm_object_t object);

/// The upper half of an error code: the subsystem that reports it.
///
/// A failure site adds a number of its own, unique within the subsystem, as `RDSM_ERRORS_STRUCT + n`. A site keeps its
/// number, and a new site takes the next one, since tests assert these.
enum {
    RDSM_ERRORS_ALLOCATOR = 1 << 16,
    RDSM_ERRORS_TRAMPOLINE = 2 << 16,
    RDSM_ERRORS_CONTEXT = 3 << 16,
    RDSM_ERRORS_STRUCT = 4 << 16,
    RDSM_ERRORS_ENUM = 5 << 16,
    RDSM_ERRORS_CLASS = 6 << 16,
    RDSM_ERRORS_ACTOR = 7 << 16,
    RDSM_ERRORS_PROTOCOL = 8 << 16,
    RDSM_ERRORS_CONFORMANCE = 9 << 16,
    RDSM_ERRORS_ENCODING = 10 << 16,
    RDSM_ERRORS_MANGLING = 11 << 16,
};

RDSM_ASSUME_NONNULL_END

#endif // RDSM_INTERNAL_H
