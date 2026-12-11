// The strides and data offsets here must agree with TrampolineMaster.cpp.

#if defined(__LP64__)

#include "Fabricating/Trampoline.h"
#include "Util/PointerAuth.h"
#include "rdsm/internal.h"

#include <mach/mach.h>

#include <cstdio>
#include <cstdlib>

#if defined(__arm64__) || defined(__aarch64__) || defined(__x86_64__)
#define RDSM_TRAMPOLINE_SUPPORTED 1
extern "C" {
extern const char rdsm_trampoline_master_replace_self[];
extern const char rdsm_trampoline_master_self_first[];
extern const char rdsm_trampoline_master_passthrough[];
extern const char rdsm_trampoline_master_replace_second_argument[];
}
#else
#define RDSM_TRAMPOLINE_SUPPORTED 0
#endif

namespace rdsm {

namespace {

constexpr size_t kPageSize = Allocator::kStubPageSize;

/// Stride of the adapting variants: the next power of two above the longest stub.
constexpr size_t kAdapterStride = 64;
/// Stride of the pass-through veneer, 16 on both architectures so entriesPerPage is the same.
constexpr size_t kVeneerStride = 16;

constexpr size_t strideFor(TrampolineKind kind) {
    return kind == TrampolineKind::Passthrough ? kVeneerStride : kAdapterStride;
}

const void *masterFor(TrampolineKind kind) {
#if RDSM_TRAMPOLINE_SUPPORTED
    switch (kind) {
    case TrampolineKind::ReplaceSelf: return rdsm_trampoline_master_replace_self;
    case TrampolineKind::SelfFirst: return rdsm_trampoline_master_self_first;
    case TrampolineKind::Passthrough: return rdsm_trampoline_master_passthrough;
    case TrampolineKind::ReplaceSecondArgument: return rdsm_trampoline_master_replace_second_argument;
    }
#endif
    (void)kind;
    return nullptr;
}

/// Installed in a disposed slot, so a stale call aborts here. It reads no arguments, so any convention can call it.
[[noreturn]] void trampolinePoison() {
    fatal("a disposed trampoline was called");
}

/// The data a stub reads: the target at +0, the context at +8.
struct DataEntry {
    const void *target;
    const void *context;
};

bool validateMasterLayout(const void *master) {
    // vm_remap needs its source aligned to vm_page_size. On x86_64 the linker lowers the masters' alignment to
    // 4096, __TEXT's maximum there.
    return master && vm_page_size != 0 && (reinterpret_cast<uintptr_t>(master) % vm_page_size) == 0;
}

} // namespace

TrampolinePool::TrampolinePool(Allocator& allocator) : allocator_(allocator) {
    for (size_t i = 0; i < kTrampolineKindCount; ++i) {
        auto kind = static_cast<TrampolineKind>(i);
        pools_[i].stubClass = StubClass{masterFor(kind), strideFor(kind)};
    }
}

bool TrampolinePool::available() {
#if RDSM_TRAMPOLINE_SUPPORTED
    // kPageSize is the distance the masters encode, not the hardware page size; any page size that divides it
    // works. A larger page would put the data and code pages in one hardware page, sharing protections.
    return validateMasterLayout(rdsm_trampoline_master_replace_self) &&
        validateMasterLayout(rdsm_trampoline_master_self_first) &&
        validateMasterLayout(rdsm_trampoline_master_passthrough) &&
        validateMasterLayout(rdsm_trampoline_master_replace_second_argument) && vm_page_size <= kPageSize &&
        (kPageSize % vm_page_size) == 0;
#else
    return false;
#endif
}

size_t TrampolinePool::entriesPerPage(TrampolineKind kind) {
    return kPageSize / strideFor(kind);
}

const void *TrampolinePool::make(TrampolineKind kind, const void *target, const void *context, Status& status) {
    if (!target) {
        status = Status{"null target function", RDSM_ERRORS_TRAMPOLINE + 1};
        return nullptr;
    }
    if (!available()) {
        status = Status{"this build cannot make trampolines", RDSM_ERRORS_TRAMPOLINE + 2};
        return nullptr;
    }

    std::lock_guard<std::mutex> guard(mutex_);
    Pool& pool = pools_[static_cast<size_t>(kind)];
    const size_t stride = pool.stubClass.stride;

    void *slot = nullptr;
    if (!pool.freeList.empty()) {
        slot = pool.freeList.back();
        pool.freeList.pop_back();
    }

    if (!slot) {
        size_t entriesPerPage = kPageSize / stride;
        if (pool.pages.empty() || pool.nextIndex >= entriesPerPage) {
            Allocator::StubPages pages;
            if (!allocator_.mapStubPages(pool.stubClass.master, pages, status))
                return nullptr;
            pool.pages.push_back(PagePair{pages.data, pages.code});
            pool.nextIndex = 0;
        }
        slot = pool.pages.back().code + pool.nextIndex * stride;
        ++pool.nextIndex;
    }

    auto *entry = reinterpret_cast<DataEntry *>(static_cast<char *>(slot) - kPageSize);
    entry->target = rawCodeAddress(target); // the stubs branch with an unauthenticated `br`/`blr`
    entry->context = context;
    ++pool.live;
    return slot;
}

bool TrampolinePool::dispose(const void *trampoline) {
    if (!trampoline)
        return false;

    std::lock_guard<std::mutex> guard(mutex_);
    for (Pool& pool : pools_) {
        for (const PagePair& pair : pool.pages) {
            auto address = reinterpret_cast<uintptr_t>(trampoline);
            auto base = reinterpret_cast<uintptr_t>(pair.code);
            if (address < base || address >= base + kPageSize)
                continue;
            if ((address - base) % pool.stubClass.stride != 0)
                return false; // interior of a stub: not a handle we issued

            auto *entry =
                reinterpret_cast<DataEntry *>(const_cast<char *>(static_cast<const char *>(trampoline)) - kPageSize);
            if (entry->target == reinterpret_cast<const void *>(&trampolinePoison))
                return false; // already disposed; do not double-free the slot

            entry->target = reinterpret_cast<const void *>(&trampolinePoison);
            entry->context = nullptr;
            pool.freeList.push_back(const_cast<void *>(trampoline));
            --pool.live;
            return true;
        }
    }
    return false;
}

uint64_t TrampolinePool::liveCount() const {
    std::lock_guard<std::mutex> guard(mutex_);
    uint64_t total = 0;
    for (const Pool& pool : pools_)
        total += pool.live;
    return total;
}

uint64_t TrampolinePool::poolCount() const {
    std::lock_guard<std::mutex> guard(mutex_);
    uint64_t total = 0;
    for (const Pool& pool : pools_)
        total += pool.pages.size();
    return total;
}

} // namespace rdsm

#endif  // defined(__LP64__)
