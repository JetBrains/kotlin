#if defined(__LP64__)

#include "rdsm/class.h"
#include "rdsm/internal.h"

#include "Reflecting/AbiReaders.h"
#include "Fabricating/Allocator.h"
#include "Fabricating/ClassBuilder.h"
#include "Fabricating/FabricatedModule.h"

#include <cstring>
#include <string_view>
// swift/Runtime/HeapObject.h, declared here because the header pulls in stdlib-internal headers.
extern "C" void *swift_allocObject(const void *metadata, size_t requiredSize, size_t requiredAlignmentMask);

// The metadata pointer and refcount words every Swift heap object starts with.
constexpr size_t kHeapObjectHeaderSize = 2 * sizeof(void *);


namespace {
using rdsm::view;

// Stages the specification; only resolving an override's defining class can fail here.
bool stage(rdsm::ClassBuilder& builder, const rdsm_class_spec_t& spec, rdsm_error_t *error) {
    for (size_t i = 0; i < spec.fieldCount; ++i) {
        builder.addStored(view(spec.fields[i].name), spec.fields[i].type, view(spec.fields[i].objcTypeEncoding));
    }
    for (size_t i = 0; i < spec.overrideCount; ++i) {
        const rdsm_method_override_t& o = spec.overrides[i];
        const void *classDescriptor = rdsm::abi::classDescriptor(o.definingClass);
        if (!classDescriptor) {
            if (error)
                *error = {"an override's defining class has no Swift class descriptor", RDSM_ERRORS_CLASS + 37};
            return false;
        }
        if (!o.methodDescriptor || !o.implementation) {
            if (error)
                *error = {"an override has a null method descriptor or implementation", RDSM_ERRORS_CLASS + 38};
            return false;
        }
        builder.addOverride(classDescriptor, o.methodDescriptor, o.implementation);
    }
    for (size_t i = 0; i < spec.objcMethodCount; ++i) {
        const rdsm_objc_method_t& m = spec.objcMethods[i];
        builder.addObjCMethod(view(m.selector), m.implementation, view(m.typeEncoding), m.isClassMethod);
    }
    for (size_t i = 0; i < spec.objcPropertyCount; ++i) {
        const rdsm_objc_property_t& p = spec.objcProperties[i];
        builder.addObjCProperty(view(p.name), view(p.attributes), p.isClassProperty);
    }
    for (size_t i = 0; i < spec.objcProtocolCount; ++i)
        builder.addObjCProtocol(spec.objcProtocols[i]);
    if (spec.objcName && spec.objcName[0] != '\0')
        builder.setObjCName(spec.objcName);
    if (spec.parentType != nullptr)
        builder.setParentContext(spec.parentType);
    return true;
}
} // namespace

extern "C" bool rdsm_class_validate(const rdsm_class_spec_t *spec, rdsm_error_t *error) {
    if (!spec) {
        if (error)
            *error = {"spec must not be null", RDSM_ERRORS_CLASS + 39};
        return false;
    }
    rdsm::ClassBuilder builder(
        rdsm::view(spec->name),
        rdsm::moduleOrCaller(spec->module, __builtin_return_address(0)),
        spec->superclass
    );
    if (!stage(builder, *spec, error))
        return false;
    return rdsm::report(builder.validate(), error);
}

extern "C" rdsm_metadata_t rdsm_class_build(
    const rdsm_class_spec_t *spec,
    rdsm_allocator_t allocator,
    rdsm_error_t *error
) {
    if (!spec) {
        if (error)
            *error = {"spec must not be null", RDSM_ERRORS_CLASS + 40};
        return nullptr;
    }
    rdsm::ClassBuilder builder(
        rdsm::view(spec->name),
        rdsm::moduleOrCaller(spec->module, __builtin_return_address(0)),
        spec->superclass
    );
    if (!stage(builder, *spec, error))
        return nullptr;
    rdsm::Status status;
    const void *metadata = builder.commit(rdsm::resolveAllocator(allocator), &status);
    rdsm::report(status, error);
    return metadata;
}

extern "C" void *rdsm_class_alloc_instance(rdsm_metadata_t metadata, rdsm_error_t *error) {
    if (!metadata || rdsm::abi::classDescriptor(metadata) == nullptr) {
        if (error)
            *error = {"the metadata is not a Swift class's", RDSM_ERRORS_CLASS + 41};
        return nullptr;
    }
    if (error)
        *error = {nullptr, 0};
    size_t instanceSize = rdsm::abi::classInstanceSize(metadata);
    void *object = swift_allocObject(metadata, instanceSize, rdsm::abi::classInstanceAlignMask(metadata));

    // swift_allocObject leaves storage uninitialized. Zero destroys cleanly for references and for String and
    // Array, but not for an existential such as Any, whose destroyer reads its metadata word; the Swift layer
    // checks that first.
    if (object && instanceSize > kHeapObjectHeaderSize) {
        std::memset(static_cast<char *>(object) + kHeapObjectHeaderSize, 0, instanceSize - kHeapObjectHeaderSize);
    }
    return object;
}

extern "C" const char *rdsm_default_module_name(const void *addressInImage) {
    return rdsm::defaultModuleName(addressInImage ? addressInImage : __builtin_return_address(0));
}

#endif  // defined(__LP64__)
