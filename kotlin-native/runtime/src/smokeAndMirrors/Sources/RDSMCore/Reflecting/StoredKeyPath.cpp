// Key paths to stored properties, created through swift_getKeyPath. Swift binds this by symbol name, so no header
// declares it.
//
// The pattern lives in this image's static storage, near what it references, and names its types through accessor
// functions that read the metadata from the instantiation arguments, so one pattern serves every root and leaf.

#if defined(__LP64__)

#include <os/lock.h>

#include <cstdint>
#include <cstring>

extern "C" __attribute__((swiftcall)) const void *swift_getKeyPath(void *pattern, const void *arguments);

namespace {

// From the key path ABI: a component header's kind, a stored component's flag and offset payloads.
constexpr uint32_t kStructComponent = 1u << 24;
constexpr uint32_t kClassComponent = 3u << 24;
constexpr uint32_t kStoredMutableFlag = 0x00800000u;
constexpr uint32_t kMaximumInlineOffset = 0x007FFFFCu;
constexpr uint32_t kOutOfLineOffset = 0x007FFFFFu;

// A type reference of the accessor-function kind: the marker byte, the kind, a relative pointer to the
// function, and the terminator a mangled name ends with. A reference to it has a set low bit, so it sits
// at an even address.
struct alignas(4) AccessorReference {
    uint8_t bytes[8];
};

struct alignas(4) StoredPattern {
    int32_t once;
    int32_t genericEnvironment;
    int32_t root;
    int32_t leaf;
    int32_t kvcName;
    uint32_t bufferHeader;
    uint32_t component;
    uint32_t outOfLineOffset;
};

StoredPattern pattern;
AccessorReference rootReference;
AccessorReference leafReference;
bool prepared = false;
os_unfair_lock patternLock = OS_UNFAIR_LOCK_INIT;

const void *rootOf(const void *arguments) {
    return static_cast<const void *const *>(arguments)[0];
}
const void *leafOf(const void *arguments) {
    return static_cast<const void *const *>(arguments)[1];
}

int32_t relative(const void *target, const void *from) {
    return static_cast<int32_t>(reinterpret_cast<intptr_t>(target) - reinterpret_cast<intptr_t>(from));
}

void fill(AccessorReference& reference, const void *(*accessor)(const void *)) {
    reference.bytes[0] = 0xFF;
    reference.bytes[1] = 0x09;
    int32_t offset = relative(reinterpret_cast<const void *>(accessor), &reference.bytes[2]);
    std::memcpy(&reference.bytes[2], &offset, sizeof offset);
    reference.bytes[6] = 0;
}

}  // namespace

// Bit 0 of `flags` says the root is a class, bit 1 that the property is a `var`.
extern "C" __attribute__((swiftcall)) const void *rdsm_swift_stored_key_path(
    const void *rootMetadata,
    const void *leafMetadata,
    uint32_t flags,
    uint32_t offset
);

// Returns a key path object at +1: `KeyPath<Root, Leaf>` for a `let`, `WritableKeyPath` for a struct's `var`,
// `ReferenceWritableKeyPath` for a class's. The pattern has no once-token, so every call instantiates anew, and
// the lock covers the fields of it that differ between calls.
extern "C" __attribute__((swiftcall)) const void *rdsm_swift_stored_key_path(
    const void *rootMetadata,
    const void *leafMetadata,
    uint32_t flags,
    uint32_t offset
) {
    const void *arguments[2] = {rootMetadata, leafMetadata};
    os_unfair_lock_lock(&patternLock);
    if (!prepared) {
        fill(rootReference, rootOf);
        fill(leafReference, leafOf);
        pattern.root = relative(&rootReference, &pattern.root) | 1;
        pattern.leaf = relative(&leafReference, &pattern.leaf) | 1;
        prepared = true;
    }
    uint32_t component = (flags & 1 ? kClassComponent : kStructComponent) | (flags & 2 ? kStoredMutableFlag : 0);
    if (offset <= kMaximumInlineOffset) {
        pattern.component = component | offset;
        pattern.bufferHeader = sizeof(uint32_t);
    } else {
        pattern.component = component | kOutOfLineOffset;
        pattern.outOfLineOffset = offset;
        pattern.bufferHeader = 2 * sizeof(uint32_t);
    }
    const void *keyPath = swift_getKeyPath(&pattern, arguments);
    os_unfair_lock_unlock(&patternLock);
    return keyPath;
}

#endif  // defined(__LP64__)
