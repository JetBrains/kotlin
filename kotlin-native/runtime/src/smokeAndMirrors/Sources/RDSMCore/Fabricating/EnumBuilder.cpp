// Layout follows TargetEnumDescriptor and TargetEnumMetadata (Metadata.h:1430-1515, 4870-5046).

#if defined(__LP64__)

#include "Fabricating/EnumBuilder.h"
#include "rdsm/internal.h"

#include "Reflecting/AbiReaders.h"
#include "Util/VendoredABI.h"
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Weverything"
#include "swift/Runtime/Enum.h"
#include "swift/Runtime/HeapObject.h"
#pragma clang diagnostic pop

#include <cstdint>
#include <cstring>
#include <new>
#include <vector>

using namespace swift;

namespace rdsm {

namespace {


// After the shared metadata prefix, word 2 is the payload size, which only the multi-payload layout has.
struct RawEnumDescriptor : RawValueDescriptor {
    uint32_t NumPayloadCasesAndPayloadSizeOffset = 0;
    uint32_t NumEmptyCases = 0;
};
static_assert(sizeof(RawEnumDescriptor) == 28, "layout drift");
static_assert(sizeof(RawEnumDescriptor) == sizeof(swift::EnumDescriptor), "layout drift vs vendored type");

/// The payload-size word, where TargetEnumMetadata::getPayloadSize finds it.
constexpr uint32_t kPayloadSizeWordIndex = 2;

// The swift_initEnumMetadata* functions publish the layout into the table in place. The witnesses come in one set per
// layout.

/// Per-enum data, placed directly before the value witness table, where layoutInfoOf finds it.
/// EnumValueWitnessTable has a base class, so its placement cannot use offsetof.
struct EnumLayoutInfo {
    /// Tags 0 through P-1 have payloads.
    uint32_t numPayloads = 0;
    uint32_t numEmptyCases = 0;
    /// Payload metadata in tag order; a single entry for a single-case or single-payload enum.
    const swift::Metadata *const *payloads = nullptr;
};

constexpr size_t layoutInfoBytes() {
    constexpr size_t align = alignof(swift::EnumValueWitnessTable) > alignof(EnumLayoutInfo)
        ? alignof(swift::EnumValueWitnessTable)
        : alignof(EnumLayoutInfo);
    return (sizeof(EnumLayoutInfo) + align - 1) & ~(align - 1);
}

const EnumLayoutInfo *layoutInfoOf(const Metadata *self) {
    auto *vwtPtr = self->getValueWitnesses();
    return reinterpret_cast<const EnumLayoutInfo *>(reinterpret_cast<const char *>(vwtPtr) - layoutInfoBytes());
}

const Metadata *solePayload(const Metadata *self) {
    return layoutInfoOf(self)->payloads[0];
}

// Never called: both call sites pass a payload with no extra inhabitants. 0 means a valid value.
SWIFT_CC(swift) unsigned noExtraInhabitantTag(const OpaqueValue *, unsigned, const Metadata *) {
    return 0;
}
SWIFT_CC(swift) void noStoreExtraInhabitantTag(OpaqueValue *, unsigned, unsigned, const Metadata *) {}


/// Out-of-line storage boxes through swift_allocBox.
OpaqueValue *enumInitializeBufferWithCopyOfBuffer(ValueBuffer *destBuf, ValueBuffer *srcBuf, const Metadata *self) {
    auto *vwtPtr = self->getValueWitnesses();
    if (vwtPtr->isValueInline()) {
        return self->vw_initializeWithCopy(
            reinterpret_cast<OpaqueValue *>(destBuf),
            reinterpret_cast<OpaqueValue *>(srcBuf)
        );
    }
    BoxPair box = swift_allocBox(self);
    auto *srcBox = *reinterpret_cast<HeapObject **>(srcBuf);
    OpaqueValue *srcValue = swift_projectBox(srcBox);
    self->vw_initializeWithCopy(box.buffer, srcValue);
    *reinterpret_cast<HeapObject **>(destBuf) = box.object;
    return box.buffer;
}

/// Every layout keeps the payload at offset 0, so there is nothing to unmask.
void enumProjectInPlace(OpaqueValue *, const Metadata *) {}

// Single case: a transparent wrapper, so every witness forwards to the payload's.

void singleCaseDestroy(OpaqueValue *value, const Metadata *self) {
    solePayload(self)->vw_destroy(value);
}

OpaqueValue *singleCaseInitializeWithCopy(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    return solePayload(self)->vw_initializeWithCopy(dest, src);
}

OpaqueValue *singleCaseAssignWithCopy(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    return solePayload(self)->vw_assignWithCopy(dest, src);
}

OpaqueValue *singleCaseInitializeWithTake(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    return solePayload(self)->vw_initializeWithTake(dest, src);
}

OpaqueValue *singleCaseAssignWithTake(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    return solePayload(self)->vw_assignWithTake(dest, src);
}

unsigned singleCaseGetEnumTagSinglePayload(const OpaqueValue *value, unsigned emptyCases, const Metadata *self) {
    return solePayload(self)->vw_getEnumTagSinglePayload(value, emptyCases);
}

void singleCaseStoreEnumTagSinglePayload(
    OpaqueValue *value,
    unsigned whichCase,
    unsigned emptyCases,
    const Metadata *self
) {
    solePayload(self)->vw_storeEnumTagSinglePayload(value, whichCase, emptyCases);
}

unsigned singleCaseGetEnumTag(const OpaqueValue *, const Metadata *) {
    return 0;
}

void singleCaseInjectEnumTag(OpaqueValue *, unsigned, const Metadata *) {}

// Single payload: the payload's own tag witnesses encode the empty cases.

unsigned singlePayloadTag(const OpaqueValue *value, const Metadata *self) {
    const EnumLayoutInfo *layout = layoutInfoOf(self);
    return layout->payloads[0]->vw_getEnumTagSinglePayload(value, layout->numEmptyCases);
}

void singlePayloadDestroy(OpaqueValue *value, const Metadata *self) {
    if (singlePayloadTag(value, self) == 0)
        solePayload(self)->vw_destroy(value);
}

OpaqueValue *singlePayloadInitializeWithCopy(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    const EnumLayoutInfo *layout = layoutInfoOf(self);
    const Metadata *payload = layout->payloads[0];
    unsigned tag = payload->vw_getEnumTagSinglePayload(src, layout->numEmptyCases);
    if (tag == 0) {
        payload->vw_initializeWithCopy(dest, src);
        // Payload bits are the value; this clears any appended tag bytes.
        payload->vw_storeEnumTagSinglePayload(dest, 0, layout->numEmptyCases);
    } else {
        // An empty case is its tag alone.
        payload->vw_storeEnumTagSinglePayload(dest, tag, layout->numEmptyCases);
    }
    return dest;
}

OpaqueValue *singlePayloadInitializeWithTake(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    const EnumLayoutInfo *layout = layoutInfoOf(self);
    const Metadata *payload = layout->payloads[0];
    unsigned tag = payload->vw_getEnumTagSinglePayload(src, layout->numEmptyCases);
    if (tag == 0) {
        payload->vw_initializeWithTake(dest, src);
        payload->vw_storeEnumTagSinglePayload(dest, 0, layout->numEmptyCases);
    } else {
        payload->vw_storeEnumTagSinglePayload(dest, tag, layout->numEmptyCases);
    }
    return dest;
}

OpaqueValue *singlePayloadAssignWithCopy(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    if (dest == src)
        return dest;
    singlePayloadDestroy(dest, self);
    return singlePayloadInitializeWithCopy(dest, src, self);
}

OpaqueValue *singlePayloadAssignWithTake(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    if (dest == src)
        return dest;
    singlePayloadDestroy(dest, self);
    return singlePayloadInitializeWithTake(dest, src, self);
}

/// This enum as the payload of an outer single-payload enum. With extra inhabitants to spare, it forwards to the
/// payload with both enums' empty counts; with none, the runtime's generic helper appends the outer tag bytes.
unsigned singlePayloadGetEnumTagSinglePayload(const OpaqueValue *value, unsigned emptyCases, const Metadata *self) {
    const EnumLayoutInfo *layout = layoutInfoOf(self);
    if (self->getValueWitnesses()->getNumExtraInhabitants() > 0) {
        unsigned ownEmpty = layout->numEmptyCases;
        unsigned combined = layout->payloads[0]->vw_getEnumTagSinglePayload(value, ownEmpty + emptyCases);
        return combined <= ownEmpty ? 0 : combined - ownEmpty;
    }
    return swift_getEnumTagSinglePayloadGeneric(value, emptyCases, self, noExtraInhabitantTag);
}

void singlePayloadStoreEnumTagSinglePayload(
    OpaqueValue *value,
    unsigned whichCase,
    unsigned emptyCases,
    const Metadata *self
) {
    const EnumLayoutInfo *layout = layoutInfoOf(self);
    if (self->getValueWitnesses()->getNumExtraInhabitants() > 0) {
        unsigned ownEmpty = layout->numEmptyCases;
        // Outer empty case k is flat case ownEmpty + k.
        unsigned combined = whichCase == 0 ? 0 : ownEmpty + whichCase;
        layout->payloads[0]->vw_storeEnumTagSinglePayload(value, combined, ownEmpty + emptyCases);
        return;
    }
    swift_storeEnumTagSinglePayloadGeneric(value, whichCase, emptyCases, self, noStoreExtraInhabitantTag);
}

unsigned singlePayloadGetEnumTag(const OpaqueValue *value, const Metadata *self) {
    return singlePayloadTag(value, self);
}

void singlePayloadInjectEnumTag(OpaqueValue *value, unsigned tag, const Metadata *self) {
    const EnumLayoutInfo *layout = layoutInfoOf(self);
    layout->payloads[0]->vw_storeEnumTagSinglePayload(value, tag, layout->numEmptyCases);
}

// Multi payload: the runtime owns layout and tags, which sit in trailing bytes.
// An all-empty enum takes this layout with no payloads, which yields the compiled no-payload shape except as
// narrowToCompiledTagWidth corrects.

unsigned multiPayloadGetEnumTag(const OpaqueValue *value, const Metadata *self) {
    return swift_getEnumCaseMultiPayload(value, reinterpret_cast<const EnumMetadata *>(self));
}

void multiPayloadInjectEnumTag(OpaqueValue *value, unsigned tag, const Metadata *self) {
    swift_storeEnumTagMultiPayload(value, reinterpret_cast<const EnumMetadata *>(self), tag);
}

void multiPayloadDestroy(OpaqueValue *value, const Metadata *self) {
    const EnumLayoutInfo *layout = layoutInfoOf(self);
    unsigned tag = multiPayloadGetEnumTag(value, self);
    if (tag < layout->numPayloads)
        layout->payloads[tag]->vw_destroy(value);
}

OpaqueValue *multiPayloadInitializeWithCopy(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    const EnumLayoutInfo *layout = layoutInfoOf(self);
    unsigned tag = multiPayloadGetEnumTag(src, self);
    if (tag < layout->numPayloads) {
        layout->payloads[tag]->vw_initializeWithCopy(dest, src);
    }
    // storeEnumTagMultiPayload requires the payload to be initialized first.
    multiPayloadInjectEnumTag(dest, tag, self);
    return dest;
}

OpaqueValue *multiPayloadInitializeWithTake(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    const EnumLayoutInfo *layout = layoutInfoOf(self);
    unsigned tag = multiPayloadGetEnumTag(src, self);
    if (tag < layout->numPayloads) {
        layout->payloads[tag]->vw_initializeWithTake(dest, src);
    }
    multiPayloadInjectEnumTag(dest, tag, self);
    return dest;
}

OpaqueValue *multiPayloadAssignWithCopy(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    if (dest == src)
        return dest;
    multiPayloadDestroy(dest, self);
    return multiPayloadInitializeWithCopy(dest, src, self);
}

OpaqueValue *multiPayloadAssignWithTake(OpaqueValue *dest, OpaqueValue *src, const Metadata *self) {
    if (dest == src)
        return dest;
    multiPayloadDestroy(dest, self);
    return multiPayloadInitializeWithTake(dest, src, self);
}

/// The runtime's unspecialized single-payload witnesses for runtime-laid-out multi-payload enums (Enum.h:165-182).
unsigned multiPayloadGetEnumTagSinglePayload(const OpaqueValue *value, unsigned emptyCases, const Metadata *self) {
    return swift_getMultiPayloadEnumTagSinglePayload(value, emptyCases, self);
}

void multiPayloadStoreEnumTagSinglePayload(
    OpaqueValue *value,
    unsigned whichCase,
    unsigned emptyCases,
    const Metadata *self
) {
    swift_storeMultiPayloadEnumTagSinglePayload(value, whichCase, emptyCases, self);
}


// The runtime widens the tag once there are 256 or 65,536 tags, and the compiler once those tags no longer fit. The
// runtime reads the tag's width back from the size in the table, so narrowing it there is enough.
void narrowToCompiledTagWidth(swift::EnumValueWitnessTable& table, uint32_t numCases) {
    if (numCases != 1u << 8 && numCases != 1u << 16)
        return;
    const size_t tagBytes = numCases == 1u << 8 ? 1 : 2;
    table.size = tagBytes;
    table.stride = tagBytes;
    table.flags = table.flags.withAlignment(tagBytes);
    table.extraInhabitantCount = 0;
}

enum class Strategy {
    SingleCase,
    SinglePayload,
    MultiPayload,
};

void installWitnesses(swift::EnumValueWitnessTable& table, Strategy strategy) {
    switch (strategy) {
    case Strategy::SingleCase:
        table.destroy = singleCaseDestroy;
        table.initializeWithCopy = singleCaseInitializeWithCopy;
        table.assignWithCopy = singleCaseAssignWithCopy;
        table.initializeWithTake = singleCaseInitializeWithTake;
        table.assignWithTake = singleCaseAssignWithTake;
        table.getEnumTagSinglePayload = singleCaseGetEnumTagSinglePayload;
        table.storeEnumTagSinglePayload = singleCaseStoreEnumTagSinglePayload;
        table.getEnumTag = singleCaseGetEnumTag;
        table.destructiveInjectEnumTag = singleCaseInjectEnumTag;
        break;
    case Strategy::SinglePayload:
        table.destroy = singlePayloadDestroy;
        table.initializeWithCopy = singlePayloadInitializeWithCopy;
        table.assignWithCopy = singlePayloadAssignWithCopy;
        table.initializeWithTake = singlePayloadInitializeWithTake;
        table.assignWithTake = singlePayloadAssignWithTake;
        table.getEnumTagSinglePayload = singlePayloadGetEnumTagSinglePayload;
        table.storeEnumTagSinglePayload = singlePayloadStoreEnumTagSinglePayload;
        table.getEnumTag = singlePayloadGetEnumTag;
        table.destructiveInjectEnumTag = singlePayloadInjectEnumTag;
        break;
    case Strategy::MultiPayload:
        table.destroy = multiPayloadDestroy;
        table.initializeWithCopy = multiPayloadInitializeWithCopy;
        table.assignWithCopy = multiPayloadAssignWithCopy;
        table.initializeWithTake = multiPayloadInitializeWithTake;
        table.assignWithTake = multiPayloadAssignWithTake;
        table.getEnumTagSinglePayload = multiPayloadGetEnumTagSinglePayload;
        table.storeEnumTagSinglePayload = multiPayloadStoreEnumTagSinglePayload;
        table.getEnumTag = multiPayloadGetEnumTag;
        table.destructiveInjectEnumTag = multiPayloadInjectEnumTag;
        break;
    }
    table.initializeBufferWithCopyOfBuffer = enumInitializeBufferWithCopyOfBuffer;
    table.destructiveProjectEnumData = enumProjectInPlace;
    // The swift_initEnumMetadata* call fills in the layout fields, including the hasEnumWitnesses bit.
}

bool isVoidMetadata(const void *metadata) {
    auto *md = reinterpret_cast<const Metadata *>(metadata);
    if (md->getKind() != MetadataKind::Tuple)
        return false;
    return reinterpret_cast<const TupleTypeMetadata *>(md)->NumElements == 0;
}

const TypeLayout *typeLayoutOf(const void *metadata) {
    return reinterpret_cast<const Metadata *>(metadata)->getValueWitnesses()->getTypeLayout();
}

} // namespace

constexpr ValueTypeTraits kEnumTraits = {
    .mangling = 'O',
    .kind = ContextDescriptorKind::Enum,
    .emptyName = "enum name must not be empty",
    .emptyNameCode = RDSM_ERRORS_ENUM + 1,
    .emptyModuleCode = RDSM_ERRORS_ENUM + 2,
    .alreadyFabricated = "enum name already fabricated in this process",
    .alreadyFabricatedCode = RDSM_ERRORS_ENUM + 3,
    .typeExistsCode = RDSM_ERRORS_ENUM + 4,
    .alreadyCommitted = "enum builder already committed",
    .alreadyCommittedCode = RDSM_ERRORS_ENUM + 10,
    .accessFunctionCode = RDSM_ERRORS_ENUM + 11,
    .lostRaceCode = RDSM_ERRORS_ENUM + 12,
};

EnumBuilder::EnumBuilder(std::string_view name, std::string_view module)
    : ValueTypeBuilder(name, module, kEnumTraits) {}

uint32_t EnumBuilder::addCase(std::string_view caseName, const void *payloadTypeMetadata) {
    cases_.push_back(Case{std::string(caseName), payloadTypeMetadata});
    return static_cast<uint32_t>(cases_.size() - 1);
}

Status EnumBuilder::validate() const {
    if (Status s = validateIdentity(); !s.ok())
        return s;

    if (cases_.empty())
        return Status{"an enum needs at least one case", RDSM_ERRORS_ENUM + 5};
    // The descriptor's payload-case count is a 24-bit field.
    if (cases_.size() > 0x00FFFFFF)
        return Status{"too many cases (the descriptor's counts are 24-bit)", RDSM_ERRORS_ENUM + 6};

    for (size_t i = 0; i < cases_.size(); ++i) {
        const Case& c = cases_[i];
        if (c.name.empty())
            return Status{"case name must not be empty", RDSM_ERRORS_ENUM + 7};
        if (c.payloadTypeMetadata == nullptr)
            return Status{
                "a case's payload type must not be null; pass the empty tuple for a case with no payload",
                RDSM_ERRORS_ENUM + 8
            };
        for (size_t j = 0; j < i; ++j) {
            if (cases_[j].name == c.name)
                return Status{"duplicate case name", RDSM_ERRORS_ENUM + 9};
        }
    }
    return Status{};
}

const void *EnumBuilder::commit(Allocator& target, Status *out) {
    ParentChain chain;
    if (Status s = prepareCommit(validate(), chain); !s.ok())
        return failed(s, out);

    // Tag order: payload cases first, then empty ones, each in staging order.
    std::vector<const Case *> payloadCases;
    std::vector<const Case *> emptyCases;
    for (const Case& c : cases_) {
        (isVoidMetadata(c.payloadTypeMetadata) ? emptyCases : payloadCases).push_back(&c);
    }
    std::vector<FieldSpec> specs;
    specs.reserve(cases_.size());
    for (const Case *c : payloadCases)
        specs.push_back(FieldSpec{c->name, c->payloadTypeMetadata, /*isVar*/ false});
    for (const Case *c : emptyCases)
        specs.push_back(FieldSpec{c->name, nullptr, /*isVar*/ false});
    std::string mangled = mangledName(chain);

    Status room;
    Allocator::Reservation reservation(target, reservationBytes(chain, mangled, specs), room);
    if (!reservation)
        return failed(room, out);

    markCommitted();

    const uint32_t numPayloads = static_cast<uint32_t>(payloadCases.size());
    const uint32_t numEmpty = static_cast<uint32_t>(emptyCases.size());

    const Strategy strategy = (numPayloads + numEmpty == 1) ? Strategy::SingleCase
        : (numPayloads == 1)                                ? Strategy::SinglePayload
                                                            : Strategy::MultiPayload;

    const void *fieldDescriptor = emitFieldDescriptor(
        target,
        mangled,
        numPayloads >= 2 ? FieldDescriptorKind::MultiPayloadEnum : FieldDescriptorKind::Enum,
        specs
    );

    // The descriptor is 28 bytes, with no trailing objects: the shared fields,
    //   @20 payload-case count (low 24 bits) and payload-size word index (high 8 bits), @24 NumEmptyCases
    auto *desc = target.emit<RawEnumDescriptor>();
    fillDescriptor(*desc, target, chain, fieldDescriptor);
    // Only the multi-payload layout has a payload-size word; the runtime writes it and its case accessors read it.
    uint32_t offsetBits = (strategy == Strategy::MultiPayload) ? (kPayloadSizeWordIndex << 24) : 0;
    desc->NumPayloadCasesAndPayloadSizeOffset = offsetBits | numPayloads;
    desc->NumEmptyCases = numEmpty;

    const swift::Metadata **payloadArray = nullptr;
    size_t payloadCount = (strategy == Strategy::MultiPayload) ? numPayloads : 1;
    if (strategy != Strategy::MultiPayload || numPayloads > 0) {
        payloadArray = static_cast<const swift::Metadata **>(
            target.allocate(sizeof(const swift::Metadata *) * payloadCount, alignof(const swift::Metadata *))
        );
        if (strategy == Strategy::MultiPayload) {
            for (uint32_t i = 0; i < numPayloads; ++i)
                payloadArray[i] = reinterpret_cast<const swift::Metadata *>(payloadCases[i]->payloadTypeMetadata);
        } else {
            // For an all-empty single case, the staged Void metadata.
            const Case *sole = payloadCases.empty() ? emptyCases[0] : payloadCases[0];
            payloadArray[0] = reinterpret_cast<const swift::Metadata *>(sole->payloadTypeMetadata);
        }
    }

    char *block = static_cast<char *>(target.allocate(
        layoutInfoBytes() + sizeof(swift::EnumValueWitnessTable),
        alignof(swift::EnumValueWitnessTable) > alignof(EnumLayoutInfo) ? alignof(swift::EnumValueWitnessTable)
                                                                        : alignof(EnumLayoutInfo)
    ));
    auto *layout = ::new (block) EnumLayoutInfo();
    layout->numPayloads = numPayloads;
    layout->numEmptyCases = numEmpty;
    layout->payloads = payloadArray;
    auto *vwt = ::new (block + layoutInfoBytes()) swift::EnumValueWitnessTable();
    installWitnesses(*vwt, strategy);

    size_t metadataBytes =
        sizeof(RawValueMetadataPrefix) + (strategy == Strategy::MultiPayload ? sizeof(uintptr_t) : 0);
    void *raw = target.allocate(metadataBytes, alignof(RawValueMetadataPrefix));
    auto *prefix = ::new (raw) RawValueMetadataPrefix();
    prefix->valueWitnesses = vwt;
    prefix->kind = static_cast<uintptr_t>(MetadataKind::Enum);
    prefix->description = desc;
    if (strategy == Strategy::MultiPayload) {
        *reinterpret_cast<uintptr_t *>(reinterpret_cast<char *>(raw) + sizeof(RawValueMetadataPrefix)) = 0;
    }

    const void *metadata = &prefix->kind;
    auto *enumMetadata = reinterpret_cast<EnumMetadata *>(const_cast<void *>(static_cast<const void *>(metadata)));

    EnumLayoutFlags layoutFlags = EnumLayoutFlags::Swift5Algorithm | EnumLayoutFlags::IsVWTMutable;
    switch (strategy) {
    case Strategy::SingleCase:
        swift_initEnumMetadataSingleCase(enumMetadata, layoutFlags, typeLayoutOf(payloadArray[0]));
        break;
    case Strategy::SinglePayload:
        swift_initEnumMetadataSinglePayload(enumMetadata, layoutFlags, typeLayoutOf(payloadArray[0]), numEmpty);
        break;
    case Strategy::MultiPayload: {
        std::vector<const TypeLayout *> payloadLayouts;
        payloadLayouts.reserve(numPayloads == 0 ? 1 : numPayloads);
        for (uint32_t i = 0; i < numPayloads; ++i)
            payloadLayouts.push_back(typeLayoutOf(payloadArray[i]));
        if (numPayloads == 0) {
            payloadLayouts.push_back(nullptr);
        }
        swift_initEnumMetadataMultiPayload(enumMetadata, layoutFlags, numPayloads, payloadLayouts.data());
        if (numPayloads == 0)
            narrowToCompiledTagWidth(*vwt, numEmpty);
        break;
    }
    }

    if (Status s = publish(*desc, target, metadata, mangled); !s.ok())
        return failed(s, out);

    return metadata;
}

} // namespace rdsm

#endif  // defined(__LP64__)
