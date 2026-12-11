// rdsm/object.hpp: C++ state behind rdsm/object.h objects, for the package's C++ cores.
// A C++-only convenience over the C contract: included textually, never imported through a module.

#ifndef RDSM_OBJECT_HPP
#define RDSM_OBJECT_HPP

#include <rdsm/internal.h>

#include <cstddef>
#include <new>
#include <utility>

namespace rdsm {

/// Creates an object whose state is a `T` constructed from `args`, and returns the object at +1, never
/// the state.
template <class T, class... Args> void *newObject(Args&&...args) {
    static_assert(alignof(T) <= 16, "object state is 16-byte aligned");
    void *object = rdsm_object_create(sizeof(T), [](void *state) { static_cast<T *>(state)->~T(); });
    new (rdsm_object_state(object)) T(std::forward<Args>(args)...);
    return object;
}

/// Returns the state of an object created by `newObject<T>`. Accepts NULL and returns NULL.
template <class T> T *stateOf(const void *object) {
    return object ? static_cast<T *>(rdsm_object_state(object)) : nullptr;
}

}  // namespace rdsm

#endif  // RDSM_OBJECT_HPP
