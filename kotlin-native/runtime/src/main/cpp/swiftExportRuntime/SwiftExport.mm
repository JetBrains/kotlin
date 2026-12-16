/*
 * Copyright 2010-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#include "SwiftExport.hpp"

#if KONAN_OBJC_INTEROP

#include "CompilerConstants.hpp"
#include "KAssert.h"
#include "Memory.h"
#include "Runtime.h"
#include "ExternalRCRef.hpp"
#include "WritableTypeInfo.hpp"
#include "std_support/Atomic.hpp"
#include "Types.h"
#include "ObjCExport.h"

#if defined(__LP64__)
#include <chrono>
#include <mutex>
#include <string>
#include <unordered_map>
#include <unordered_set>
#include <vector>

#include <mach-o/dyld.h>

#include "KString.h"
#include "Logging.hpp"
#include "rdsm/class.h"
#include "rdsm/conformance.h"
#include "rdsm/reflect.h"
#include "rdsm/sweep.h"
#endif

using namespace kotlin;

@interface NSObject(KotlinRuntimeSupport)
+ (Class)_Kotlin_SwiftExport_wrapIntoExistential:(Class)cls; // defined in KotlinRuntimeSupport.swift
@end

static Class Kotlin_SwiftExport_wrapIntoExistential(Class cls) {
    RuntimeAssert(
        [NSObject respondsToSelector:@selector(_Kotlin_SwiftExport_wrapIntoExistential:)],
        "Must only be used with Swift Export"
    );

    return [NSObject _Kotlin_SwiftExport_wrapIntoExistential:cls];
}

namespace {

Class createExistentialWrapperClass(const TypeInfo* typeInfo) noexcept {
    // We create a normal objc class generated on the fly, using objcexport mechanisms
    // It suits us as a viable existential marker, since it conforms to all the necessary protocols
    Class marker = Kotlin_ObjCExport_GetOrCreateObjCClass(typeInfo);
    // function provided by KotlinRuntimeSupport.swift, returns _KotlinExistential<marker>
    Class existential = Kotlin_SwiftExport_wrapIntoExistential(marker);

    RuntimeAssert(existential != nil, "Failed to create existential wrapper for %p", typeInfo);
    return existential;
}

typedef NS_OPTIONS(NSUInteger, WrapperClassOptions) {
WrapperClassOptionBoundBridges = 1 << 0,
    WrapperClassOptionExistentials = 1 << 1,
    WrapperClassOptionsAll = 0b11
};

Class computeWrapperClass(const TypeInfo *&typeInfo, WrapperClassOptions options) noexcept;

Class getOrCreateWrapperClass(const TypeInfo *typeInfo, WrapperClassOptions options) noexcept {
    auto &objCExport = kotlin::objCExport(typeInfo);
    std_support::atomic_ref<Class> clazz(objCExport.swiftClass);

    if (Class matchingClass = clazz.load(std::memory_order_acquire)) {
        // There's already a stored Class, but we need to determine if it fits `options`.
        if (auto *typeAdapter = objCExport.typeAdapter; typeAdapter != nullptr && typeAdapter->objCName != nullptr) {
            // The cached class is bound public wrapper...
            if (options & WrapperClassOptionBoundBridges) {
                // ...which is what we want
                return matchingClass;
            } else {
                // ...but we need an existential, so let's create one
                return createExistentialWrapperClass(typeInfo);
            }
        } else {
            // The cached class is an existential...
            if (options & WrapperClassOptionExistentials) {
                // ...which is what we want
                return matchingClass;
            } else {
                // ...but we need a bound public, so let's try to get one from parent
                auto* superTypeInfo = typeInfo->superType_;
                RuntimeAssert(superTypeInfo != nullptr, "Type %p has no super type", typeInfo);

                return getOrCreateWrapperClass(superTypeInfo, options);
            }
        }
    } else {
        // There's no cached class, let's compute one
        const TypeInfo *fittingTypeInfo = typeInfo;
        Class newlyCreated = computeWrapperClass(fittingTypeInfo, options);

        // If the returned wrapper class was created specifically for this typeInfo...
        if (fittingTypeInfo == typeInfo) {
            // ...We cache `wrapper` directly in `typeInfo`.
            // But don't rewrite it if it's not `nil`, and check that it's the same `Class`.
            Class expected = nil;
            if (!clazz.compare_exchange_strong(expected, newlyCreated, std::memory_order_acq_rel)) {
                RuntimeAssert(expected == newlyCreated, "Trying to store class %p for Kotlin type %p, but it already has %p", newlyCreated, typeInfo, expected);
                return expected;
            }
        }

        return newlyCreated;
    }
}

Class computeWrapperClass(const TypeInfo *&typeInfo, WrapperClassOptions options) noexcept {
    RuntimeAssert(options & WrapperClassOptionsAll, "options argument has to contain at least a single valid option");

    if (typeInfo == theAnyTypeInfo) {
        return nullptr;
    }

    auto& objCExport = kotlin::objCExport(typeInfo);
    Class matchingClass = nullptr;
    const TypeInfo *matchingClassTypeInfo = typeInfo;

    // Attempt to get bound class from the name stored in `typeAdapter`
    if (auto *typeAdapter = objCExport.typeAdapter) {
        if (auto *className = typeAdapter->objCName; className != nullptr && options & WrapperClassOptionBoundBridges) {
            matchingClass = objc_getClass(className);
            matchingClassTypeInfo = typeInfo;
            RuntimeAssert(matchingClass != nil, "Could not find class named %s stored for Kotlin type %p", className, typeInfo);
        }
    }

   // If allowed, attempt to resolve the closest name-bound parent class
    if (matchingClass == nil && (options & (WrapperClassOptionBoundBridges | WrapperClassOptionExistentials)) == WrapperClassOptionBoundBridges) {
        auto* superTypeInfo = typeInfo->superType_;
        RuntimeAssert(superTypeInfo != nullptr, "Type %p has no super type", typeInfo);

        matchingClassTypeInfo = superTypeInfo;
        matchingClass = getOrCreateWrapperClass(matchingClassTypeInfo, WrapperClassOptionBoundBridges);
    }

    // If allowed, we default to creating an existential
    if (matchingClass == nil && options & WrapperClassOptionExistentials) {
        matchingClassTypeInfo = typeInfo;
        matchingClass = createExistentialWrapperClass(typeInfo);
    }

    typeInfo = matchingClassTypeInfo;
    return matchingClass;
}

Class anyWrapperClass() {
    return Kotlin_ObjCExport_GetOrCreateObjCClass(theAnyTypeInfo); // This is KotlinBase, but renamed by our name clash resolution machinery.
}

#if defined(__LP64__)

// Dynamic wrappers. A Kotlin class that isn't exported, but has an exported class above it, gets a Swift class made at
// runtime that inherits the wrapper of its Kotlin superclass: hidden `X : Y` under an exported `S` bound
// to `W` get `F_X : F_Y : W`. Each fabricated class also conforms to the exported interfaces its Kotlin class adds over
// its Kotlin superclass, with the witness tables of `_KotlinExistential`'s conformances. The same class serves both
// class and protocol positions, so an object keeps one wrapper. A hidden class with only `Any` above it keeps its
// existential wrapper.

constexpr const char* kDynamicWrappersModule = "KotlinDynamicWrappers";
constexpr const char* kDynamicWrapperMarkerSelector = "__kotlinIsDynamicWrapper";
#if OBJC_BOOL_IS_BOOL
constexpr const char* kDynamicWrapperMarkerTypeEncoding = "B@:";
#else
constexpr const char* kDynamicWrapperMarkerTypeEncoding = "c@:";
#endif

// `+__kotlinIsDynamicWrapper` of every fabricated class. Nothing else implements it with this function.
BOOL dynamicWrapperMarker(id, SEL) {
    return YES;
}

// For the debug log, which reports what fabrication costs.
long long microsecondsSince(std::chrono::steady_clock::time_point start) noexcept {
    return std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now() - start).count();
}

bool isDynamicWrapperClass(Class cls) noexcept {
    static SEL selector = sel_registerName(kDynamicWrapperMarkerSelector);
    // Goes through the method cache, so it's cheap after the first call for a class.
    return class_getMethodImplementation(object_getClass(cls), selector) == reinterpret_cast<IMP>(dynamicWrapperMarker);
}

bool isBound(const TypeInfo* typeInfo) noexcept {
    auto* typeAdapter = kotlin::objCExport(typeInfo).typeAdapter;
    return typeAdapter != nullptr && typeAdapter->objCName != nullptr;
}

bool hasExportedSuperclass(const TypeInfo* typeInfo) noexcept {
    for (auto* superType = typeInfo->superType_; superType != nullptr && superType != theAnyTypeInfo; superType = superType->superType_) {
        if (isBound(superType)) {
            return true;
        }
    }
    return false;
}

// A Swift name made of the Kotlin FQ name, e.g. `com_example_Outer_Hidden`.
std::string dynamicWrapperName(const TypeInfo* typeInfo) noexcept {
    std::string name;
    if (typeInfo->packageName_ != nullptr) {
        name = kotlin::to_string<KStringConversionMode::UNCHECKED>(typeInfo->packageName_);
    }
    if (!name.empty()) {
        name += '.';
    }
    name += typeInfo->relativeName_ != nullptr ? kotlin::to_string<KStringConversionMode::UNCHECKED>(typeInfo->relativeName_) : "anonymous";
    for (char& c : name) {
        bool isIdentifierChar = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
        if (!isIdentifierChar) c = '_';
    }
    if (name.empty() || (name[0] >= '0' && name[0] <= '9')) {
        name.insert(0, "_");
    }
    return name;
}

// Fabrication is serialized: only the first crossing of each hidden class takes this lock. Never destroyed.
std::mutex& fabricationMutex() noexcept {
    static auto* mutex = new std::mutex();
    return *mutex;
}

/**
 * The protocols `_KotlinExistential` conforms to conditionally, by the Objective-C name of the condition's `_P` marker.
 * Each exported interface `P` has `extension _KotlinExistential: P, __P where Wrapped: _P`, so this maps `_P` to `P`,
 * `__P` and whatever else is generated under that condition. A fabricated class borrows those conformances.
 */
class ExistentialConformances {
public:
    // `existential` is any `_KotlinExistential<...>`, for its type descriptor.
    const std::vector<rdsm_protocol_t>* protocolsFor(const char* markerName, Class existential) noexcept {
        auto it = protocols_.find(markerName);
        if (it == protocols_.end() && sweptImageCount_ != _dyld_image_count()) {
            // Never swept, or images were loaded since, which may have brought new interfaces.
            sweep(rdsm_type_descriptor(static_cast<rdsm_metadata_t>(existential)));
            it = protocols_.find(markerName);
        }
        return it != protocols_.end() ? &it->second : nullptr;
    }

private:
    void sweep(const void* existentialDescriptor) noexcept {
        auto start = std::chrono::steady_clock::now();
        sweptImageCount_ = _dyld_image_count();
        protocols_.clear();
        if (existentialDescriptor == nullptr) {
            return;
        }

        rdsm_scope_t scope = {};
        scope.mechanism = rdsm_scope_mechanism_compiled_metadata;
        scope.images.kind = rdsm_image_selector_kind_default; // Skips the shared cache: no Kotlin interfaces there.

        __block size_t visited = 0;
        rdsm_conformance_enumeration_context_t context = rdsm_conformance_enumeration_context_create();
        rdsm_conformance_enumeration_context_set_predicate(context, ^rdsm_enumeration_action_t(const void* descriptor) {
            ++visited;
            rdsm_conformance_info_t info = rdsm_conformance_info(descriptor);
            bool matches = info.present && info.typeDescriptor == existentialDescriptor && info.numConditionalRequirements == 1;
            return matches ? rdsm_enumeration_action_accept : rdsm_enumeration_action_reject;
        });

        rdsm_conformance_iter_t iterator = rdsm_conformance_iter_begin(scope, context);
        const void* descriptor = nullptr;
        while (rdsm_conformance_iter_next(iterator, &descriptor)) {
            rdsm_conformance_info_t info = rdsm_conformance_info(descriptor);
            rdsm_generic_requirement_t condition = rdsm_generic_requirement(rdsm_conformance_conditional_requirements(descriptor), 0);
            if (!condition.present || condition.kind != rdsm_generic_requirement_kind_protocol || !condition.protocol.isObjC ||
                condition.protocol.objcProtocol == nullptr || info.protocol == nullptr) {
                continue;
            }
            auto* marker = static_cast<Protocol*>(const_cast<void*>(condition.protocol.objcProtocol));
            protocols_[protocol_getName(marker)].push_back(info.protocol);
        }
        rdsm_release(iterator);
        rdsm_release(context);
        RuntimeLogDebug({kotlin::logging::Tag::kRT}, "Swift Export: swept %zu conformance records in %u images for %zu interface markers in %lld us",
                visited, sweptImageCount_, protocols_.size(), microsecondsSince(start));
    }

    uint32_t sweptImageCount_ = 0;
    std::unordered_map<std::string, std::vector<rdsm_protocol_t>> protocols_;
};

ExistentialConformances& existentialConformances() noexcept {
    static auto* conformances = new ExistentialConformances();
    return *conformances;
}

struct AddedConformances {
    std::vector<const void*> markers;
    std::vector<rdsm_protocol_t> protocols;
    std::vector<rdsm_witness_table_t> donorTables;
};

bool collectAddedConformances(const TypeInfo* typeInfo, AddedConformances& added) noexcept {
    const TypeInfo* superType = typeInfo->superType_;
    std::unordered_set<const TypeInfo*> inherited(
            superType->implementedInterfaces_, superType->implementedInterfaces_ + superType->implementedInterfacesCount_);

    // `_KotlinExistential<marker of X>`: its marker adopts every `_P` of `X`, so it has every conformance `X` needs.
    // Its witnesses don't read `Wrapped`, which is what makes them valid for another class.
    Class donor = nil;
    for (int32_t i = 0; i < typeInfo->implementedInterfacesCount_; ++i) {
        const TypeInfo* interface = typeInfo->implementedInterfaces_[i];
        if (inherited.count(interface) != 0 || !isBound(interface)) {
            continue;
        }
        const char* markerName = kotlin::objCExport(interface).typeAdapter->objCName;
        if (donor == nil) {
            donor = createExistentialWrapperClass(typeInfo);
        }
        Protocol* marker = objc_getProtocol(markerName);
        const std::vector<rdsm_protocol_t>* protocols = existentialConformances().protocolsFor(markerName, donor);
        if (marker == nil || protocols == nullptr) {
            RuntimeLogWarning({kotlin::logging::Tag::kRT}, "Swift Export: %s implements %s, but _KotlinExistential has no conformances for it",
                    typeInfo->fqName().c_str(), markerName);
            return false;
        }
        added.markers.push_back(marker);
        for (rdsm_protocol_t protocol : *protocols) {
            rdsm_witness_table_t table = rdsm_conformance_lookup(static_cast<rdsm_metadata_t>(donor), protocol);
            if (table == nullptr) {
                RuntimeLogWarning({kotlin::logging::Tag::kRT}, "Swift Export: %s doesn't conform to %s",
                        class_getName(donor), rdsm_protocol_name(protocol));
                return false;
            }
            added.protocols.push_back(protocol);
            added.donorTables.push_back(table);
        }
    }
    return true;
}

bool commitConformances(Class cls, const AddedConformances& added) noexcept {
    size_t count = added.protocols.size();
    if (count == 0) {
        return true;
    }
    std::vector<rdsm_conformance_builder_t> builders;
    builders.reserve(count);
    for (size_t i = 0; i < count; ++i) {
        rdsm_conformance_builder_t builder = rdsm_conformance_builder_create(static_cast<rdsm_metadata_t>(cls), added.protocols[i]);
        rdsm_conformance_builder_copy_from(builder, added.donorTables[i]);
        builders.push_back(builder);
    }
    std::vector<rdsm_error_t> errors(count);
    rdsm_conformance_builder_commit_batch(builders.data(), count, nullptr, errors.data(), nullptr);

    bool committed = true;
    for (size_t i = 0; i < count; ++i) {
        if (errors[i].message != nullptr) {
            RuntimeLogWarning({kotlin::logging::Tag::kRT}, "Swift Export: cannot make %s conform to %s: %s",
                    class_getName(cls), rdsm_protocol_name(added.protocols[i]), errors[i].message);
            committed = false;
        }
        rdsm_release(builders[i]);
    }
    return committed;
}

Class fabricateWrapperClass(const TypeInfo* typeInfo, Class parent) noexcept {
    auto start = std::chrono::steady_clock::now();
    if (![parent isSubclassOfClass:anyWrapperClass()]) {
        RuntimeLogWarning({kotlin::logging::Tag::kRT}, "Swift Export: the wrapper of %s's superclass is %s, which isn't a KotlinBase subclass",
                typeInfo->fqName().c_str(), class_getName(parent));
        return nil;
    }

    AddedConformances added;
    if (!collectAddedConformances(typeInfo, added)) {
        return nil;
    }

    rdsm_objc_method_t marker = {};
    marker.selector = kDynamicWrapperMarkerSelector;
    marker.implementation = reinterpret_cast<const void*>(dynamicWrapperMarker);
    marker.typeEncoding = kDynamicWrapperMarkerTypeEncoding;
    marker.isClassMethod = true;

    std::string name = dynamicWrapperName(typeInfo);

    rdsm_class_spec_t spec = {};
    spec.name = name.c_str();
    spec.module = kDynamicWrappersModule;
    spec.superclass = static_cast<rdsm_metadata_t>(parent);
    spec.objcMethods = &marker;
    spec.objcMethodCount = 1;
    // Each `P` refines its `_P`, an Objective-C protocol, which the class has to adopt itself.
    spec.objcProtocols = added.markers.data();
    spec.objcProtocolCount = added.markers.size();

    rdsm_error_t error = {};
    rdsm_metadata_t metadata = rdsm_class_build(&spec, nullptr, &error);
    if (metadata == nullptr) {
        // The name may be taken: two Kotlin classes can sanitize to the same name, and another Kotlin binary in the
        // process may have fabricated the same class. The type info's address is unique in the process.
        name += "_" + std::to_string(reinterpret_cast<uintptr_t>(typeInfo));
        spec.name = name.c_str();
        error = {};
        metadata = rdsm_class_build(&spec, nullptr, &error);
    }
    if (metadata == nullptr) {
        RuntimeLogWarning({kotlin::logging::Tag::kRT}, "Swift Export: cannot make a wrapper class for %s: %s",
                typeInfo->fqName().c_str(), error.message != nullptr ? error.message : "unknown error");
        return nil;
    }

    // A Swift class's metadata is its Objective-C class object.
    Class fabricated = reinterpret_cast<Class>(const_cast<void*>(metadata));
    if (!commitConformances(fabricated, added)) {
        return nil;
    }
    RuntimeLogDebug({kotlin::logging::Tag::kRT}, "Swift Export: made %s for %s, adding %zu conformances to %s, in %lld us",
            class_getName(fabricated), typeInfo->fqName().c_str(), added.protocols.size(), class_getName(parent),
            microsecondsSince(start));
    return fabricated;
}

/**
 * Fabricates the wrapper class of `typeInfo`, a hidden class with an exported superclass, once, and caches it. `parent`
 * is the wrapper of its Kotlin superclass, or nil if that couldn't be made.
 *
 * A failure caches the existential instead and returns nil, so the class goes the classic way from now on instead of
 * retrying. Classes like this one are cached only here, under the lock, so a class never has two wrappers.
 */
Class getOrFabricateWrapperClass(const TypeInfo* typeInfo, Class parent) noexcept {
    std_support::atomic_ref<Class> cache(kotlin::objCExport(typeInfo).swiftClass);
    std::lock_guard guard(fabricationMutex());

    if (Class cached = cache.load(std::memory_order_acquire)) {
        return isDynamicWrapperClass(cached) ? cached : nil;
    }

    Class fabricated = parent != nil ? fabricateWrapperClass(typeInfo, parent) : nil;
    Class result = fabricated ?: createExistentialWrapperClass(typeInfo);
    Class expected = nil;
    bool stored = cache.compare_exchange_strong(expected, result, std::memory_order_acq_rel);
    RuntimeAssert(stored, "Trying to store class %p for Kotlin type %p, but it already has %p", result, typeInfo, expected);
    return fabricated;
}

/**
 * The wrapper class for any position, or nil when the classic selection has to decide: for `Any`, and for a hidden class
 * that couldn't be fabricated.
 */
Class dynamicWrapperFor(const TypeInfo* typeInfo) noexcept {
    if (typeInfo == theAnyTypeInfo) {
        return nil;
    }

    if (isBound(typeInfo)) {
        return getOrCreateWrapperClass(typeInfo, WrapperClassOptionBoundBridges);
    }

    std_support::atomic_ref<Class> cache(kotlin::objCExport(typeInfo).swiftClass);
    if (Class cached = cache.load(std::memory_order_acquire)) {
        if (isDynamicWrapperClass(cached)) {
            return cached;
        }
        return hasExportedSuperclass(typeInfo) ? nil : cached;
    }

    if (!hasExportedSuperclass(typeInfo)) {
        return getOrCreateWrapperClass(typeInfo, WrapperClassOptionExistentials);
    }

    Class parent = dynamicWrapperFor(typeInfo->superType_);
    return getOrFabricateWrapperClass(typeInfo, parent);
}

#endif // defined(__LP64__)

} // namespace

/**
 * Returns the most appropriate wrapper class reflecting the class hierarchy of the wrapped type.
 *
 * 1. For public exported classes: Returns their generated bound bridge class
 * 2. For private (unexported) classes: Returns the bridge class of their closest public ancestor
 * 3. For private classes without public ancestors (except kotlin.Any): Returns the universal existential wrapper
 * 4. For all other cases: Returns KotlinBase
 */
Class swiftExportRuntime::classWrapperFor(const TypeInfo* typeInfo) noexcept {
    RuntimeAssert(compiler::swiftExport(), "Only available in Swift Export");
    AssertThreadState(ThreadState::kNative); // May take some time.
#if defined(__LP64__)
    if (compiler::swiftExportDynamicRuntimeExtensions()) {
        if (Class result = dynamicWrapperFor(typeInfo)) {
            return result;
        }
    }
#endif
    Class result = getOrCreateWrapperClass(typeInfo, WrapperClassOptionBoundBridges)
        ?: getOrCreateWrapperClass(typeInfo, WrapperClassOptionExistentials)
        ?: anyWrapperClass();
    return result;
}

/**
 * Returns a wrapper class that represents the interfaces supported by the wrapped class.
 * The selection follows these rules:
 *
 * 1. For public exported classes: Returns their generated bound bridge class
 * 2. For private (unexported) classes: Returns the universal existential wrapper
 * 3. For all other cases: Returns KotlinBase
 */
Class swiftExportRuntime::protocolWrapperFor(const TypeInfo* typeInfo) noexcept {
    RuntimeAssert(compiler::swiftExport(), "Only available in Swift Export");
    AssertThreadState(ThreadState::kNative); // May take some time.
#if defined(__LP64__)
    if (compiler::swiftExportDynamicRuntimeExtensions()) {
        if (Class result = dynamicWrapperFor(typeInfo)) {
            return result;
        }
    }
#endif
    Class result = getOrCreateWrapperClass(typeInfo, WrapperClassOptionBoundBridges | WrapperClassOptionExistentials) ?: anyWrapperClass();
    return result;
}

extern "C" const TypeInfo* Kotlin_ObjCExport_getAssociatedTypeInfo(Class clazz);
extern "C" const TypeInfo* Kotlin_SwiftExport_getBoundKotlinTypeInfoForClass(Class clazz);
extern "C" const TypeInfo* Kotlin_SwiftExport_getOrCreateTypeInfoForSwiftSubclass(Class swiftSubclass, Class boundClass, const TypeInfo* kotlinSuperTypeInfo);

/// Allocates an uninitialized Kotlin instance for a Swift subclass of an exported Kotlin class.
RUNTIME_EXPORT RUNTIME_WEAK extern "C" void* Kotlin_SwiftExport_allocInstanceForSwiftSubclass(Class swiftSubclass) {
    RuntimeAssert(compiler::swiftExport(), "Only available in Swift Export");

    Kotlin_initRuntimeIfNeeded();
    // Class lookups below may instantiate Swift metadata and trigger +initialize, so they have to happen in the native state.
    kotlin::AssertThreadState(kotlin::ThreadState::kNative);

    const TypeInfo* typeInfo = Kotlin_ObjCExport_getAssociatedTypeInfo(swiftSubclass);
    if (typeInfo == nullptr) {
        typeInfo = Kotlin_SwiftExport_getBoundKotlinTypeInfoForClass(swiftSubclass);
    }
    if (typeInfo == nullptr) {
        const TypeInfo* kotlinSuperTypeInfo = nullptr;
        Class boundClass = nil;
        for (Class cls = class_getSuperclass(swiftSubclass); cls != nil; cls = class_getSuperclass(cls)) {
            if (const TypeInfo* candidate = Kotlin_SwiftExport_getBoundKotlinTypeInfoForClass(cls)) {
                kotlinSuperTypeInfo = candidate;
                boundClass = cls;
                break;
            }
        }
        RuntimeAssert(kotlinSuperTypeInfo != nullptr, "No bound Kotlin superclass found for Swift subclass %s", class_getName(swiftSubclass));
        typeInfo = Kotlin_SwiftExport_getOrCreateTypeInfoForSwiftSubclass(swiftSubclass, boundClass, kotlinSuperTypeInfo);
    }

    kotlin::ThreadStateGuard guard(kotlin::ThreadState::kRunnable);
    ObjHolder holder;
    ObjHeader* instance = AllocInstance(typeInfo, holder.slot());
    return mm::createRetainedExternalRCRef(instance);
}
#endif
