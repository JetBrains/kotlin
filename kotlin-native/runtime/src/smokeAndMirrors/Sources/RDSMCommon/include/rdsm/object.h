// rdsm/object.h: the reference-counted objects of the C surface, opaque pointers with a dynamic
// lifetime, retained and released through `rdsm_retain` and `rdsm_release`.

#ifndef RDSM_OBJECT_H
#define RDSM_OBJECT_H

#include "rdsm/defines.h"
#include <stddef.h>

// Objects are Objective-C objects where the runtime is available. Define RDSM_OBJC_OBJECTS to 0 before including
// this header for the reference-counted fallback, which has the same API.
#ifndef RDSM_OBJC_OBJECTS
#if defined(__APPLE__) && defined(__has_include)
#if __has_include(<objc/runtime.h>)
#define RDSM_OBJC_OBJECTS 1
#endif
#endif
#endif
#ifndef RDSM_OBJC_OBJECTS
#define RDSM_OBJC_OBJECTS 0
#endif

#if RDSM_OBJC_OBJECTS && __has_attribute(objc_bridge)
#define _RDSM_OBJECT_BRIDGE __attribute__((objc_bridge(id)))
#else
#define _RDSM_OBJECT_BRIDGE
#endif

/// Declares the opaque object type `name_t`.
/// It imports into Swift as a class that Swift retains, and works with ARC and CFRetain. Under the reference-counted
/// fallback it imports as an unmanaged pointer, retained and released with `rdsm_retain` and `rdsm_release`.
#define RDSM_OBJECT(name) typedef struct _RDSM_OBJECT_BRIDGE name *name##_t

RDSM_ASSUME_NONNULL_BEGIN

/// Any object, as `CFTypeRef` is any CF object. A concrete object pointer converts to it implicitly.
typedef const void *rdsm_object_t;

/// Retains `object` and returns it. Accepts NULL and returns NULL.
RDSM_EXTERN rdsm_object_t _Nullable rdsm_retain(rdsm_object_t _Nullable object);

/// Releases one reference to `object`. Accepts NULL.
/// The last release runs the object's destructor synchronously, on the releasing thread. Releasing an
/// iterator is how you end its iteration early.
RDSM_EXTERN void rdsm_release(rdsm_object_t _Nullable object);

/// Returns the number of live objects of every kind: created and not yet destroyed.
RDSM_EXTERN size_t rdsm_object_live_count(void);

RDSM_ASSUME_NONNULL_END

#endif  // RDSM_OBJECT_H
