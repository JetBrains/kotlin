#ifndef RDSM_CORE_STATUS_H
#define RDSM_CORE_STATUS_H

#include <rdsm/error.h>

#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <string_view>

namespace rdsm {

/// Stops the process, for a state only a bug in this library can reach.
[[noreturn]] inline void fatal(const char *message) {
    std::fprintf(stderr, "rdsm: fatal: %s\n", message);
    std::abort();
}

/// A result: `message` is null on success.
struct Status {
    const char *message = nullptr;
    int32_t code = 0;

    bool ok() const { return message == nullptr; }
};

/// Copies `status` to a C caller's `error`, if any, and returns whether it succeeded.
inline bool report(Status status, rdsm_error_t *error) {
    if (error)
        *error = {status.message, status.code};
    return status.ok();
}

/// Reports `status` to `out`, if any, and returns null: how a commit fails.
inline const void *failed(Status status, Status *out) {
    if (out)
        *out = status;
    return nullptr;
}

/// The failure of a step at the caller's own `code`, keeping the step's message when it has one.
inline Status relabeled(Status step, const char *fallback, int32_t code) {
    return {step.message ? step.message : fallback, code};
}

/// A C caller's string; null reads as empty.
inline std::string_view view(const char *text) {
    return text ? std::string_view(text) : std::string_view();
}

} // namespace rdsm

#endif // RDSM_CORE_STATUS_H
