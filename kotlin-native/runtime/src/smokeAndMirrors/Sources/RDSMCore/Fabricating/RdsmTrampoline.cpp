#if defined(__LP64__)

#include "rdsm/trampoline.h"
#include "rdsm/internal.h"

#include "Fabricating/Allocator.h"
#include "Fabricating/Trampoline.h"
#include "Util/PointerAuth.h"
namespace {

rdsm::TrampolinePool& pool(rdsm_allocator_t allocator) {
    auto& target = rdsm::resolveAllocator(allocator);
    return target.trampolines();
}

bool rejectUnknownKind(uint8_t kind, const char *where, rdsm_error_t *error) {
    if (kind < static_cast<uint8_t>(rdsm::kTrampolineKindCount))
        return false;
    if (error) {
        error->message = where;
        error->code = RDSM_ERRORS_TRAMPOLINE + 3;
    }
    return true;
}

} // namespace

extern "C" bool rdsm_trampoline_available(void) {
    return rdsm::TrampolinePool::available();
}

extern "C" const void *rdsm_trampoline_make(
    uint8_t kind,
    const void *target,
    const void *context,
    rdsm_allocator_t allocator,
    rdsm_error_t *error
) {
    if (rejectUnknownKind(kind, "unknown trampoline kind", error))
        return nullptr;
    rdsm::Status status;
    const void *result = pool(allocator).make(static_cast<rdsm::TrampolineKind>(kind), target, context, status);
    rdsm::report(status, error);
    return rdsm::cFunctionPointer(result);
}

extern "C" bool rdsm_trampoline_dispose(const void *trampoline, rdsm_allocator_t allocator) {
    return pool(allocator).dispose(rdsm::rawCodeAddress(trampoline));
}

extern "C" uint64_t rdsm_trampoline_live_count(rdsm_allocator_t allocator) {
    return pool(allocator).liveCount();
}

extern "C" uint64_t rdsm_trampoline_pool_count(rdsm_allocator_t allocator) {
    return pool(allocator).poolCount();
}

extern "C" uint64_t rdsm_trampoline_entries_per_page(uint8_t kind) {
    if (kind >= static_cast<uint8_t>(rdsm::kTrampolineKindCount))
        return 0;
    return rdsm::TrampolinePool::entriesPerPage(static_cast<rdsm::TrampolineKind>(kind));
}

#endif  // defined(__LP64__)
