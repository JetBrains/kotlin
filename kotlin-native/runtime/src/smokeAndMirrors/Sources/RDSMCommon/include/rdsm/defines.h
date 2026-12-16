// rdsm/defines.h: the attribute macros every public C header uses.
//
// Each mirrors a Cocoa macro (RDSM_EXTERN is FOUNDATION_EXPORT, RDSM_ENUM is NS_ENUM, RDSM_RETURNS_RETAINED is
// CF_RETURNS_RETAINED) but is never aliased to it, so a header compiles the same with or without Foundation. Only
// the Objective-C importer gets the fixed-type enum expansion; C and C++ get a typedef and a plain enum.

#ifndef RDSM_DEFINES_H
#define RDSM_DEFINES_H

#include <stdint.h>

#ifndef __has_feature
#define __has_feature(x) 0
#endif
#ifndef __has_attribute
#define __has_attribute(x) 0
#endif

// MARK: - Linkage (the FOUNDATION_EXPORT stand-in)

#ifdef __cplusplus
#define RDSM_EXTERN extern "C"
#else
#define RDSM_EXTERN extern
#endif

// MARK: - Enums
//     typedef RDSM_CLOSED_ENUM(char, rdsm_encoding_code) {
//         rdsm_encoding_code_object = '@',
//     };
//
// RDSM_ENUM imports as an open enum, RDSM_CLOSED_ENUM as a closed one, for sets only this library defines, and
// RDSM_OPTIONS as an OptionSet.

#if __has_attribute(enum_extensibility)
#define _RDSM_ENUM_OPEN __attribute__((enum_extensibility(open)))
#define _RDSM_ENUM_CLOSED __attribute__((enum_extensibility(closed)))
#else
#define _RDSM_ENUM_OPEN
#define _RDSM_ENUM_CLOSED
#endif

#if __has_attribute(flag_enum) && __has_attribute(enum_extensibility)
#define _RDSM_ENUM_FLAG __attribute__((flag_enum, enum_extensibility(open)))
#else
#define _RDSM_ENUM_FLAG _RDSM_ENUM_OPEN
#endif

#if !defined(__cplusplus) && __has_feature(objc_fixed_enum)
#define _RDSM_ENUM(_attrs, _type, _name) \
    enum _attrs _name : _type _name;     \
    enum _name : _type
#else
#define _RDSM_ENUM(_attrs, _type, _name) \
    _type _name;                         \
    enum _attrs
#endif

#define RDSM_ENUM(_type, _name) _RDSM_ENUM(_RDSM_ENUM_OPEN, _type, _name)
#define RDSM_CLOSED_ENUM(_type, _name) _RDSM_ENUM(_RDSM_ENUM_CLOSED, _type, _name)
#define RDSM_OPTIONS(_type, _name) _RDSM_ENUM(_RDSM_ENUM_FLAG, _type, _name)

// MARK: - Results

#if __has_attribute(warn_unused_result)
#define RDSM_WARN_UNUSED __attribute__((warn_unused_result))
#else
#define RDSM_WARN_UNUSED
#endif

// MARK: - Ownership
// `_create` and `_copy_` functions return +1 and say so with RDSM_RETURNS_RETAINED; without it, Swift imports
// Unmanaged. Accessors return +0. RDSM_CONSUMED marks a parameter the callee consumes.

#if __has_attribute(cf_returns_retained)
#define RDSM_RETURNS_RETAINED __attribute__((cf_returns_retained))
#else
#define RDSM_RETURNS_RETAINED
#endif

#if __has_attribute(cf_returns_not_retained)
#define RDSM_RETURNS_NOT_RETAINED __attribute__((cf_returns_not_retained))
#else
#define RDSM_RETURNS_NOT_RETAINED
#endif

#if __has_attribute(cf_consumed)
#define RDSM_CONSUMED __attribute__((cf_consumed))
#else
#define RDSM_CONSUMED
#endif

#if __has_attribute(unused)
#define RDSM_UNUSED __attribute__((unused))
#else
#define RDSM_UNUSED
#endif

// MARK: - Nullability
// Audit whole headers; `_Nullable` marks the exceptions inside the region.

#if defined(__clang__)
#define RDSM_ASSUME_NONNULL_BEGIN _Pragma("clang assume_nonnull begin")
#define RDSM_ASSUME_NONNULL_END _Pragma("clang assume_nonnull end")
#else
#define RDSM_ASSUME_NONNULL_BEGIN
#define RDSM_ASSUME_NONNULL_END
#endif

// MARK: - Words

/// An unsigned, pointer-sized machine word, carried verbatim and never read as a number.
typedef uintptr_t rdsm_uslot_t;

#endif // RDSM_DEFINES_H
