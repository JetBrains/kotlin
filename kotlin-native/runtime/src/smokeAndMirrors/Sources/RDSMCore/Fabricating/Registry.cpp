#if defined(__LP64__)

#include "Fabricating/Registry.h"
#include "rdsm/internal.h"

#include "Fabricating/Allocator.h"

#include <cstdint>

namespace swiftrt {
// swift/Runtime/Metadata.h:983-986, declared here because the header pulls in stdlib-internal headers.
extern "C" void swift_registerProtocolConformances(const void *begin, const void *end);
// swift/Runtime/Metadata.h:988-991.
extern "C" void swift_registerTypeMetadataRecords(const void *begin, const void *end);
} // namespace swiftrt

namespace rdsm {

namespace {

// TargetProtocolConformanceRecord: one 4-byte relative pointer to a conformance descriptor, allocated at flush.
struct ConformanceRecord {
    int32_t descriptorOffset;
};
static_assert(sizeof(ConformanceRecord) == 4, "must match the ABI's 4-byte conformance record");

// A flush packs a group's records together, so one record and its share of the array's alignment padding fit here.
constexpr size_t kFlushRoomPerRecord = 2 * sizeof(ConformanceRecord);

// TargetTypeMetadataRecord (Metadata.h:2717-2762): a relative pointer whose low two bits are the TypeReferenceKind.
// DirectTypeDescriptor is 0, and the record and descriptor are 4-byte aligned, so the plain offset encodes it.
struct TypeMetadataRecord {
    int32_t descriptorOffset;
};
static_assert(sizeof(TypeMetadataRecord) == 4, "must match the ABI's 4-byte type metadata record");

} // namespace

Registry& Registry::shared() {
    static Registry instance;
    return instance;
}

Status Registry::commit(const BatchItem& item) {
    std::lock_guard<std::mutex> lock(mutex_);
    Status status = commitLocked(item);
    if (status.ok() && autoFlush_)
        flushLocked();
    return status;
}

bool Registry::hasCommitted(const void *target, const void *protocol) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return committed_.count(Key{target, protocol}) != 0;
}

Status Registry::commitLocked(const BatchItem& item) {
    Key key{item.target, item.protocol};
    if (committed_.count(key) != 0)
        return Status{kAlreadyCommitted, RDSM_ERRORS_CONFORMANCE + 30};

    Status status = item.validate();
    if (!status.ok())
        return status;

    Allocator& allocator = item.allocator ? *item.allocator : Allocator::shared();
    Allocator::Reservation reservation(allocator, item.bound() + kFlushRoomPerRecord, status);
    if (!reservation)
        return status;
    const void *descriptor = item.write(status);
    if (!descriptor)
        return status;
    // The record itself waits for the flush, which has no way to report a full region.
    reservation.keep(kFlushRoomPerRecord);

    committed_.insert(key);
    conformances_.push_back(descriptor);
    pending_.emplace_back(&allocator, descriptor);
    return Status{};
}

void Registry::flushLocked() {
    if (pending_.empty())
        return;

    while (!pending_.empty()) {
        Allocator *allocator = pending_.front().first;

        std::vector<const void *> group;
        std::vector<std::pair<Allocator *, const void *>> rest;
        for (const auto& entry : pending_) {
            if (entry.first == allocator)
                group.push_back(entry.second);
            else
                rest.push_back(entry);
        }
        pending_ = std::move(rest);

        size_t count = group.size();
        auto *records = static_cast<ConformanceRecord *>(allocator->allocateKept(
            count * sizeof(ConformanceRecord),
            alignof(ConformanceRecord),
            count * kFlushRoomPerRecord
        ));
        for (size_t i = 0; i < count; ++i) {
            records[i].descriptorOffset = Allocator::relativeDirect(&records[i], group[i]);
        }

        // The runtime's register call cannot fail.
        swiftrt::swift_registerProtocolConformances(&records[0], &records[count]);
    }

    // flushCount counts flushes, not registration calls.
    ++flushCount_;
}

void Registry::flush() {
    std::lock_guard<std::mutex> lock(mutex_);
    flushLocked();
}

Registry::BatchResult Registry::commitBatch(const std::vector<BatchItem>& items) {
    std::lock_guard<std::mutex> lock(mutex_);

    BatchResult result;
    result.flushCountBefore = flushCount_;
    result.statuses.reserve(items.size());

    for (const BatchItem& item : items)
        result.statuses.push_back(commitLocked(item));

    // One flush for the whole batch, whatever autoFlush_ says.
    flushLocked();
    result.flushCountAfter = flushCount_;

    return result;
}

void Registry::setAutoFlush(bool enabled) {
    std::lock_guard<std::mutex> lock(mutex_);
    autoFlush_ = enabled;
    if (enabled)
        flushLocked();
}

uint64_t Registry::flushCount() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return flushCount_;
}

std::vector<const void *> Registry::fabricatedConformances() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return conformances_;
}

namespace {
std::mutex& registeredMutex() {
    static std::mutex mutex;
    return mutex;
}
std::vector<const void *>& fabricatedTypes() {
    static std::vector<const void *> descriptors;
    return descriptors;
}
std::vector<const void *>& fabricatedProtocols() {
    static std::vector<const void *> descriptors;
    return descriptors;
}
} // namespace

std::vector<const void *> fabricatedTypeDescriptors() {
    std::lock_guard<std::mutex> lock(registeredMutex());
    return fabricatedTypes();
}

std::vector<const void *> fabricatedProtocolDescriptors() {
    std::lock_guard<std::mutex> lock(registeredMutex());
    return fabricatedProtocols();
}

void noteFabricatedProtocolDescriptor(const void *protocolDescriptor) {
    std::lock_guard<std::mutex> lock(registeredMutex());
    fabricatedProtocols().push_back(protocolDescriptor);
}

void registerTypeMetadataRecord(Allocator& allocator, const void *typeDescriptor) {
    auto *record =
        static_cast<TypeMetadataRecord *>(allocator.allocate(sizeof(TypeMetadataRecord), alignof(TypeMetadataRecord)));
    record->descriptorOffset = Allocator::relativeDirect(record, typeDescriptor);
    swiftrt::swift_registerTypeMetadataRecords(record, record + 1);
    // Noted after registration, so a sweep never lists what the runtime cannot find yet.
    std::lock_guard<std::mutex> lock(registeredMutex());
    fabricatedTypes().push_back(typeDescriptor);
}

} // namespace rdsm

#endif  // defined(__LP64__)
