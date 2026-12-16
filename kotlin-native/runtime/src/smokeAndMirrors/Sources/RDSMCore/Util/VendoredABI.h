// VendoredABI.h: the only include of the vendored swift/ABI headers. Clang silences their warnings only if this is
// the first parse, so no other file includes them directly.

#ifndef RDSM_VENDORED_ABI_H
#define RDSM_VENDORED_ABI_H

// Not swift/Runtime/*, whose declarations collide with the runtime functions several files declare locally.
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Weverything"
#include "swift/ABI/Class.h"
#include "swift/ABI/Metadata.h"
#include "swift/ABI/MetadataValues.h"
#include "swift/ABI/ValueWitnessTable.h"
#pragma clang diagnostic pop

// The vendored ptrauth qualifiers name their discriminators unqualified, as code inside namespace swift does.
namespace rdsm {
namespace SpecialPointerAuthDiscriminators = swift::SpecialPointerAuthDiscriminators;
} // namespace rdsm

// Clang signs a pointer to a ptrauth_struct specialization, on conversion to and from raw pointers, only where the
// specialization is complete. Completing every descriptor here makes each file sign the same conversions.
static_assert(sizeof(swift::ContextDescriptor) != 0, "");
static_assert(sizeof(swift::ModuleContextDescriptor) != 0, "");
static_assert(sizeof(swift::ExtensionContextDescriptor) != 0, "");
static_assert(sizeof(swift::AnonymousContextDescriptor) != 0, "");
static_assert(sizeof(swift::ProtocolDescriptor) != 0, "");
static_assert(sizeof(swift::OpaqueTypeDescriptor) != 0, "");
static_assert(sizeof(swift::TypeContextDescriptor) != 0, "");
static_assert(sizeof(swift::ClassDescriptor) != 0, "");
static_assert(sizeof(swift::ValueTypeDescriptor) != 0, "");
static_assert(sizeof(swift::StructDescriptor) != 0, "");
static_assert(sizeof(swift::EnumDescriptor) != 0, "");

#endif // RDSM_VENDORED_ABI_H
