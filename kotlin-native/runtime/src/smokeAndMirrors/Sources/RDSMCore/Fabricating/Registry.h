#ifndef RDSM_CORE_REGISTRY_H
#define RDSM_CORE_REGISTRY_H


#include "Fabricating/Status.h"

#include <cstdint>
#include <functional>
#include <mutex>
#include <unordered_set>
#include <utility>
#include <vector>

namespace rdsm {

class Allocator;

/// A flush makes one registration call per allocator, since each record must be within reach of its descriptor.
class Registry {
  public:
    static constexpr const char *kAlreadyCommitted = "this type already has a fabricated conformance to this protocol";

    static Registry& shared();

    Registry(const Registry&) = delete;
    Registry& operator=(const Registry&) = delete;

    /// One conformance to commit.
    /// `bound` runs after a successful `validate`, and `write` emits under a reservation.
    struct BatchItem {
        const void *target;
        const void *protocol;
        Allocator *allocator;
        std::function<Status()> validate;
        std::function<size_t()> bound;
        std::function<const void *(Status&)> write;
    };

    /// Under the lock: fails for a pair already committed; otherwise validates, writes, queues, and maybe flushes.
    Status commit(const BatchItem& item);

    /// A Boolean value that indicates whether the pair has committed, whether or not it has flushed yet.
    bool hasCommitted(const void *target, const void *protocol) const;

    /// A no-op, not counted, when nothing is pending.
    void flush();

    /// Turning auto-flush back on flushes.
    void setAutoFlush(bool enabled);

    uint64_t flushCount() const;

    /// Every conformance descriptor committed so far, in commit order.
    std::vector<const void *> fabricatedConformances() const;

    struct BatchResult {
        std::vector<Status> statuses; // one per item, in order
        // Both read under the batch's own lock hold, so their difference counts only its flush.
        uint64_t flushCountBefore = 0;
        uint64_t flushCountAfter = 0;
    };
    /// Commits every item under one hold of the lock, then flushes once.
    BatchResult commitBatch(const std::vector<BatchItem>& items);

  private:
    Registry() = default;
    ~Registry() = default;

    using Key = std::pair<const void *, const void *>;
    struct KeyHash {
        size_t operator()(const Key& k) const noexcept {
            size_t h1 = std::hash<const void *>()(k.first);
            size_t h2 = std::hash<const void *>()(k.second);
            return h1 ^ (h2 + 0x9e3779b9u + (h1 << 6) + (h1 >> 2));
        }
    };

    Status commitLocked(const BatchItem& item);
    void flushLocked();

    mutable std::mutex mutex_;
    std::unordered_set<Key, KeyHash> committed_;
    std::vector<const void *> conformances_;
    // With each descriptor's allocator: its record must be emitted within reach of it.
    std::vector<std::pair<Allocator *, const void *>> pending_;
    bool autoFlush_ = true;
    uint64_t flushCount_ = 0;
};

/// Permanent and immediate: pass only a complete descriptor, since another thread can look it up at once.
void registerTypeMetadataRecord(Allocator& allocator, const void *typeDescriptor);

// The runtime's registrations can't be read back, so these lists record them, in commit order.

std::vector<const void *> fabricatedTypeDescriptors();

std::vector<const void *> fabricatedProtocolDescriptors();

void noteFabricatedProtocolDescriptor(const void *protocolDescriptor);

} // namespace rdsm

#endif // RDSM_CORE_REGISTRY_H
