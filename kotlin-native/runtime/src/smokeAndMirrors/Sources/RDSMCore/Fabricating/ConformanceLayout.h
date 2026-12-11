// The conformance layout that ConformanceBuilder and ProtocolBuilder both emit.

#ifndef RDSM_CORE_CONFORMANCE_LAYOUT_H
#define RDSM_CORE_CONFORMANCE_LAYOUT_H

#include "Fabricating/Allocator.h"

#include "Util/PointerAuth.h"
#include "Util/VendoredABI.h"

#if __has_feature(ptrauth_calls)
#include <ptrauth.h>
#endif

#include <cstdint>

namespace rdsm {

// TargetGenericRequirementDescriptor (GenericContext.h:121-164).
struct RawGenericRequirementDescriptor {
    uint32_t flags;      // GenericRequirementFlags
    int32_t param;       // RD -> allocator C string ("x"/"q_"/"q0_")
    int32_t protocolRef; // RI(indirect) -> cell -> protocol descriptor
};
static_assert(sizeof(RawGenericRequirementDescriptor) == 12, "generic requirement descriptor is 12 bytes");

//   +0 Protocol (RI, to a cell), +4 TypeRef (to a cell, IndirectTypeDescriptor), +8 WitnessTablePattern,
//   +12 Flags (Metadata.h:2850-2863)
struct RawConformanceDescriptor {
    int32_t protocolRef;
    int32_t typeRef;
    int32_t witnessTablePatternRef;
    uint32_t flags;
};
static_assert(
    sizeof(RawConformanceDescriptor) == 16,
    "must match TargetProtocolConformanceDescriptor's 16-byte header, Metadata.h:2850-2863"
);

/// Fills a descriptor for a table or pattern. The target and the protocol may live in other allocators, so both go
/// through cells.
inline void fillConformanceDescriptor(
    RawConformanceDescriptor *desc,
    Allocator& allocator,
    const void *protocol,
    const void *targetDescriptor,
    const void *table,
    swift::ConformanceFlags flags
) {
    desc->protocolRef = Allocator::relativeIndirectable(&desc->protocolRef, allocator.emitDescriptorCell(protocol));
    desc->typeRef = Allocator::relativeDirect(&desc->typeRef, allocator.emitDescriptorCell(targetDescriptor));
    desc->witnessTablePatternRef = Allocator::relativeDirect(&desc->witnessTablePatternRef, table);
    desc->flags = flags.withTypeReferenceKind(swift::TypeReferenceKind::IndirectTypeDescriptor).getIntValue();
}

/// Writes word 0 of a witness table, which compiled tables sign on arm64e.
inline void initConformanceSlot(const void **dest, const void *conformanceDescriptor) {
    *reinterpret_cast<const void *__ptrauth_swift_protocol_conformance_descriptor *>(dest) = conformanceDescriptor;
}

// A base-protocol slot is unsigned; every other slot is signed with its own address and the requirement's
// discriminator.
inline void copyWitnessSlot(const void **dest, const void *const *src, swift::ProtocolRequirementFlags flags) {
#if __has_feature(ptrauth_calls)
    // A null witness stays null, as the runtime allows for one that virtual function elimination removed.
    if (!flags.isSignedWithAddress() || !*src) {
        *dest = *src;
        return;
    }
    uint16_t extra = flags.getExtraDiscriminator();
    if (witnessSlotTakesDataKey(flags)) {
        *dest = ptrauth_auth_and_resign(
            *src,
            ptrauth_key_process_independent_data,
            ptrauth_blend_discriminator(src, extra),
            ptrauth_key_process_independent_data,
            ptrauth_blend_discriminator(dest, extra)
        );
    } else {
        *dest = ptrauth_auth_and_resign(
            *src,
            ptrauth_key_function_pointer,
            ptrauth_blend_discriminator(src, extra),
            ptrauth_key_function_pointer,
            ptrauth_blend_discriminator(dest, extra)
        );
    }
#else
    (void)flags;
    *dest = *src;
#endif
}

// A data `value` must be unsigned, the form a metadata or witness-table pointer has outside a table. A code `value` may
// be a signed function pointer or a raw address.
inline void initWitnessSlot(const void **dest, const void *value, swift::ProtocolRequirementFlags flags) {
#if __has_feature(ptrauth_calls)
    if (!flags.isSignedWithAddress() || !value) {
        *dest = value;
        return;
    }
    uint16_t extra = flags.getExtraDiscriminator();
    if (witnessSlotTakesDataKey(flags)) {
        *dest = ptrauth_sign_unauthenticated(
            value,
            ptrauth_key_process_independent_data,
            ptrauth_blend_discriminator(dest, extra)
        );
    } else {
        *dest = ptrauth_sign_unauthenticated(
            rawCodeAddress(value),
            ptrauth_key_function_pointer,
            ptrauth_blend_discriminator(dest, extra)
        );
    }
#else
    (void)flags;
    *dest = value;
#endif
}

} // namespace rdsm

#endif // RDSM_CORE_CONFORMANCE_LAYOUT_H
