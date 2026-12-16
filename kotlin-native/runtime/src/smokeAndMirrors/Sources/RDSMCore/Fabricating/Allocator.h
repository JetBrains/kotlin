// One allocator is one region of at most 2 GB, within which every relative pointer this library emits resolves.

#ifndef RDSM_CORE_ALLOCATOR_H
#define RDSM_CORE_ALLOCATOR_H

#include "Fabricating/Registry.h"

#include <cstddef>
#include <cstdint>
#include <mutex>
#include <string_view>
#include <utility>
#include <vector>

namespace rdsm {

class TrampolinePool;

struct StubClass {
    const void *master = nullptr;
    size_t stride = 0;
};

/// The append-only fabrication allocator. Every entry point takes its mutex.
class Allocator {
  public:
    /// The distance from a stub to its data entry. TrampolineMaster.cpp encodes it in every stub.
    static constexpr size_t kStubPageSize = 16384;

    /// The reach of an int32_t relative pointer.
    static constexpr size_t kMaxRegionSize = size_t(2) << 30;

    static constexpr size_t kMinRegionSize = size_t(2) << 20;

    /// Immortal.
    static Allocator& shared();

    /// Reserves a new region of `regionSize` bytes as an rdsm_allocator_t object, at +1, or returns null with
    /// `status` set. The size is rounded down to kStubPageSize and capped at kMaxRegionSize; one below
    /// kMinRegionSize fails.
    ///
    /// The first byte or stub page it returns pins it for the life of the process.
    static void *create(uint64_t regionSize, Status& status);

    /// Public for newObject; construct only through create() and shared(). `regionSize` is already rounded and
    /// capped.
    explicit Allocator(size_t regionSize);
    ~Allocator();
    Allocator(const Allocator&) = delete;
    Allocator& operator=(const Allocator&) = delete;

    void *object() const { return object_; }


    /// Room for one fabrication, committed up front, so a full region or a kernel rejection surfaces before any
    /// write.
    /// Hold it for as long as the fabrication emits.
    class Reservation {
      public:
        /// Converts to false, with `status` set, when the room can't be had.
        Reservation(Allocator& allocator, size_t bytes, Status& status);
        ~Reservation();
        Reservation(const Reservation&) = delete;
        Reservation& operator=(const Reservation&) = delete;

        explicit operator bool() const { return granted_; }

        /// Leaves `bytes` reserved past this object's end, for allocateKept.
        void keep(size_t bytes) { kept_ += bytes; }

      private:
        friend class Allocator;
        Allocator& allocator_;
        size_t bytes_;
        size_t kept_ = 0;
        bool granted_ = false;
#ifdef RDSM_DEBUG_CHECKS
        size_t consumed_ = 0;
        Reservation *enclosing_ = nullptr;
#endif
    };

    /// Allocates from the calling fabrication's reservation.
    /// Aborts when the region runs out, which takes a bound too small.
    void *allocate(size_t size, size_t align);

    /// Allocates from room a reservation kept, releasing `kept` bytes of it.
    void *allocateKept(size_t size, size_t align, size_t kept);

    /// For test hooks that fill a region.
    void *allocateUnreserved(size_t size, size_t align);

    template <typename T, typename... Args> T *emit(Args&&...args) {
        void *mem = allocate(sizeof(T), alignof(T));
        return ::new (mem) T(std::forward<Args>(args)...);
    }

    /// A pointer-sized cell holding `value`, for an indirect relative pointer to a target out of reach.
    const void **emitCell(const void *value);

    const char *emitCString(std::string_view s);

    /// Whether `bytes` can still be served, at the moment of asking.
    bool hasHeadroom(size_t bytes) const;


    /// Returns `target`, or a passthrough veneer near `fieldAddr` when `target` is out of relative-pointer reach.
    /// A CompactFunctionPointer has no indirect form, so every code reference goes through this.
    const void *reachableCode(const void *fieldAddr, const void *target, Status& status);


    /// A writable data page and, exactly kStubPageSize above it, a read-execute remap of a master code page.
    struct StubPages {
        char *data = nullptr;
        char *code = nullptr;
    };

    /// The code is a copy-on-write remap of the signed master, never writable, which hardened runtime permits.
    bool mapStubPages(const void *master, StubPages& out, Status& status);

    TrampolinePool& trampolines();

    // These abort rather than truncate an offset.

    static bool isRelativeDirectReachable(const void *fieldAddr, const void *target);

    static int32_t relativeDirect(const void *fieldAddr, const void *target);

    /// The indirect bit is set.
    static int32_t relativeIndirectable(const void *fieldAddr, const void *cellAddr);

    /// Cells for indirect references the runtime authenticates on arm64e, to a context descriptor and to a method
    /// descriptor. The referent must be raw.
    const void **emitDescriptorCell(const void *descriptor);
    const void **emitMethodDescriptorCell(const void *methodDescriptor);


    struct Stats {
        uint64_t reserved;
        uint64_t committed;
        uint64_t used;
        uint64_t stubPages;
        uint64_t veneers;
        uint64_t headroom;
    };
    Stats stats() const;

    /// False only when the region could not be placed.
    bool canHostStubs() const;

    /// This allocator's region, or {nullptr, 0} if it could not be placed.
    void regionExtent(const void *& base, uint64_t& size) const;

    /// An address inside this library's image.
    static intptr_t imageAnchor();

  private:
    friend Allocator *newAllocator(size_t regionSize);

    // Pins the allocator for the life of the process. Called with mutex_ held.
    void pinLocked();

    void *allocateLocked(size_t size, size_t align);
    bool reserveRegionLocked(size_t regionSize);
    bool reserveBytesLocked(size_t bytes, Status& status);
    bool ensureCommittedLocked(size_t upTo);
    uint64_t headroomLocked() const;

    mutable std::mutex mutex_;

    // Data grows up from base_, and stub page pairs grow down from base_ + size_.
    unsigned char *base_ = nullptr;
    size_t size_ = 0;
    size_t dataUsed_ = 0;
    size_t stubUsed_ = 0;
    // Outstanding reservations. A reservation's own allocations stay counted until it ends, so this can overstate.
    size_t reserved_ = 0;
    size_t committedTo_ = 0; // granule-rounded
    uint64_t stubPairs_ = 0;

    // Separate from mutex_: reachableCode calls into the pool, whose mapStubPages takes mutex_.
    mutable std::mutex veneerMutex_;
    std::vector<std::pair<const void *, const void *>> veneers_;

    TrampolinePool *trampolines_ = nullptr;

    void *object_ = nullptr;
    bool pinned_ = false;
};

/// Resolves an rdsm_allocator_t; null means the default.
Allocator& resolveAllocator(void *handle);

/// What a Reservation counts. An underestimate aborts once the region is nearly full.
namespace headroom {
/// A fabrication's fixed records, with their alignment padding.
constexpr size_t kBase = 4096;
/// One field, case, override, requirement, or Objective-C member, strings aside: its records, cells, and padding.
constexpr size_t kPerMember = 128;
/// Room a reservation leaves free, so a fabrication that does go ahead normally finds its trampoline pages.
constexpr size_t kStubAllowance = 6 * Allocator::kStubPageSize;

constexpr size_t forString(std::string_view s) {
    return s.size() + 1;
}
} // namespace headroom

} // namespace rdsm
#endif // RDSM_CORE_ALLOCATOR_H
