/*
 * Copyright 2010-2023 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#pragma once

#include <atomic>
#include <list>
#include <mutex>

#include "ExternalRCRef.hpp"
#include "Memory.h"
#include "RawPtr.hpp"
#include "concurrent/Mutex.hpp"

namespace kotlin::mm {

// Registry for all externally-reference-counted references to objects. Examples:
// * stable references (i.e. always part of the root set)
// * weak references
// * ObjC back references. A mix between stable and weak references
//   created for ObjC part of Kotlin objects. Have a count of external
//   references. When > 0 - stable reference. When = 0 - weak reference.
//
// Consists of 2 global lists and 1 thread local list of `ExternalRCRefImpl`s.
// Each `ExternalRCRefImpl` has a reference `obj_` to an object and an external references counter `rc_`.
// Invariants:
// * `rc_ > 0` -> alive externally referenced object, must be in the root set.
// * `rc_ == 0` -> alive externally unreferenced object, must eventually be out of the root set.
// * `rc_ == disposedMarker` -> the `ExternalRCRefImpl` itself is no longer externally referenced and can be eventually deleted.
// * `rc_` can be increased and decreased by any thread in any state.
//   * In practice 0 -> 1 only happens in mutator threads in runnable state, but the implementation of `ExternalRCRefRegistry`
//     does not depend on it.
// * `ExternalRCRefImpl`s are owned by either a global or a thread-local list. A mutex serializes global consumers.
//   The Rust runtime publishes batches to an atomic pending list without acquiring the consumer mutex.
// * Insertion into the global list happens by moving from thread local list during STW and when a thread gets destroyed.
// * Only the GC thread traverses and removes elements from the global list. Removal happens only if `ExternalRCRefImpl`
//   has `rc_ == disposedMarker` and it's not in the roots list.
// * During global list traversal `ExternalRCRefImpl`s `obj_` referenced may get nulled out by the GC.
// * Insertion into thread local lists happens in runnable state.
// * Removal from thread local list happens during STW and thread destruction.
// * `ExternalRCRefImpl`s are additionally linked into an intrusive global roots list.
// * Any thread in any state can insert into the roots list. Insertion only happens into the head.
// * Only the GC thread can remove from the roots list during root scanning. If after removal
//   the `rc_` of the `ExternalRCRefImpl` is `> 0`, the GC thread will make sure the ref is inserted
//   into the head
// * During roots list traversal all refs to the left are either marked or inserted into the mark queue.
class ExternalRCRefRegistry : private Pinned {
#ifdef KONAN_RUST_RUNTIME
    // Rust serializes weak sweep with the diagnostic iterator. Producers
    // still publish without acquiring the consumer lock.
    struct Mutex {
        std::atomic<bool> busy{false};
        void lock() noexcept;
        void unlock() noexcept;
    };
    static_assert(sizeof(Mutex) == sizeof(SpinLock) && alignof(Mutex) == alignof(SpinLock));
#else
    // TODO: Consider using a real mutex.
    using Mutex = SpinLock;
#endif

public:
#ifdef KONAN_RUST_RUNTIME
    // Rust owns the entries. Keep the enclosing GlobalData layout
    // identical for bitcode modules shared with the C++ runtime.
    struct Chain {
        uintptr_t first = 0;
        RawExternalRCRef* last = nullptr;
        std::atomic<uintptr_t> pending = 0;
    };
    static_assert(sizeof(Chain) == sizeof(std::list<RawExternalRCRef*>));
    static_assert(alignof(Chain) == alignof(std::list<RawExternalRCRef*>));
    static_assert(offsetof(Chain, last) == 8 && offsetof(Chain, pending) == 16);

    const Chain* storage() const noexcept { return &all_; }
    std::atomic<bool>* consumerLock() noexcept { return &mutex_.busy; }
    RawExternalRCRef* rootsHead() noexcept { return rootsHead_; }
    RawExternalRCRef* rootsTail() noexcept { return rootsTail_; }
    using Storage = Chain;
    using Cursor = RawExternalRCRef*;
    using Root = RawExternalRCRef*;
#else
    using Storage = std::list<ExternalRCRefImpl>;
    using Cursor = Storage::iterator;
    using Root = ExternalRCRefImpl*;
#endif

#ifdef KONAN_RUST_RUNTIME
    // A runtime thread borrows its local chain from the Rust attachment.
    // The pointer is opaque to C++ and is only passed back to Rust.
    class Producer : private Pinned {
    public:
        Producer(ExternalRCRefRegistry& registry, Chain* queue) noexcept : owner_(registry), queue_(queue) {}
        Chain* localChain() noexcept { return queue_; }
        const Chain* globalChain() const noexcept { return &owner_.all_; }
        void publish() noexcept;
        void clearForTests() noexcept;
        [[nodiscard("must be manually disposed")]] RawExternalRCRef* createExternalRCRef(KRef obj, int32_t rc) noexcept;

    private:
        ExternalRCRefRegistry& owner_;
        Chain* queue_;
    };

    // Standalone registries have no thread attachment to publish on exit.
    class ThreadQueue : public Producer {
    public:
        explicit ThreadQueue(ExternalRCRefRegistry& registry) noexcept : Producer(registry, &storage_) {}
        ~ThreadQueue() { publish(); }

    private:
        Chain storage_;
    };
#else
    class ThreadQueue : private Pinned {
    public:
        explicit ThreadQueue(ExternalRCRefRegistry& registry) : owner_(registry) {}

        ~ThreadQueue() { publish(); }

        void publish() noexcept {
            std::unique_lock guard(owner_.mutex_);
            RuntimeAssert(owner_.all_.get_allocator() == queue_.get_allocator(), "allocators must match");
            owner_.all_.splice(owner_.all_.end(), std::move(queue_));
        }

        void clearForTests() noexcept {
            for (auto& externalRCRef : queue_) {
                externalRCRef.dispose();
            }
            queue_.clear();
        }

        [[nodiscard("must be manually disposed")]] ExternalRCRefImpl& createExternalRCRefImpl(KRef obj, ExternalRCRefImpl::Rc rc) noexcept {
            AssertThreadState(ThreadState::kRunnable);
            queue_.emplace_back(owner_, obj, rc);
            return queue_.back();
        }

        [[nodiscard("must be manually disposed")]] RawExternalRCRef* createExternalRCRef(KRef obj, int32_t rc) noexcept {
            return createExternalRCRefImpl(obj, rc).toRaw();
        }

    private:
        ExternalRCRefRegistry& owner_;
        Storage queue_;
    };

    using Producer = ThreadQueue;
#endif

    class RootsIterator {
    public:
#ifdef KONAN_RUST_RUNTIME
        KRef operator*() const noexcept;
#else
        KRef operator*() const noexcept {
            // Ignoring rc here. If someone nulls out rc during root
            // scanning, it's okay to be conservative and still make it a root.
            return ref_->objAtomic().load(std::memory_order_relaxed);
        }

#endif
        RootsIterator& operator++() noexcept {
            ref_ = owner_->nextRoot(ref_);
            return *this;
        }

        bool operator==(const RootsIterator& rhs) const noexcept { return ref_ == rhs.ref_; }

        bool operator!=(const RootsIterator& rhs) const noexcept { return !(*this == rhs); }

    private:
        friend class ExternalRCRefRegistry;

        RootsIterator(ExternalRCRefRegistry& owner, Root ref) noexcept : owner_(&owner), ref_(ref) {}

        ExternalRCRefRegistry* owner_;
        Root ref_;
    };

    class RootsIterable : private MoveOnly {
    public:
        RootsIterator begin() const noexcept { return RootsIterator(*owner_, owner_->nextRoot(owner_->rootsHead())); }

        RootsIterator end() const noexcept { return RootsIterator(*owner_, owner_->rootsTail()); }

    private:
        friend class ExternalRCRefRegistry;

        explicit RootsIterable(ExternalRCRefRegistry& owner) noexcept : owner_(&owner) {}

        raw_ptr<ExternalRCRefRegistry> owner_;
    };

    class Iterator {
    public:
#ifdef KONAN_RUST_RUNTIME
        // Diagnostic code can inspect or invalidate slots while holding
        // the iterator lock, without aliasing Rust nodes as C++ objects.
        class Slot {
        public:
            explicit Slot(Cursor ref) noexcept : ref_(ref) {}
            operator KRef() const noexcept;
            Slot& operator=(KRef object) noexcept;
            KRef load(std::memory_order) const noexcept { return *this; }
            void store(KRef object, std::memory_order) noexcept { *this = object; }

        private:
            Cursor ref_;
        };

        Slot operator*() noexcept { return Slot(iterator_); }
        Iterator& operator++() noexcept;
#else
        std_support::atomic_ref<KRef> operator*() noexcept { return iterator_->objAtomic(); }

        Iterator& operator++() noexcept {
            iterator_ = owner_->nextAlive(std::next(iterator_));
            return *this;
        }
#endif

        bool operator==(const Iterator& rhs) const noexcept { return iterator_ == rhs.iterator_; }

        bool operator!=(const Iterator& rhs) const noexcept { return iterator_ != rhs.iterator_; }

    private:
        friend class ExternalRCRefRegistry;
        friend class ExternalRCRefRegistryTest;

        Iterator(ExternalRCRefRegistry& owner, Cursor iterator) noexcept :
            owner_(&owner), iterator_(iterator) {}

        ExternalRCRefRegistry* owner_;
        Cursor iterator_;
    };

    class Iterable : private MoveOnly {
    public:
#ifdef KONAN_RUST_RUNTIME
        Iterator begin() noexcept;
        Iterator end() noexcept { return Iterator(owner_, nullptr); }
#else
        Iterator begin() noexcept { return Iterator(owner_, owner_.nextAlive(owner_.all_.begin())); }
        Iterator end() noexcept { return Iterator(owner_, owner_.all_.end()); }
#endif

    private:
        friend class ExternalRCRefRegistry;

        Iterable(ExternalRCRefRegistry& owner) noexcept : owner_(owner), guard_(owner_.mutex_) {}

        ExternalRCRefRegistry& owner_;
        std::unique_lock<Mutex> guard_;
    };

#ifdef KONAN_RUST_RUNTIME
    enum class Kind { kGlobal, kStandalone };
    explicit ExternalRCRefRegistry(Kind kind = Kind::kStandalone) noexcept;
    ~ExternalRCRefRegistry();
#else
    ExternalRCRefRegistry() noexcept { rootsHead_.nextRoot_.store(&rootsTail_, std::memory_order_relaxed); }
    ~ExternalRCRefRegistry() = default;
#endif

    static ExternalRCRefRegistry& instance() noexcept;

#ifdef KONAN_RUST_RUNTIME
    void clearForTests() noexcept;
#else
    void clearForTests() noexcept {
        rootsHead_.nextRoot_ = &rootsTail_;
        for (auto& ref : all_) {
            // Allow the tests not to run the finalizers for weaks.
            ref.rc_ = ExternalRCRefImpl::disposedMarker;
        }
        all_.clear();
    }
#endif

    // Should be called on the GC thread after all threads have published.
    RootsIterable roots() noexcept { return RootsIterable(*this); }

    // Should be called on the GC thread after marking is complete.
    // Locks the registry and allows safe iteration over it.
    Iterable lockForIter() noexcept { return Iterable(*this); }

private:
    friend class ExternalRCRefRegistryTest;

    Root nextRoot(Root current) noexcept;
#ifndef KONAN_RUST_RUNTIME
    friend class ExternalRCRefImpl;
    Root rootsHead() noexcept { return &rootsHead_; }
    Root rootsTail() noexcept { return &rootsTail_; }
    // Erase `ref` from the roots list. `prev` is the current guess of the ref
    // previous to `ref`. Returns two refs between which `ref` was deleted.
    std::pair<ExternalRCRefImpl*, ExternalRCRefImpl*> eraseFromRoots(ExternalRCRefImpl* prev, ExternalRCRefImpl* ref) noexcept;
    void insertIntoRootsHead(ExternalRCRefImpl& ref) noexcept;
    // Return the next undisposed ref, cleaning up the disposed in the process.
    std::list<ExternalRCRefImpl>::iterator nextAlive(std::list<ExternalRCRefImpl>::iterator it) noexcept;

    // TODO: Iteration over `all_` will be slow, because it's `std::list`
    //       collected at different times from different threads, and so the refs
    //       are all over the memory. Consider using custom allocator for that.
#endif
    Storage all_;
    Mutex mutex_;
#ifdef KONAN_RUST_RUNTIME
    Root rootsHead_;
    Root rootsTail_;
    // Keep the 24 bytes occupied by the C++ sentinel in GlobalData.
    [[maybe_unused]] std::byte padding_[sizeof(void*)];
#else
    ExternalRCRefImpl rootsHead_{};
    // Keep the nontrivial destructor out of modules shared with the Rust runtime.
    static ExternalRCRefImpl rootsTail_;
#endif
};

} // namespace kotlin::mm
