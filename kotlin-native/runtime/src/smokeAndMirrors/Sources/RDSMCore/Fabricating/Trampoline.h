// Pools of remapped code pages: callable addresses that share instructions, each with its own bound context.

#ifndef RDSM_CORE_TRAMPOLINE_H
#define RDSM_CORE_TRAMPOLINE_H

#include "Fabricating/Allocator.h"
#include "Fabricating/Registry.h"

#include <cstddef>
#include <cstdint>
#include <mutex>
#include <vector>

namespace rdsm {

/// Numbered as rdsm_trampoline_kind_t, whose cases document each kind.
enum class TrampolineKind : uint8_t {
    ReplaceSelf = 0,
    SelfFirst = 1,
    Passthrough = 2,
    ReplaceSecondArgument = 3,
};

constexpr size_t kTrampolineKindCount = 4;

/// One allocator's trampoline pools, one per kind, since a page's stubs share instructions.
/// Every entry point takes the pool's mutex, and then the allocator's when it maps pages.
class TrampolinePool {
  public:
    /// Whether this build can make trampolines: a supported architecture, and a page size that divides 16 KB.
    static bool available();

    /// Binds a trampoline to `target` and `context`, within reach of everything its allocator returns.
    const void *make(TrampolineKind kind, const void *target, const void *context, Status& status);

    /// Returns a trampoline's slot to the free list; no reference to it may remain.
    /// A call through a disposed slot aborts until the slot is reused.
    bool dispose(const void *trampoline);

    uint64_t liveCount() const;
    uint64_t poolCount() const;
    static size_t entriesPerPage(TrampolineKind kind);

    explicit TrampolinePool(Allocator& allocator);

  private:
    struct PagePair {
        char *data = nullptr; // writable; entry i at data + i * stride
        char *code = nullptr; // r-x remap of the master; stub i at code + i * stride
    };

    struct Pool {
        StubClass stubClass;
        std::vector<PagePair> pages;
        std::vector<void *> freeList;
        size_t nextIndex = 0; // next unused entry in the last page
        uint64_t live = 0;
    };

    Allocator& allocator_;
    mutable std::mutex mutex_;
    Pool pools_[kTrampolineKindCount];
};

} // namespace rdsm

#endif // RDSM_CORE_TRAMPOLINE_H
