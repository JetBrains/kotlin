// Metadata words: -1 the value witness table, 0 the kind (the address point), 1 the descriptor, then one uint32_t
// field offset per field.
// The 28-byte descriptor has no trailing objects:
//   @0 Flags, @4 Parent (RI), @8 Name, @12 AccessFunctionPtr, @16 Fields, @20 NumFields,
//   @24 FieldOffsetVectorOffset (2 words when there are fields, else 0)

#if defined(__LP64__)

#include "Fabricating/StructBuilder.h"
#include "rdsm/internal.h"

#include "Reflecting/AbiReaders.h"
#include "Fabricating/Allocator.h"
#include "Fabricating/ValueWitness.h"

#include "Util/VendoredABI.h"

#include <cstdint>
#include <new>

using namespace swift;

namespace rdsm {

namespace {


struct RawStructDescriptor : RawValueDescriptor {
    uint32_t NumFields = 0;
    uint32_t FieldOffsetVectorOffset = 0;
};
static_assert(sizeof(RawStructDescriptor) == 28, "layout drift");

uint64_t alignUp(uint64_t value, uint64_t align) {
    return (value + align - 1) & ~(align - 1);
}

} // namespace

constexpr ValueTypeTraits kStructTraits = {
    .mangling = 'V',
    .kind = ContextDescriptorKind::Struct,
    .emptyName = "struct name must not be empty",
    .emptyNameCode = RDSM_ERRORS_STRUCT + 1,
    .emptyModuleCode = RDSM_ERRORS_STRUCT + 2,
    .alreadyFabricated = "struct name already fabricated in this process",
    .alreadyFabricatedCode = RDSM_ERRORS_STRUCT + 3,
    .typeExistsCode = RDSM_ERRORS_STRUCT + 4,
    .alreadyCommitted = "struct builder already committed",
    .alreadyCommittedCode = RDSM_ERRORS_STRUCT + 8,
    .accessFunctionCode = RDSM_ERRORS_STRUCT + 9,
    .lostRaceCode = RDSM_ERRORS_STRUCT + 10,
};

StructBuilder::StructBuilder(std::string_view name, std::string_view module)
    : ValueTypeBuilder(name, module, kStructTraits) {}

uint32_t StructBuilder::addStored(std::string_view fieldName, const void *fieldTypeMetadata) {
    fields_.push_back(Field{std::string(fieldName), fieldTypeMetadata});
    return static_cast<uint32_t>(fields_.size() - 1);
}

Status StructBuilder::validate() const {
    if (Status s = validateIdentity(); !s.ok())
        return s;

    for (size_t i = 0; i < fields_.size(); ++i) {
        const Field& f = fields_[i];
        if (f.name.empty())
            return Status{"stored field name must not be empty", RDSM_ERRORS_STRUCT + 5};
        if (f.typeMetadata == nullptr)
            return Status{"stored field type metadata must not be null", RDSM_ERRORS_STRUCT + 6};
        for (size_t j = 0; j < i; ++j) {
            if (fields_[j].name == f.name)
                return Status{"duplicate stored field name", RDSM_ERRORS_STRUCT + 7};
        }
    }
    return Status{};
}

const void *StructBuilder::commit(Allocator& target, Status *out) {
    ParentChain chain;
    if (Status s = prepareCommit(validate(), chain); !s.ok())
        return failed(s, out);

    std::vector<FieldSpec> specs;
    specs.reserve(fields_.size());
    for (const Field& field : fields_)
        specs.push_back(FieldSpec{field.name, field.typeMetadata, /*isVar*/ true});
    std::string mangled = mangledName(chain);

    Status room;
    Allocator::Reservation reservation(target, reservationBytes(chain, mangled, specs), room);
    if (!reservation)
        return failed(room, out);

    // The name is reserved last, so a failed commit does not consume it.
    markCommitted();

    struct PlacedField {
        const void *typeMetadata;
        uint32_t offset;
    };
    std::vector<PlacedField> placed;
    placed.reserve(fields_.size());

    uint64_t cursor = 0;
    uint64_t structAlign = 1;
    bool allPOD = true;
    bool allBitwiseTakable = true;
    for (const Field& f : fields_) {
        rdsm::abi::ValueWitnessInfo vwi = rdsm::abi::valueWitnesses(f.typeMetadata);
        uint64_t align = vwi.alignment ? static_cast<uint64_t>(vwi.alignment) : 1;
        uint64_t offset = alignUp(cursor, align);
        placed.push_back(PlacedField{f.typeMetadata, static_cast<uint32_t>(offset)});
        cursor = offset + static_cast<uint64_t>(vwi.size);
        if (align > structAlign)
            structAlign = align;
        allPOD = allPOD && vwi.isPOD;
        allBitwiseTakable = allBitwiseTakable && vwi.isBitwiseTakable;
    }
    uint64_t structSize = cursor;
    // Stride is at least 1, as for the empty tuple.
    uint64_t structStride = alignUp(structSize, structAlign);
    if (structStride == 0)
        structStride = 1;

    // Mirror and the runtime's key-path builders read fields from the descriptor; layout does not.
    const void *fieldDescriptor =
        fields_.empty() ? nullptr : emitFieldDescriptor(target, mangled, FieldDescriptorKind::Struct, specs);
    auto *desc = target.emit<RawStructDescriptor>();
    fillDescriptor(*desc, target, chain, fieldDescriptor);
    desc->NumFields = static_cast<uint32_t>(fields_.size());
    desc->FieldOffsetVectorOffset = fields_.empty() ? 0 : 2;

    std::vector<rdsm::vwt::FieldWitnessEntry> witnessFields;
    witnessFields.reserve(placed.size());
    for (const PlacedField& p : placed) {
        witnessFields.push_back(
            rdsm::vwt::FieldWitnessEntry{p.offset, reinterpret_cast<const swift::Metadata *>(p.typeMetadata)}
        );
    }
    const swift::ValueWitnessTable *valueWitnesses = rdsm::vwt::chooseValueWitnessTable(
        target,
        std::move(witnessFields),
        structSize,
        structStride,
        structAlign,
        allPOD,
        allBitwiseTakable
    );

    size_t metadataBytes = sizeof(RawValueMetadataPrefix) + fields_.size() * sizeof(uint32_t);
    void *raw = target.allocate(metadataBytes, alignof(RawValueMetadataPrefix));
    auto *prefix = ::new (raw) RawValueMetadataPrefix();
    prefix->valueWitnesses = valueWitnesses;
    prefix->kind = static_cast<uintptr_t>(MetadataKind::Struct);
    prefix->description = desc;

    auto *offsets = reinterpret_cast<uint32_t *>(reinterpret_cast<char *>(raw) + sizeof(RawValueMetadataPrefix));
    for (size_t i = 0; i < placed.size(); ++i)
        offsets[i] = placed[i].offset;

    const void *metadata = &prefix->kind;

    if (Status s = publish(*desc, target, metadata, mangled); !s.ok())
        return failed(s, out);

    return metadata;
}

} // namespace rdsm

#endif  // defined(__LP64__)
