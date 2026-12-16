#if defined(__LP64__)

#include "Fabricating/ValueWitness.h"
#include "Fabricating/Allocator.h"

#include "Util/VendoredABI.h"
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Weverything"
#include "swift/Runtime/Enum.h"
#include "swift/Runtime/HeapObject.h"
#pragma clang diagnostic pop

#include <cstddef>
#include <dlfcn.h>

using namespace swift;

namespace rdsm {
namespace vwt {

namespace {

// Never called: a fabricated struct reports no extra inhabitants, and the helpers check that first.
SWIFT_CC(swift) unsigned noExtraInhabitantTag(const OpaqueValue *, unsigned, const Metadata *) {
    return 0;
}
SWIFT_CC(swift) void noStoreExtraInhabitantTag(OpaqueValue *, unsigned, unsigned, const Metadata *) {}


// A header, the per-type field block, then the ValueWitnessTable. blockOf recovers the block from the table pointer,
// as asFullMetadata does from an address point (Metadata.h:188-196).
struct SharedVwtBlock {
    uint32_t numFields = 0;
    uint32_t reserved = 0;
    const FieldWitnessEntry *fields = nullptr;
    swift::ValueWitnessTable vwt{};
};

const SharedVwtBlock *blockOf(const Metadata *self) {
    auto *vwtPtr = self->getValueWitnesses();
    auto *blockBytes = reinterpret_cast<const char *>(vwtPtr) - offsetof(SharedVwtBlock, vwt);
    return reinterpret_cast<const SharedVwtBlock *>(blockBytes);
}

void sharedDestroy(OpaqueValue *value, const Metadata *self) {
    auto *block = blockOf(self);
    auto *base = reinterpret_cast<char *>(value);
    for (uint32_t i = 0; i < block->numFields; ++i) {
        auto& f = block->fields[i];
        f.metadata->vw_destroy(reinterpret_cast<OpaqueValue *>(base + f.offset));
    }
}

OpaqueValue *sharedInitializeWithCopy(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    auto *block = blockOf(self);
    auto *db = reinterpret_cast<char *>(dest);
    auto *sb = reinterpret_cast<char *>(src);
    for (uint32_t i = 0; i < block->numFields; ++i) {
        auto& f = block->fields[i];
        f.metadata->vw_initializeWithCopy(
            reinterpret_cast<OpaqueValue *>(db + f.offset),
            reinterpret_cast<OpaqueValue *>(sb + f.offset)
        );
    }
    return dest;
}

OpaqueValue *sharedAssignWithCopy(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    auto *block = blockOf(self);
    auto *db = reinterpret_cast<char *>(dest);
    auto *sb = reinterpret_cast<char *>(src);
    for (uint32_t i = 0; i < block->numFields; ++i) {
        auto& f = block->fields[i];
        f.metadata->vw_assignWithCopy(
            reinterpret_cast<OpaqueValue *>(db + f.offset),
            reinterpret_cast<OpaqueValue *>(sb + f.offset)
        );
    }
    return dest;
}

OpaqueValue *sharedInitializeWithTake(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    auto *block = blockOf(self);
    auto *db = reinterpret_cast<char *>(dest);
    auto *sb = reinterpret_cast<char *>(src);
    for (uint32_t i = 0; i < block->numFields; ++i) {
        auto& f = block->fields[i];
        f.metadata->vw_initializeWithTake(
            reinterpret_cast<OpaqueValue *>(db + f.offset),
            reinterpret_cast<OpaqueValue *>(sb + f.offset)
        );
    }
    return dest;
}

OpaqueValue *sharedAssignWithTake(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    auto *block = blockOf(self);
    auto *db = reinterpret_cast<char *>(dest);
    auto *sb = reinterpret_cast<char *>(src);
    for (uint32_t i = 0; i < block->numFields; ++i) {
        auto& f = block->fields[i];
        f.metadata->vw_assignWithTake(
            reinterpret_cast<OpaqueValue *>(db + f.offset),
            reinterpret_cast<OpaqueValue *>(sb + f.offset)
        );
    }
    return dest;
}

OpaqueValue *sharedInitializeBufferWithCopyOfBuffer(ValueBuffer *destBuf, ValueBuffer *srcBuf, const Metadata *self) {
    auto *vwtPtr = self->getValueWitnesses();
    if (vwtPtr->isValueInline()) {
        // The buffer's bytes are the value's bytes for inline storage.
        return self->vw_initializeWithCopy(
            reinterpret_cast<OpaqueValue *>(destBuf),
            reinterpret_cast<OpaqueValue *>(srcBuf)
        );
    }
    // Out-of-line storage boxes through swift_allocBox, as the compiler does.
    BoxPair box = swift_allocBox(self);
    auto *srcBox = *reinterpret_cast<HeapObject **>(srcBuf);
    OpaqueValue *srcValue = swift_projectBox(srcBox);
    self->vw_initializeWithCopy(box.buffer, srcValue);
    *reinterpret_cast<HeapObject **>(destBuf) = box.object;
    return box.buffer;
}

unsigned sharedGetEnumTagSinglePayload(const OpaqueValue *value, unsigned emptyCases, const Metadata *self) {
    return swift_getEnumTagSinglePayloadGeneric(value, emptyCases, self, noExtraInhabitantTag);
}

void sharedStoreEnumTagSinglePayload(
    OpaqueValue *value,
    unsigned whichCase,
    unsigned emptyCases,
    const Metadata *self
) {
    swift_storeEnumTagSinglePayloadGeneric(value, whichCase, emptyCases, self, noStoreExtraInhabitantTag);
}


// dlsym adds the leading underscore, so `_$sBi64_WV` is looked up as `$sBi64_WV`. libswiftCore is always loaded.
const ValueWitnessTable *resolveBuiltin(const char *symbol) {
    return reinterpret_cast<const ValueWitnessTable *>(dlsym(RTLD_DEFAULT, symbol));
}

// A table also fixes how a value is released and which bit patterns an enclosing enum may use. The POD builtins
// declare no spare patterns, so a layout match suffices; $sBoWV releases natively and spares null, so only a lone
// native reference may reuse it.
const ValueWitnessTable *matchBuiltin(
    const std::vector<FieldWitnessEntry>& fields,
    uint64_t size,
    uint64_t stride,
    uint64_t alignment,
    bool isPOD,
    bool isBitwiseTakable
) {
    if (!isPOD) {
        static const ValueWitnessTable *const nativeObject = resolveBuiltin("$sBoWV");
        if (nativeObject && fields.size() == 1 && fields[0].offset == 0 &&
            fields[0].metadata->getValueWitnesses() == nativeObject)
            return nativeObject;
        return nullptr;
    }
    // Alignment matters: two Int64 fields match $sBi128_WV on everything else.
    static const ValueWitnessTable *const candidates[] = {
        resolveBuiltin("$sBi64_WV"),
        resolveBuiltin("$sBi128_WV"),
        resolveBuiltin("$sytWV"),
    };
    for (auto *table : candidates) {
        if (!table)
            continue;
        if (static_cast<uint64_t>(table->getSize()) == size && static_cast<uint64_t>(table->getStride()) == stride &&
            static_cast<uint64_t>(table->getAlignment()) == alignment && table->isPOD() == isPOD &&
            table->isBitwiseTakable() == isBitwiseTakable) {
            return table;
        }
    }
    return nullptr;
}

} // namespace

const ValueWitnessTable *chooseValueWitnessTable(
    Allocator& allocator,
    std::vector<FieldWitnessEntry> fields,
    uint64_t size,
    uint64_t stride,
    uint64_t alignment,
    bool isPOD,
    bool isBitwiseTakable
) {
    if (const auto *builtin = matchBuiltin(fields, size, stride, alignment, isPOD, isBitwiseTakable)) {
        return builtin;
    }

    const FieldWitnessEntry *fieldArray = nullptr;
    if (!fields.empty()) {
        auto *storage = static_cast<FieldWitnessEntry *>(
            allocator.allocate(sizeof(FieldWitnessEntry) * fields.size(), alignof(FieldWitnessEntry))
        );
        for (size_t i = 0; i < fields.size(); ++i)
            storage[i] = fields[i];
        fieldArray = storage;
    }

    auto *block = allocator.emit<SharedVwtBlock>();
    block->numFields = static_cast<uint32_t>(fields.size());
    block->fields = fieldArray;

    auto& table = block->vwt;
    table.initializeBufferWithCopyOfBuffer = sharedInitializeBufferWithCopyOfBuffer;
    table.destroy = sharedDestroy;
    table.initializeWithCopy = sharedInitializeWithCopy;
    table.assignWithCopy = sharedAssignWithCopy;
    table.initializeWithTake = sharedInitializeWithTake;
    table.assignWithTake = sharedAssignWithTake;
    table.getEnumTagSinglePayload = sharedGetEnumTagSinglePayload;
    table.storeEnumTagSinglePayload = sharedStoreEnumTagSinglePayload;
    table.size = size;
    table.stride = stride;
    table.flags = ValueWitnessFlags()
                      .withAlignment(alignment)
                      .withPOD(isPOD)
                      .withBitwiseTakable(isBitwiseTakable)
                      .withInlineStorage(ValueWitnessTable::isValueInline(isBitwiseTakable, size, alignment));
    table.extraInhabitantCount = 0;

    return &block->vwt;
}

} // namespace vwt
} // namespace rdsm

#endif  // defined(__LP64__)
