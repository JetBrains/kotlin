// object.c - both implementations of rdsm/object.h behind one API and ABI: an Objective-C instance under
// RDSM_OBJC_OBJECTS, whose dealloc runs a C function and whose reference count is the runtime's, or otherwise
// a plain header with an atomic count, the destructor, and the state pointer.
#include <rdsm/internal.h>

#include <stdatomic.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

// Tests/RDSMCommonSmoke compiles this file again in fallback mode. It sets _RDSM_OBJECT_MODE, since the public gate
// is already decided in the prebuilt module.
#ifndef _RDSM_OBJECT_MODE
#define _RDSM_OBJECT_MODE RDSM_OBJC_OBJECTS
#endif

#if _RDSM_OBJECT_MODE
#include <dispatch/dispatch.h>
#include <objc/message.h>
#include <objc/runtime.h>
#endif

RDSM_ASSUME_NONNULL_BEGIN

/// Leads the state: the state follows at the next 16-byte boundary.
typedef struct _rdsm_object_header {
#if !_RDSM_OBJECT_MODE
    atomic_intptr_t references;
#endif
    void (*_Nullable destroy)(void *state);
    void *state;
} _rdsm_object_header;

static atomic_size_t _rdsm_live_objects;

static void _rdsm_layout_state(_rdsm_object_header *header, void (*_Nullable destroy)(void *), size_t size) {
    uintptr_t first = (uintptr_t)(header + 1);
    header->state = (void *)((first + 15) & ~(uintptr_t)15);
    header->destroy = destroy;
    memset(header->state, 0, size);
}

static void _rdsm_destroy_state(_rdsm_object_header *header) {
    if (header->destroy)
        header->destroy(header->state);
    atomic_fetch_sub_explicit(&_rdsm_live_objects, 1, memory_order_relaxed);
}

#if _RDSM_OBJECT_MODE

// The ARC entry points, objc_retain and objc_release, are exported by libobjc and ABI-stable: the clang ARC
// specification defines them, but only objc-internal.h declares them.
extern id objc_retain(id object);
extern void objc_release(id object);

static _rdsm_object_header *_rdsm_header_of(id object) {
    return (_rdsm_object_header *)object_getIndexedIvars(object);
}

static void _rdsm_object_dealloc(id self, SEL _cmd) {
    _rdsm_destroy_state(_rdsm_header_of(self));
    // Not the superclass of object_getClass: a subclass swapped in at run time, as KVO does, leads back here.
    struct objc_super chain = {self, objc_getClass("NSObject")};
    ((void (*)(struct objc_super *, SEL))objc_msgSendSuper)(&chain, _cmd);
}

static Class _rdsm_object_class(void) {
    static Class cls;
    static dispatch_once_t once;
    dispatch_once(&once, ^{
        Class made = objc_allocateClassPair(objc_getClass("NSObject"), "RDSMObject", 0);
        class_addMethod(made, sel_registerName("dealloc"), (IMP)_rdsm_object_dealloc, "v@:");
        objc_registerClassPair(made);
        cls = made;
    });
    return cls;
}

void *_Nullable rdsm_object_create(size_t state_size, void (*_Nullable destroy)(void *state)) {
    // Room for the header, the state, and the worst-case alignment slack.
    id object = class_createInstance(_rdsm_object_class(), sizeof(_rdsm_object_header) + 16 + state_size);
    if (!object)
        return NULL;
    _rdsm_layout_state(_rdsm_header_of(object), destroy, state_size);
    atomic_fetch_add_explicit(&_rdsm_live_objects, 1, memory_order_relaxed);
    return object;
}

void *rdsm_object_state(rdsm_object_t object) {
    return _rdsm_header_of((id)object)->state;
}

rdsm_object_t _Nullable rdsm_retain(rdsm_object_t _Nullable object) {
    if (object)
        objc_retain((id)object);
    return object;
}

void rdsm_release(rdsm_object_t _Nullable object) {
    if (object)
        objc_release((id)object);
}

#else  // !_RDSM_OBJECT_MODE

void *_Nullable rdsm_object_create(size_t state_size, void (*_Nullable destroy)(void *state)) {
    _rdsm_object_header *header = calloc(1, sizeof(_rdsm_object_header) + 16 + state_size);
    if (!header)
        return NULL;
    atomic_init(&header->references, 1);
    _rdsm_layout_state(header, destroy, state_size);
    atomic_fetch_add_explicit(&_rdsm_live_objects, 1, memory_order_relaxed);
    return header;
}

void *rdsm_object_state(rdsm_object_t object) {
    return ((_rdsm_object_header *)object)->state;
}

rdsm_object_t _Nullable rdsm_retain(rdsm_object_t _Nullable object) {
    if (object)
        atomic_fetch_add_explicit(&((_rdsm_object_header *)object)->references, 1, memory_order_relaxed);
    return object;
}

void rdsm_release(rdsm_object_t _Nullable object) {
    if (!object)
        return;
    _rdsm_object_header *header = (_rdsm_object_header *)object;
    if (atomic_fetch_sub_explicit(&header->references, 1, memory_order_acq_rel) == 1) {
        _rdsm_destroy_state(header);
        free(header);
    }
}

#endif  // _RDSM_OBJECT_MODE

size_t rdsm_object_live_count(void) {
    return atomic_load_explicit(&_rdsm_live_objects, memory_order_relaxed);
}

RDSM_ASSUME_NONNULL_END
