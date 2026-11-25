#if defined(__LP64__)

#include "Fabricating/FieldDescriptor.h"

#include "Util/VendoredABI.h"

#include <cstdint>

using namespace swift;

namespace rdsm {

// swift/Runtime/HeapObject.h:1153-1155, declared here because the header pulls in stdlib-internal headers. The name
// it returns is immortal but may lie out of a relative pointer's reach, so it is copied into the allocator.
namespace swiftrt {

struct SmTypeNamePair {
    const char *data;
    uintptr_t length;
};

extern "C" SWIFT_CC(swift) SmTypeNamePair swift_getMangledTypeName(const Metadata *type);

} // namespace swiftrt

namespace {

// Records.h:82-93.
struct RawFieldRecord {
    uint32_t flags;          // FieldRecordFlags
    int32_t mangledTypeName; // RD, nullable
    int32_t fieldName;       // RD
};
static_assert(sizeof(RawFieldRecord) == 12, "field record is 12 bytes (Records.h:82-93)");

// Records.h:178-200, followed by the records.
struct RawFieldDescriptor {
    int32_t mangledTypeName; // RD, nullable -- the *owning* type
    int32_t superclass;      // RD, nullable
    uint16_t kind;           // FieldDescriptorKind
    uint16_t fieldRecordSize;
    uint32_t numFields;
};
static_assert(sizeof(RawFieldDescriptor) == 16, "field descriptor is 16 bytes (Records.h:178-200)");

/// FieldRecordFlags::IsVar (Records.h:38-39).
constexpr uint32_t kFieldRecordIsVar = 0x2;

} // namespace

size_t fieldDescriptorBound(std::string_view ownerMangledName, const std::vector<FieldSpec>& fields) {
    size_t bound = headroom::forString(ownerMangledName);
    for (const FieldSpec& field : fields) {
        bound += headroom::kPerMember + headroom::forString(field.name);
        // The runtime caches this name, so emitFieldDescriptor requests the same string again at no cost.
        if (field.typeMetadata) {
            swiftrt::SmTypeNamePair pair =
                swiftrt::swift_getMangledTypeName(reinterpret_cast<const Metadata *>(field.typeMetadata));
            bound += pair.length + 1;
        }
    }
    return bound;
}

const void *emitFieldDescriptor(
    Allocator& allocator,
    std::string_view ownerMangledName,
    FieldDescriptorKind kind,
    const std::vector<FieldSpec>& fields
) {
    const char *ownerName = allocator.emitCString(ownerMangledName);

    struct Resolved {
        const char *name;
        const char *mangledType; // null if the runtime declined to mangle it
        bool isVar;
    };
    std::vector<Resolved> resolved;
    resolved.reserve(fields.size());

    for (const FieldSpec& field : fields) {
        const char *mangled = nullptr;
        if (field.typeMetadata) {
            swiftrt::SmTypeNamePair pair =
                swiftrt::swift_getMangledTypeName(reinterpret_cast<const Metadata *>(field.typeMetadata));
            if (pair.data && pair.length > 0)
                mangled = allocator.emitCString(std::string_view(pair.data, pair.length));
        }
        resolved.push_back(Resolved{allocator.emitCString(field.name), mangled, field.isVar});
    }

    size_t totalBytes = sizeof(RawFieldDescriptor) + fields.size() * sizeof(RawFieldRecord);
    auto *raw = static_cast<unsigned char *>(allocator.allocate(totalBytes, alignof(RawFieldDescriptor)));
    auto *desc = reinterpret_cast<RawFieldDescriptor *>(raw);
    auto *records = reinterpret_cast<RawFieldRecord *>(raw + sizeof(RawFieldDescriptor));

    desc->mangledTypeName = Allocator::relativeDirect(&desc->mangledTypeName, ownerName);
    // Only remote reflection reads Superclass; this process reaches the superclass through the metadata.
    desc->superclass = 0;
    desc->kind = static_cast<uint16_t>(kind);
    desc->fieldRecordSize = static_cast<uint16_t>(sizeof(RawFieldRecord));
    desc->numFields = static_cast<uint32_t>(fields.size());

    for (size_t i = 0; i < resolved.size(); ++i) {
        records[i].flags = resolved[i].isVar ? kFieldRecordIsVar : 0;
        records[i].mangledTypeName = resolved[i].mangledType
            ? Allocator::relativeDirect(&records[i].mangledTypeName, resolved[i].mangledType)
            : 0;
        records[i].fieldName = Allocator::relativeDirect(&records[i].fieldName, resolved[i].name);
    }

    return desc;
}

} // namespace rdsm

#endif  // defined(__LP64__)
