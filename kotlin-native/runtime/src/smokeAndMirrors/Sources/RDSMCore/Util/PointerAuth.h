// Pointer authentication where this library hands pointers to the runtime or takes them back. Each helper is the
// identity on a target without pointer authentication.

#ifndef RDSM_CORE_POINTER_AUTH_H
#define RDSM_CORE_POINTER_AUTH_H

#include "Util/VendoredABI.h"

namespace rdsm {

/// `code` without the signature a function pointer has on arm64e. Relative offsets and trampoline data hold raw
/// addresses.
inline const void *rawCodeAddress(const void *code) {
#if SWIFT_PTRAUTH
    return ptrauth_strip(code, ptrauth_key_function_pointer);
#else
    return code;
#endif
}

/// A raw code address as a C function pointer, which on arm64e is signed with the code key and no discriminator.
inline const void *cFunctionPointer(const void *code) {
#if SWIFT_PTRAUTH
    return code ? ptrauth_sign_unauthenticated(code, ptrauth_key_function_pointer, 0) : nullptr;
#else
    return code;
#endif
}

/// A code address as this library hands one out: a C function pointer, or the address itself for a data record.
inline const void *codeOrDataOut(const void *raw, bool isData) {
    return isData ? raw : cFunctionPointer(raw);
}

/// Reads a slot the runtime signs with its own address and `discriminator`, as a vtable or witness slot is.
/// Code comes back as a C function pointer and data unsigned.
inline const void *readAddressSignedSlot(const void *const *slot, uint16_t discriminator, bool isCode) {
#if SWIFT_PTRAUTH
    const void *value = *slot;
    if (!value)
        return nullptr;
    if (!isCode)
        return ptrauth_auth_data(
            value,
            ptrauth_key_process_independent_data,
            ptrauth_blend_discriminator(slot, discriminator)
        );
    return ptrauth_auth_and_resign(
        value,
        ptrauth_key_function_pointer,
        ptrauth_blend_discriminator(slot, discriminator),
        ptrauth_key_function_pointer,
        0
    );
#else
    (void)discriminator;
    (void)isCode;
    return *slot;
#endif
}

/// As Swift 6.3 signs compiled witness tables: associated types, associated conformances, async and callee-allocated
/// coroutine witnesses under the data key, the rest under the code key.
inline bool witnessSlotTakesDataKey(swift::ProtocolRequirementFlags flags) {
    switch (flags.getKind()) {
    case swift::ProtocolRequirementFlags::Kind::AssociatedTypeAccessFunction:
    case swift::ProtocolRequirementFlags::Kind::AssociatedConformanceAccessFunction: return true;
    default: return flags.isData();
    }
}

/// A witness slot's contents in the form a caller uses; a base-protocol slot is unsigned.
inline const void *readWitnessSlot(const void *const *slot, swift::ProtocolRequirementFlags flags) {
    if (!flags.isSignedWithAddress())
        return *slot;
    return readAddressSignedSlot(slot, flags.getExtraDiscriminator(), !witnessSlotTakesDataKey(flags));
}

/// A raw type descriptor in the form the runtime's entry points take one.
/// On arm64e compiled code signs it with the data key and the type-descriptor discriminator, without the address.
inline const void *typeDescriptorArgument(const void *descriptor) {
#if SWIFT_PTRAUTH
    if (!descriptor)
        return nullptr;
    return ptrauth_sign_unauthenticated(
        descriptor,
        ptrauth_key_process_independent_data,
        SpecialPointerAuthDiscriminators::TypeDescriptor
    );
#else
    return descriptor;
#endif
}

} // namespace rdsm

#endif // RDSM_CORE_POINTER_AUTH_H
