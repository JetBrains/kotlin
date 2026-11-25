#if defined(__LP64__)

#include "Fabricating/Allocator.h"
#include "rdsm/internal.h"
#include <rdsm/object.hpp>

#include "Fabricating/Trampoline.h"
#include "Util/PointerAuth.h"
#include "rdsm/allocator.h"
#include "rdsm/testing.h"

#include <TargetConditionals.h>
#include <mach/mach.h>
#include <mach/vm_map.h>
#include <dlfcn.h>

#include <algorithm>
#include <atomic>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <new>

// The default allocator's region size in bytes, which a build may set.
#ifndef RDSM_DEFAULT_ALLOCATOR_ARENA_SIZE
#if TARGET_OS_OSX || TARGET_OS_MACCATALYST
#define RDSM_DEFAULT_ALLOCATOR_ARENA_SIZE (size_t(2) << 30)
#else
#define RDSM_DEFAULT_ALLOCATOR_ARENA_SIZE (size_t(64) << 20)
#endif
#endif

namespace rdsm {

namespace {

constexpr size_t kCommitGranule = 1u << 20;

static_assert(Allocator::kMaxRegionSize - 1 <= size_t(INT32_MAX), "the region must fit an int32_t relative pointer");
static_assert(
    (RDSM_DEFAULT_ALLOCATOR_ARENA_SIZE) >= Allocator::kMinRegionSize &&
        (RDSM_DEFAULT_ALLOCATOR_ARENA_SIZE) <= Allocator::kMaxRegionSize,
    "RDSM_DEFAULT_ALLOCATOR_ARENA_SIZE must be between 2 MB and 2 GB"
);

/// Rounds `requested` down to whole stub pages and caps it at kMaxRegionSize, or returns 0 below kMinRegionSize.
size_t regionSizeFor(uint64_t requested) {
    if (requested < Allocator::kMinRegionSize)
        return 0;
    uint64_t capped = std::min<uint64_t>(requested, Allocator::kMaxRegionSize);
    return static_cast<size_t>(capped) & ~(Allocator::kStubPageSize - 1);
}

/// Forces every code reference through a veneer, for tests: whether a run needs veneers depends on placement.
thread_local bool gForceVeneers = false;

size_t alignUp(size_t value, size_t align) {
    return (value + align - 1) & ~(align - 1);
}

// Aligns an absolute address, so the result is aligned whatever the base's alignment.
uintptr_t alignUpAddress(uintptr_t address, size_t align) {
    return (address + align - 1) & ~(static_cast<uintptr_t>(align) - 1);
}

} // namespace

#ifdef RDSM_DEBUG_CHECKS
/// The innermost reservation on this thread, so a debug build can catch a bound that's too small.
thread_local Allocator::Reservation *currentReservation = nullptr;
#endif

Allocator::Allocator(size_t regionSize) {
    std::lock_guard<std::mutex> lock(mutex_);
    reserveRegionLocked(regionSize);
}

Allocator::~Allocator() {
    // Only an allocator that never handed anything out gets here; the first allocation pins it.
    if (base_)
        vm_deallocate(mach_task_self(), reinterpret_cast<vm_address_t>(base_), size_);
}

void Allocator::pinLocked() {
    if (pinned_)
        return;
    pinned_ = true;
    rdsm_retain(object_);
}

Allocator *newAllocator(size_t regionSize) {
    void *object = newObject<Allocator>(regionSize);
    Allocator *state = stateOf<Allocator>(object);
    state->object_ = object;
    return state;
}

Allocator& Allocator::shared() {
    static Allocator *instance = [] {
        Allocator *made = newAllocator(regionSizeFor(RDSM_DEFAULT_ALLOCATOR_ARENA_SIZE));
        rdsm_retain(made->object());
        return made;
    }();
    return *instance;
}

void *Allocator::create(uint64_t regionSize, Status& status) {
    size_t size = regionSizeFor(regionSize);
    if (size == 0) {
        status = Status{"the requested region is smaller than 2 MB", RDSM_ERRORS_ALLOCATOR + 12};
        return nullptr;
    }
    Allocator *made = newAllocator(size);
    if (!made->canHostStubs()) {
        status = Status{"could not reserve the region's address space", RDSM_ERRORS_ALLOCATOR + 1};
        rdsm_release(made->object());
        return nullptr;
    }
    return made->object();
}

intptr_t Allocator::imageAnchor() {
    Dl_info info;
    void *self = reinterpret_cast<void *>(&Allocator::imageAnchor);
    if (dladdr(self, &info) && info.dli_fbase) {
        return reinterpret_cast<intptr_t>(info.dli_fbase);
    }
    return reinterpret_cast<intptr_t>(self);
}

bool Allocator::reserveRegionLocked(size_t regionSize) {
    // A PROT_NONE reservation costs no memory. Its maximum protection is RWX so stub pages can be remapped over
    // it; some configurations reject that, so fall back to RW, and mapStubPages then deallocates before mapping.
    vm_address_t placed = 0;
    kern_return_t kr = vm_map(
        mach_task_self(),
        &placed,
        regionSize,
        0,
        VM_FLAGS_ANYWHERE,
        MEMORY_OBJECT_NULL,
        0,
        FALSE,
        VM_PROT_NONE,
        VM_PROT_READ | VM_PROT_WRITE | VM_PROT_EXECUTE,
        VM_INHERIT_DEFAULT
    );
    if (kr != KERN_SUCCESS) {
        placed = 0;
        kr = vm_map(
            mach_task_self(),
            &placed,
            regionSize,
            0,
            VM_FLAGS_ANYWHERE,
            MEMORY_OBJECT_NULL,
            0,
            FALSE,
            VM_PROT_NONE,
            VM_PROT_READ | VM_PROT_WRITE,
            VM_INHERIT_DEFAULT
        );
    }
    if (kr != KERN_SUCCESS)
        return false;

    base_ = reinterpret_cast<unsigned char *>(placed);
    size_ = regionSize;
    return true;
}

bool Allocator::ensureCommittedLocked(size_t upTo) {
    if (upTo <= committedTo_)
        return true;
    size_t newCommitted = alignUp(upTo, kCommitGranule);
    // The stub half's pages are mapped one by one, with protections a commit would overwrite.
    size_t dataCeiling = size_ - stubUsed_;
    if (newCommitted > dataCeiling)
        newCommitted = dataCeiling;
    size_t delta = newCommitted - committedTo_;
    if (delta == 0)
        return true;

    kern_return_t kr = vm_protect(
        mach_task_self(),
        reinterpret_cast<vm_address_t>(base_ + committedTo_),
        delta,
        FALSE,
        VM_PROT_READ | VM_PROT_WRITE
    );
    if (kr != KERN_SUCCESS)
        return false;
    committedTo_ = newCommitted;
    return true;
}

bool Allocator::reserveBytesLocked(size_t bytes, Status& status) {
    if (!base_) {
        status = Status{"this allocator has no region", RDSM_ERRORS_ALLOCATOR + 2};
        return false;
    }
    if (headroomLocked() < bytes + headroom::kStubAllowance) {
        status = Status{
            "the allocator is full; fabricate into a new one from rdsm_allocator_create",
            RDSM_ERRORS_ALLOCATOR + 3
        };
        return false;
    }
    if (!ensureCommittedLocked(dataUsed_ + reserved_ + bytes)) {
        status = Status{"the kernel rejected to commit the allocator's pages", RDSM_ERRORS_ALLOCATOR + 4};
        return false;
    }
    reserved_ += bytes;
    return true;
}

Allocator::Reservation::Reservation(Allocator& allocator, size_t bytes, Status& status)
    : allocator_(allocator), bytes_(bytes) {
    std::lock_guard<std::mutex> lock(allocator_.mutex_);
    granted_ = allocator_.reserveBytesLocked(bytes, status);
#ifdef RDSM_DEBUG_CHECKS
    enclosing_ = currentReservation;
    currentReservation = this;
#endif
}

Allocator::Reservation::~Reservation() {
#ifdef RDSM_DEBUG_CHECKS
    if (consumed_ > bytes_ - kept_)
        fatal("a fabrication emitted more than its reservation counted");
    currentReservation = enclosing_;
#endif
    if (granted_) {
        std::lock_guard<std::mutex> lock(allocator_.mutex_);
        allocator_.reserved_ -= bytes_ - kept_;
    }
}

void *Allocator::allocateLocked(size_t size, size_t align) {
    if (!base_)
        return nullptr;
    auto base = reinterpret_cast<uintptr_t>(base_);
    uintptr_t candidate = alignUpAddress(base + dataUsed_, align);
    size_t offset = static_cast<size_t>(candidate - base);
    if (offset + size > size_ - stubUsed_)
        return nullptr;
    if (!ensureCommittedLocked(offset + size))
        return nullptr;
    dataUsed_ = offset + size;
    pinLocked();
    return reinterpret_cast<void *>(candidate);
}

void *Allocator::allocate(size_t size, size_t align) {
    std::lock_guard<std::mutex> lock(mutex_);
#ifdef RDSM_DEBUG_CHECKS
    if (!currentReservation || &currentReservation->allocator_ != this)
        fatal("a fabrication emitted without a reservation");
    size_t usedBefore = dataUsed_;
#endif
    void *result = allocateLocked(size, align);
    if (!result)
        fatal("a fabrication outran its reservation");
#ifdef RDSM_DEBUG_CHECKS
    currentReservation->consumed_ += dataUsed_ - usedBefore;
#endif
    return result;
}

void *Allocator::allocateKept(size_t size, size_t align, size_t kept) {
    std::lock_guard<std::mutex> lock(mutex_);
    reserved_ -= kept;
    void *result = allocateLocked(size, align);
    if (!result)
        fatal("a kept reservation outran the region");
    return result;
}

void *Allocator::allocateUnreserved(size_t size, size_t align) {
    std::lock_guard<std::mutex> lock(mutex_);
    void *result = allocateLocked(size, align);
    if (!result)
        fatal("a test hook outran the region");
    return result;
}

uint64_t Allocator::headroomLocked() const {
    if (!base_)
        return 0;
    size_t taken = stubUsed_ + dataUsed_ + reserved_;
    return taken < size_ ? size_ - taken : 0;
}

bool Allocator::hasHeadroom(size_t bytes) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return headroomLocked() >= bytes;
}

const void *Allocator::reachableCode(const void *fieldAddr, const void *code, Status& status) {
    if (!code) {
        status = Status{"null code target", RDSM_ERRORS_ALLOCATOR + 5};
        return nullptr;
    }
    const void *target = rawCodeAddress(code);
    if (isRelativeDirectReachable(fieldAddr, target) && !gForceVeneers)
        return target;

    std::lock_guard<std::mutex> lock(veneerMutex_);
    // One veneer per target serves the whole region.
    for (const auto& entry : veneers_)
        if (entry.first == target)
            return entry.second;

    const void *veneer = trampolines().make(TrampolineKind::Passthrough, target, nullptr, status);
    if (!veneer)
        return nullptr;
    veneers_.emplace_back(target, veneer);
    return veneer;
}

bool Allocator::mapStubPages(const void *master, StubPages& out, Status& status) {
    if (!master) {
        status = Status{"this build cannot make trampolines", RDSM_ERRORS_ALLOCATOR + 6};
        return false;
    }

    std::lock_guard<std::mutex> lock(mutex_);
    if (!base_) {
        status = Status{"this allocator has no region", RDSM_ERRORS_ALLOCATOR + 7};
        return false;
    }

    // Stub pairs must stay above what data has used or reserved; committed pages past that can be taken over.
    size_t needed = 2 * kStubPageSize;
    if (stubUsed_ + needed > size_ - std::min(size_, dataUsed_ + reserved_)) {
        status = Status{"the region has no room for another trampoline page pair", RDSM_ERRORS_ALLOCATOR + 8};
        return false;
    }

    size_t offset = size_ - stubUsed_ - needed;
    auto dataAddr = reinterpret_cast<vm_address_t>(base_ + offset);
    vm_address_t codeAddr = dataAddr + kStubPageSize;

    // From here on the reservation is no longer untouched, whatever happens.
    pinLocked();

    kern_return_t kr = vm_protect(mach_task_self(), dataAddr, kStubPageSize, FALSE, VM_PROT_READ | VM_PROT_WRITE);
    if (kr != KERN_SUCCESS) {
        status = Status{"could not make a stub data page writable", RDSM_ERRORS_ALLOCATOR + 9};
        return false;
    }

    vm_prot_t cur = VM_PROT_NONE, max = VM_PROT_NONE;
    vm_address_t placed = codeAddr;
    kr = vm_remap(
        mach_task_self(),
        &placed,
        kStubPageSize,
        /*mask*/ 0,
        VM_FLAGS_FIXED | VM_FLAGS_OVERWRITE,
        mach_task_self(),
        reinterpret_cast<vm_address_t>(master),
        /*copy*/ TRUE,
        &cur,
        &max,
        VM_INHERIT_NONE
    );
    if (kr != KERN_SUCCESS) {
        // A reservation with maximum protection RW rejects an executable overwrite, so deallocate the page and
        // map into the hole, under this allocator's lock.
        vm_deallocate(mach_task_self(), codeAddr, kStubPageSize);
        placed = codeAddr;
        kr = vm_remap(
            mach_task_self(),
            &placed,
            kStubPageSize,
            0,
            VM_FLAGS_FIXED,
            mach_task_self(),
            reinterpret_cast<vm_address_t>(master),
            TRUE,
            &cur,
            &max,
            VM_INHERIT_NONE
        );
    }
    if (kr != KERN_SUCCESS || placed != codeAddr) {
        status = Status{"vm_remap of the master code page failed", RDSM_ERRORS_ALLOCATOR + 10};
        return false;
    }
    if (!(cur & VM_PROT_EXECUTE)) {
        status = Status{"remapped page came back non-executable", RDSM_ERRORS_ALLOCATOR + 11};
        return false;
    }

    stubUsed_ += needed;
    committedTo_ = std::min(committedTo_, offset);
    ++stubPairs_;
    out.data = reinterpret_cast<char *>(dataAddr);
    out.code = reinterpret_cast<char *>(codeAddr);
    return true;
}

TrampolinePool& Allocator::trampolines() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!trampolines_) {
        trampolines_ = new TrampolinePool(*this);
    }
    return *trampolines_;
}

const void **Allocator::emitCell(const void *value) {
    void *mem = allocate(sizeof(const void *), alignof(const void *));
    auto *cell = static_cast<const void **>(mem);
    *cell = value;
    return cell;
}

const void **Allocator::emitDescriptorCell(const void *descriptor) {
    void *mem = allocate(sizeof(const void *), alignof(const void *));
    auto *cell = reinterpret_cast<const void *__ptrauth_swift_type_descriptor *>(mem);
    *cell = descriptor;
    return reinterpret_cast<const void **>(cell);
}

const void **Allocator::emitMethodDescriptorCell(const void *methodDescriptor) {
    void *mem = allocate(sizeof(const void *), alignof(const void *));
    auto *cell = reinterpret_cast<const void *__ptrauth_swift_method_descriptor_reference *>(mem);
    *cell = methodDescriptor;
    return reinterpret_cast<const void **>(cell);
}

const char *Allocator::emitCString(std::string_view s) {
    void *mem = allocate(s.size() + 1, 1);
    char *buf = static_cast<char *>(mem);
    if (!s.empty())
        std::memcpy(buf, s.data(), s.size());
    buf[s.size()] = '\0';
    return buf;
}

bool Allocator::isRelativeDirectReachable(const void *fieldAddr, const void *target) {
    auto delta = reinterpret_cast<intptr_t>(target) - reinterpret_cast<intptr_t>(fieldAddr);
    return delta <= INT32_MAX && delta >= INT32_MIN;
}

int32_t Allocator::relativeDirect(const void *fieldAddr, const void *target) {
    auto delta = reinterpret_cast<intptr_t>(target) - reinterpret_cast<intptr_t>(fieldAddr);
    if (delta > INT32_MAX || delta < INT32_MIN) {
        fatal("relativeDirect: the target is out of the field's 2 GB reach");
    }
    return static_cast<int32_t>(delta);
}

int32_t Allocator::relativeIndirectable(const void *fieldAddr, const void *cellAddr) {
    auto delta = reinterpret_cast<intptr_t>(cellAddr) - reinterpret_cast<intptr_t>(fieldAddr);
    if (delta & 1) {
        fatal("relativeIndirectable: cell not 2-byte aligned relative to field");
    }
    intptr_t encoded = delta | 1;
    if (encoded > INT32_MAX || encoded < INT32_MIN) {
        fatal("relativeIndirectable: cell out of +/-2GB range of field");
    }
    return static_cast<int32_t>(encoded);
}

Allocator::Stats Allocator::stats() const {
    uint64_t veneerCount;
    {
        std::lock_guard<std::mutex> lock(veneerMutex_);
        veneerCount = veneers_.size();
    }
    std::lock_guard<std::mutex> lock(mutex_);
    return Stats{
        base_ ? uint64_t(size_) : 0,
        static_cast<uint64_t>(committedTo_) + static_cast<uint64_t>(stubUsed_),
        static_cast<uint64_t>(dataUsed_) + static_cast<uint64_t>(stubUsed_),
        stubPairs_,
        veneerCount,
        headroomLocked()
    };
}

bool Allocator::canHostStubs() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return base_ != nullptr;
}

void Allocator::regionExtent(const void *& base, uint64_t& size) const {
    std::lock_guard<std::mutex> lock(mutex_);
    base = base_;
    size = base_ ? size_ : 0;
}

Allocator& resolveAllocator(void *handle) {
    return handle ? *stateOf<Allocator>(handle) : Allocator::shared();
}

} // namespace rdsm


extern "C" rdsm_allocator_t rdsm_allocator_default(void) {
    return static_cast<rdsm_allocator_t>(rdsm::Allocator::shared().object());
}

extern "C" rdsm_allocator_t rdsm_allocator_create(const rdsm_allocator_options_t *options, rdsm_error_t *error) {
    rdsm::Status status;
    uint64_t size = options && options->size ? options->size : rdsm::Allocator::kMaxRegionSize;
    void *result = rdsm::Allocator::create(size, status);
    if (error) {
        error->message = status.message;
        error->code = status.code;
    }
    return static_cast<rdsm_allocator_t>(result);
}

extern "C" void rdsm_allocator_stats(rdsm_allocator_t allocator, rdsm_allocator_stats_t *out) {
    if (!out)
        return;
    rdsm::Allocator::Stats s = rdsm::resolveAllocator(allocator).stats();
    out->reserved = s.reserved;
    out->committed = s.committed;
    out->used = s.used;
    out->stubPages = s.stubPages;
    out->veneers = s.veneers;
    out->headroom = s.headroom;
}

extern "C" bool rdsm_allocator_has_headroom(rdsm_allocator_t allocator, uint64_t bytes) {
    return rdsm::resolveAllocator(allocator).hasHeadroom(static_cast<size_t>(bytes));
}

extern "C" bool rdsm_allocator_can_host_stubs(rdsm_allocator_t allocator) {
    return rdsm::resolveAllocator(allocator).canHostStubs();
}

extern "C" void *_rdsm_test_allocator_emit(rdsm_allocator_t allocator, size_t size, size_t align) {
    return rdsm::resolveAllocator(allocator).allocateUnreserved(size, align);
}

extern "C" const char *_rdsm_test_allocator_emit_cstring(rdsm_allocator_t allocator, const char *s) {
    std::string_view text = s ? std::string_view(s) : std::string_view();
    rdsm::Allocator& target = rdsm::resolveAllocator(allocator);
    rdsm::Status status;
    rdsm::Allocator::Reservation room(target, rdsm::headroom::forString(text), status);
    return room ? target.emitCString(text) : nullptr;
}

extern "C" void *_rdsm_test_allocator_emit_cell(rdsm_allocator_t allocator, const void *value) {
    rdsm::Allocator& target = rdsm::resolveAllocator(allocator);
    rdsm::Status status;
    rdsm::Allocator::Reservation room(target, sizeof(const void *) * 2, status);
    return room ? const_cast<void *>(static_cast<const void *>(target.emitCell(value))) : nullptr;
}

extern "C" intptr_t _rdsm_test_allocator_image_anchor(void) {
    return rdsm::Allocator::imageAnchor();
}

extern "C" void rdsm_debug_force_veneers(bool enabled) {
    rdsm::gForceVeneers = enabled;
}

extern "C" bool rdsm_debug_veneers_forced(void) {
    return rdsm::gForceVeneers;
}

extern "C" void _rdsm_test_allocator_region(rdsm_allocator_t allocator, uintptr_t *base, uint64_t *size) {
    const void *b = nullptr;
    uint64_t s = 0;
    rdsm::resolveAllocator(allocator).regionExtent(b, s);
    if (base)
        *base = reinterpret_cast<uintptr_t>(b);
    if (size)
        *size = s;
}

#endif // defined(__LP64__)
