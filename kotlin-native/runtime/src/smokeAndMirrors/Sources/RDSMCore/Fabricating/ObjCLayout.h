// objc4's class_ro_t, list, and objc_class layouts, which the vendored Swift headers do not include.

#ifndef RDSM_CORE_OBJC_LAYOUT_H
#define RDSM_CORE_OBJC_LAYOUT_H

#include <cstddef>
#include <cstdint>
#include <ptrauth.h>

namespace rdsm {

/// `class_ro_t`'s 64-bit layout, from objc4.
struct ObjCClassRoT {
    uint32_t flags;             // swift::ObjCClassFlags (swift/ABI/Class.h:26)
    uint32_t instanceStart;
    uint32_t instanceSize;
    uint32_t reserved;          // __LP64__ only
    const uint8_t *ivarLayout;  // unions with `nonMetaclass` in recent objc4
    const char *name;
    void *__ptrauth_objc_method_list_pointer baseMethodList; // -> ObjCMethodList, or null; signed where stored
    void *baseProtocols;        // -> ObjCProtocolList, or null
    void *ivars;                // -> ObjCIvarList, or null
    const uint8_t *weakIvarLayout;
    void *baseProperties;       // -> ObjCPropertyList, or null
};
static_assert(sizeof(ObjCClassRoT) == 72, "class_ro_t must be 72 bytes on LP64");
static_assert(alignof(ObjCClassRoT) == 8, "class_ro_t is pointer-aligned");

// Method, property, and ivar lists: the entry size ORed with flags, a count, then the entries.

struct ObjCListHeader {
    uint32_t entsizeAndFlags;
    uint32_t count;
};
static_assert(sizeof(ObjCListHeader) == 8, "entsize_list_tt header is two 32-bit words");

/// `method_t`'s three-pointer form, from objc4.
/// The runtime sorts an un-fixed-up list in place at realization, so the list must be writable.
struct ObjCMethodT {
    const void *name;                                // SEL
    const char *types;                               // the method type encoding, e.g. "v16@0:8"
    const void *__ptrauth_objc_method_list_imp imp; // a raw code address, signed where it is stored
};
static_assert(sizeof(ObjCMethodT) == 24, "method_t::big is three pointers");

/// `property_t`, from objc4.
struct ObjCPropertyT {
    const char *name;
    const char *attributes; // e.g. "T@\"NSString\",C,N,V_title"
};
static_assert(sizeof(ObjCPropertyT) == 16, "property_t is two pointers");

/// `ivar_t`, from objc4.
struct ObjCIvarT {
    void *offset;           // an 8-byte cell: Swift writes a size_t, objc4 an int32_t
    const char *name;
    const char *type;
    uint32_t alignmentRaw;  // log2 of the alignment; ~0u means pointer alignment
    uint32_t size;
};
static_assert(sizeof(ObjCIvarT) == 32, "ivar_t is 32 bytes on LP64");

/// `protocol_list_t`, from objc4: a pointer-sized count, then canonical `Protocol` pointers.
struct ObjCProtocolListHeader {
    uintptr_t count;
};
static_assert(sizeof(ObjCProtocolListHeader) == 8, "protocol_list_t count is pointer-sized");

#if __has_feature(ptrauth_calls)
#define RDSM_PTRAUTH_OBJC_CLASS_RO __ptrauth_objc_class_ro
#else
#define RDSM_PTRAUTH_OBJC_CLASS_RO
#endif

/// A bare `objc_class`, for the fabricated metaclass; the runtime builds the class object itself.
/// The pointers have objc4's qualifiers, so arm64e signs them where they are stored.
struct RawObjCClass {
    const void *__ptrauth_objc_isa_pointer isa;
    const void *__ptrauth_objc_super_pointer superclass;
    /// Must be `_objc_empty_cache`, never null: objc_msgSend jumps into the bucket array unchecked, and a message
    /// to the class object goes through its metaclass.
    void *cache1;
    void *cache2;
    const void *RDSM_PTRAUTH_OBJC_CLASS_RO data; // this metaclass's ObjCClassRoT, untagged
};
static_assert(sizeof(RawObjCClass) == 40, "bare objc_class must be 5 words");
static_assert(alignof(RawObjCClass) == 8, "objc_class is pointer-aligned");

/// libobjc's `_objc_empty_cache`, through dlsym since no SDK header declares it; null if it is gone.
const void *emptyObjCCache();

} // namespace rdsm

#endif // RDSM_CORE_OBJC_LAYOUT_H
