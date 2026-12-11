// rdsm/error.h: the error type of the C surface.

#ifndef RDSM_ERROR_H
#define RDSM_ERROR_H

#include "rdsm/defines.h"
#include <stdint.h>

RDSM_ASSUME_NONNULL_BEGIN

/// An error reported by a failing function.
///
/// A function that can fail takes a trailing `rdsm_error_t *` out-parameter, which may be NULL.
typedef struct rdsm_error {
    /// NULL when the call succeeded. Otherwise a static or immortal string; never free it.
    const char *_Nullable message;
    /// Identifies where the failure was reported, for diagnostics. Values change between versions, so never compare
    /// against one.
    int32_t code;
} rdsm_error_t;

RDSM_ASSUME_NONNULL_END

#endif // RDSM_ERROR_H
