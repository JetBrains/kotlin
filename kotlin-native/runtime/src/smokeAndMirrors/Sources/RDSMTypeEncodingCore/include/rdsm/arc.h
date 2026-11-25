// rdsm/arc.h: the Objective-C ARC entry points, for the Swift layer. Nothing in the C core calls them.
//
// Every value is a `void *`, so Swift never manages it with its own ARC.

#ifndef RDSM_ARC_H
#define RDSM_ARC_H

#include <rdsm/defines.h>

RDSM_ASSUME_NONNULL_BEGIN

/// `objc_retain`: +1 on `obj`. Accepts NULL and a tagged pointer; returns `obj`.
extern void *_Nullable rdsm_arc_retain(void *_Nullable obj) __asm__("_objc_retain");

/// `objc_release`: -1 on `obj`. Accepts NULL and a tagged pointer.
extern void rdsm_arc_release(void *_Nullable obj) __asm__("_objc_release");

/// `objc_autorelease`: transfers `obj`'s +1 to the innermost pool, and returns `obj`.
extern void *_Nullable rdsm_arc_autorelease(void *_Nullable obj) __asm__("_objc_autorelease");

/// `objc_storeStrong`: retains `obj`, stores it into `*location`, and releases the old value.
///
/// `*location` must already be initialized; NULL counts as initialized.
extern void rdsm_arc_store_strong(void *_Nullable *_Nonnull location, void *_Nullable obj) __asm__("_objc_storeStrong");

/// `objc_initWeak`: registers an uninitialized variable as weak to `obj`, and returns `obj`.
extern void *_Nullable rdsm_arc_init_weak(void *_Nullable *_Nonnull location, void *_Nullable obj) __asm__(
    "_objc_initWeak"
);

/// `objc_destroyWeak`: unregisters an initialized weak variable, and leaves its bits unspecified.
extern void rdsm_arc_destroy_weak(void *_Nullable *_Nonnull location) __asm__("_objc_destroyWeak");

/// `objc_copyWeak`: initializes an uninitialized destination from an initialized weak source, leaving
/// the source unchanged.
extern void rdsm_arc_copy_weak(void *_Nullable *_Nonnull destination, void *_Nullable *_Nonnull source) __asm__(
    "_objc_copyWeak"
);

/// `objc_moveWeak`: initializes an uninitialized destination from an initialized weak source, and
/// destroys the source, leaving its bits unspecified.
extern void rdsm_arc_move_weak(void *_Nullable *_Nonnull destination, void *_Nullable *_Nonnull source) __asm__(
    "_objc_moveWeak"
);

/// `objc_loadWeak`: reads an initialized weak variable, retaining and autoreleasing the referent so it
/// survives to the innermost pool's drain.
extern void *_Nullable rdsm_arc_load_weak(void *_Nullable *_Nonnull location) __asm__("_objc_loadWeak");

RDSM_ASSUME_NONNULL_END

#endif // RDSM_ARC_H
