// rdsm/encoding_status.h: the kind of a parse failure, for this package's Swift layer. Not part of
// `import RDSMTypeEncodingCore`.

#ifndef RDSM_ENCODING_STATUS_H
#define RDSM_ENCODING_STATUS_H

#include <rdsm/encoding.h>

RDSM_ASSUME_NONNULL_BEGIN

#ifdef __cplusplus
extern "C" {
#endif

/// A parse outcome.
typedef RDSM_CLOSED_ENUM(uint8_t, rdsm_encoding_status_t){
    rdsm_encoding_status_ok,
    /// Empty input under the method or property envelope. Under the type envelope an empty string, which clang
    /// emits for a type it cannot encode, parses to an unencoded root.
    rdsm_encoding_status_errorEmpty,
    /// A byte no production accepts here, including one clang never emits, such as `!` or `%`.
    rdsm_encoding_status_errorUnexpectedByte,
    /// An aggregate, a quoted name, an annotation, or `@?<...>` ran out of input before its closing
    /// delimiter.
    rdsm_encoding_status_errorUnterminated,
    /// A count, width, or offset exceeded `INT64_MAX`.
    rdsm_encoding_status_errorOverflow,
    /// Nesting exceeded `RDSM_ENCODING_MAX_DEPTH`.
    rdsm_encoding_status_errorDepth,
    /// The envelope's production ended with input left over.
    rdsm_encoding_status_errorTrailing,
};

/// Returns the outcome of the parse that produced `ctx`.
rdsm_encoding_status_t rdsm_encoding_get_status(rdsm_encoding_t ctx);

#ifdef __cplusplus
}
#endif

RDSM_ASSUME_NONNULL_END

#endif // RDSM_ENCODING_STATUS_H
