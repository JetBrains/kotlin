/*
 * Copyright 2010-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

#import "Types.h"
#import "Memory.h"

#if KONAN_OBJC_INTEROP

#include <variant>

#import <Foundation/Foundation.h>
#import <objc/runtime.h>
#import <objc/objc-exception.h>
#import <dispatch/dispatch.h>

#import "CallsChecker.hpp"
#import "KotlinBase.h"
#include "ObjCBackRef.hpp"
#import "ObjCExport.h"
#import "ObjCExportInit.h"
#import "ObjCExportPrivate.h"
#import "Runtime.h"
#import "concurrent/Mutex.hpp"
#import "Exceptions.h"
#include "ExternalRCRef.hpp"
#include "WritableTypeInfo.hpp"
#include "TypeInfoObjCExportAddition.hpp"
#include "std_support/Atomic.hpp"
#include "swiftExportRuntime/SwiftExport.hpp"
#include "StackTrace.hpp"

extern "C" const TypeInfo* Kotlin_SwiftExport_getOrCreateTypeInfoForSwiftSubclass(Class, Class, const TypeInfo*);
extern "C" void* Kotlin_SwiftExport_allocInstanceForSwiftSubclass(Class);

@interface NSObject (NSObjectPrivateMethods)
// Implemented for NSObject in libobjc/NSObject.mm
-(BOOL)_tryRetain;
@end

static void injectToRuntime();

extern "C" KInt Kotlin_hashCode(KRef str);
extern "C" KBoolean Kotlin_equals(KRef lhs, KRef rhs);
extern "C" OBJ_GETTER(Kotlin_toString, KRef obj);
extern "C" KBoolean Kotlin_IsList(KRef obj);

namespace {

using PermanentRef = KRef;
using RegularRef = kotlin::mm::ObjCBackRef;

struct {
    const KotlinToObjCMethodAdapter *toString;
    const KotlinToObjCMethodAdapter *hashCode;
    const KotlinToObjCMethodAdapter *equals;
} anyReverseAdapters = {};

static void initializeAnyMemberReverseAdapters(void) noexcept;
static VTableElement nonRecursiveAnyMemberImpl(KRef obj, const KotlinToObjCMethodAdapter *adapter) noexcept;

}

// Note: `KotlinBase`'s `toKotlin` and `_tryRetain` methods will terminate if
// called with non-frozen object on a wrong worker. `retain` will also terminate
// in these conditions if backref's refCount is zero.

@implementation KotlinBase {
  std::variant<RegularRef, PermanentRef> refHolder;
}

-(KRef)toKotlin:(KRef*)OBJ_RESULT {
    auto obj = std::visit([](auto&& arg) noexcept -> KRef {
        using T = std::decay_t<decltype(arg)>;
        if constexpr (std::is_same_v<T, PermanentRef>) {
            return arg;
        } else if constexpr (std::is_same_v<T, RegularRef>) {
            return *arg;
        }
    }, refHolder);
    RETURN_OBJ(obj);
}

+(void)load {
  injectToRuntime();
}

+(void)initialize {
  if (kotlin::mm::IsCurrentThreadRegistered()) {
    kotlin::AssertThreadState(kotlin::ThreadState::kNative);
  }
  if (self == [KotlinBase class]) {
    injectToRuntime(); // In case `initialize` is called before `load` (see e.g. https://youtrack.jetbrains.com/issue/KT-50982).
    Kotlin_ObjCExport_initialize();
    initializeAnyMemberReverseAdapters();
  }
  if (kotlin::compiler::swiftExport()) {
      // Swift Export generates types that don't need to be additionally initialized.
      return;
  }
  Kotlin_ObjCExport_initializeClass(self);
}

+(instancetype)allocWithZone:(NSZone*)zone {
  if (kotlin::compiler::swiftExport()) {
      // Swift Export types create Kotlin object themselves and do not dynamically associate
      // Swift type info with Kotlin type info.
      return [super allocWithZone:zone];
  }

  Kotlin_initRuntimeIfNeeded();
  kotlin::ThreadStateGuard guard(kotlin::ThreadState::kRunnable);

  KotlinBase* result = [super allocWithZone:zone];

  const TypeInfo* typeInfo = Kotlin_ObjCExport_getAssociatedTypeInfo(self);
  if (typeInfo == nullptr) {
    [NSException raise:NSGenericException
          format:@"%s is not allocatable or +[KotlinBase initialize] method wasn't called on it",
          class_getName(object_getClass(self))];
  }

  if (typeInfo->instanceSize_ < 0) {
    [NSException raise:NSGenericException
          format:@"%s must be allocated and initialized with a factory method",
          class_getName(object_getClass(self))];
  }
  ObjHolder holder;
  auto obj = AllocInstanceWithAssociatedObject(typeInfo, result, holder.slot());
  RuntimeAssert(obj != nullptr, "Allocated null");
  RuntimeAssert(!obj->permanent(), "Allocated permanent object");
  result->refHolder.emplace<RegularRef>(obj);
  return result;
}

+(instancetype)createRetainedWrapper:(ObjHeader*)obj {
  kotlin::AssertThreadState(kotlin::ThreadState::kRunnable);

  if (kotlin::compiler::swiftExport()) {
    void *ref = kotlin::mm::createRetainedExternalRCRef(obj);
    kotlin::ThreadStateGuard guard(kotlin::ThreadState::kNative);
    return [self _createClassWrapperForExternalRCRef:ref];
  }

  KotlinBase* candidate = [super allocWithZone:nil];
  bool permanent = obj->permanent();

  if (!permanent) { // TODO: permanent objects should probably be supported as custom types.
    auto& candidateRegularRef = candidate->refHolder.emplace<RegularRef>(obj);
    if (id old = AtomicCompareAndSwapAssociatedObject(obj, nullptr, candidate)) {
      kotlin::ThreadStateGuard guard(kotlin::ThreadState::kNative);
      candidateRegularRef.release();
      [candidate releaseAsAssociatedObject];
      return objc_retain(old);
    }
  } else {
    candidate->refHolder.emplace<PermanentRef>(obj);
  }

  return candidate;
}

-(instancetype)retain {
    if (auto* ref = std::get_if<RegularRef>(&refHolder)) {
        ref->retain();
    } else {
        [super retain];
    }
    return self;
}

-(BOOL)_tryRetain {
    if (auto* ref = std::get_if<RegularRef>(&refHolder)) {
        return ref->tryRetain();
    } else {
        return [super _tryRetain];
    }
}

-(oneway void)release {
    if (auto* ref = std::get_if<RegularRef>(&refHolder)) {
        ref->release();
    } else {
        [super release];
    }
}

-(void)releaseAsAssociatedObject {
    RuntimeAssert(std::holds_alternative<RegularRef>(refHolder), "Can only be called for regular objects");
    // No need for any special handling. Weak reference handling machinery
    // has already cleaned up the reference to Kotlin object.
    [super release];
}

- (instancetype)copyWithZone:(NSZone *)zone {
  // TODO: write documentation.
  return [self retain];
}

+ (id)_createClassWrapperForExternalRCRef:(void *)ref {
    RuntimeAssert(kotlin::compiler::swiftExport(), "Must be used in Swift Export only");
    kotlin::AssertThreadState(kotlin::ThreadState::kNative);

    auto externalRCRef = static_cast<kotlin::mm::RawExternalRCRef *>(ref);
    Class bestFittingClass = kotlin::swiftExportRuntime::classWrapperFor(kotlin::mm::typeOfExternalRCRef(externalRCRef));

    RuntimeAssert(
            [bestFittingClass isSubclassOfClass:self], "Best-fitting class is %s which is not a subclass of self (%s)",
            class_getName(bestFittingClass), class_getName(self));

    // Call unsafe initializer with the best-fitting class.
    return [[bestFittingClass alloc] initWithExternalRCRefUnsafe:ref options:KotlinBaseConstructionOptionsAsBestFittingWrapper];
}

+ (id)_createProtocolWrapperForExternalRCRef:(void *)ref conformsTo:(NS_NOESCAPE BOOL (^)(Class))conformsTo {
    RuntimeAssert(kotlin::compiler::swiftExport(), "Must be used in Swift Export only");
    kotlin::AssertThreadState(kotlin::ThreadState::kNative);

    auto externalRCRef = reinterpret_cast<kotlin::mm::RawExternalRCRef*>(ref);

    const TypeInfo *typeInfo = kotlin::mm::typeOfExternalRCRef(externalRCRef);
    Class bestFittingClass = kotlin::swiftExportRuntime::classWrapperFor(typeInfo);

    if (conformsTo != nil && conformsTo(bestFittingClass)) {
        return [[bestFittingClass alloc] initWithExternalRCRefUnsafe:ref options:KotlinBaseConstructionOptionsAsBestFittingWrapper];
    } else {
        Class wrapperClass = kotlin::swiftExportRuntime::protocolWrapperFor(typeInfo);

        KotlinBaseConstructionOptions options = wrapperClass == bestFittingClass ?
            KotlinBaseConstructionOptionsAsBestFittingWrapper : KotlinBaseConstructionOptionsAsExistentialWrapper;

        return [[wrapperClass alloc] initWithExternalRCRefUnsafe:ref options:options];
    }
}

- (instancetype)init {
    if (!kotlin::compiler::swiftExport()) {
        return [super init];
    }

    void* ref = Kotlin_SwiftExport_allocInstanceForSwiftSubclass([self class]);
    return [self constructWithExternalRCRefUnsafe:ref options:KotlinBaseConstructionOptionsAsBoundBridge];
}

/*
 * KotlinBase maintains a 1:1 association between wrapper instances and Kotlin objects for better performance and object identity preservation.
 * However, in rare cases multiple wrapper types may be required for a single Kotlin object, with only the designated "best-fitting" wrapper being cached.
 *
 * Swift Export runtime offers two methods for wrapper class resolution:
 * 1. classWrapperFor(): preserves class hierarchy relationship guarantees
 * 2. protocolWrapperFor(): preserves protocol conformance guarantees
 *
 * We postulate that class hierarchy preservation takes precedence; thus classWrapperFor() output is designated
 * as best-fitting wrapper. Implementation handles instance caching/substitution based on
 * wrapper designation from call sites.
 *
 * @see `_createProtocolWrapperForExternalRCRef`
 * @see `_createClassWrapperForExternalRCRef`
 */
- (instancetype)initWithExternalRCRefUnsafe:(void *)ref options:(KotlinBaseConstructionOptions)options {
    return [self constructWithExternalRCRefUnsafe:ref options:options];
}

- (instancetype)constructWithExternalRCRefUnsafe:(void *)ref options:(KotlinBaseConstructionOptions)options __attribute__((objc_direct)) {
    RuntimeAssert(kotlin::compiler::swiftExport(), "Must be used in Swift Export only");
    kotlin::AssertThreadState(kotlin::ThreadState::kNative);

    auto externalRCRef = static_cast<kotlin::mm::RawExternalRCRef *>(ref);

    BOOL shouldCache = options == KotlinBaseConstructionOptionsAsBestFittingWrapper || options == KotlinBaseConstructionOptionsAsBoundBridge;
    BOOL shouldSubstitute = options == KotlinBaseConstructionOptionsAsBestFittingWrapper;
    BOOL shouldTrapOnSubstitution = options == KotlinBaseConstructionOptionsAsBoundBridge;

    if (auto obj = kotlin::mm::externalRCRefAsPermanentObject(externalRCRef)) {
        refHolder.emplace<PermanentRef>(obj);
        // Cannot attach associated objects to permanent objects.
        return self;
    }

    auto& regularRef = refHolder.emplace<RegularRef>(kotlin::mm::ExternalRCRefImpl::fromRaw(externalRCRef));

    id newSelf = ({
        // TODO: Make it okay to get/replace associated objects w/o runnable state.
        kotlin::CalledFromNativeGuard guard;
        // `ref` holds a strong reference to obj, no need to place obj onto a stack.
        KRef obj = regularRef.ref();

        // ObjC needs a NSArray for List and Swift Export is exporting custom types.
        // We skip caching these custom types to make sure we don't break ObjC code.
        // Note: Swift subclasses need the cache (and we can't forward them to Kotlin at this point),
        // so for now Swift subclasses for List types aren't supported.
        // TODO: Properly fix issue with conflicting associated objects KT-88831
        // TODO: Support Swift subclasses for List types KT-88831
        BOOL isSwiftSubclass = (obj->type_info()->flags_ & TF_OBJC_DYNAMIC) != 0;
        if (!isSwiftSubclass && Kotlin_IsList(obj)) {
            shouldCache = NO;
        }

        shouldCache ? AtomicCompareAndSwapAssociatedObject(obj, nullptr, self) : Kotlin_ObjCExport_GetAssociatedObject(obj);
    });

    RuntimeCheck(shouldSubstitute || !shouldTrapOnSubstitution || newSelf == nullptr, "Newly created Kotlin object for bound bridge type should never have an associated object. Please submit a bug report.");

    // For Swift subclasses of exported Kotlin classes: create a TypeInfo with patched vtable
    // so that Kotlin virtual dispatch reaches Swift overrides via reverse bridges.
    if (shouldTrapOnSubstitution) {
        kotlin::CalledFromNativeGuard guard;
        KRef obj = regularRef.ref();
        const TypeInfo* currentTypeInfo = obj->type_info();
        const ObjCTypeAdapter* adapter = kotlin::objCExport(currentTypeInfo).typeAdapter;
        if (adapter != nullptr && adapter->objCName != nullptr) {
            auto patchedTypeInfo = [adapter, currentTypeInfo, self]() noexcept -> const TypeInfo* {
                // Class lookups below may instantiate Swift metadata and trigger +initialize, so they have to happen in the native state.
                kotlin::ThreadStateGuard guard(kotlin::ThreadState::kNative);
                Class boundClass = objc_getClass(adapter->objCName);
                if (boundClass != nil && [self class] != boundClass && [[self class] isSubclassOfClass:boundClass]) {
                    return Kotlin_SwiftExport_getOrCreateTypeInfoForSwiftSubclass([self class], boundClass, currentTypeInfo);
                }
                return nullptr;
            }();
            if (patchedTypeInfo != nullptr && patchedTypeInfo != currentTypeInfo) {
                    kotlin::ThreadStateGuard guard(kotlin::ThreadState::kRunnable);
                    auto* typeInfoSlot = clearPointerBits(obj->typeInfoOrMeta_, OBJECT_TAG_MASK);
                    kotlin::std_support::atomic_ref{typeInfoSlot->typeInfo_}
                        .store(const_cast<TypeInfo*>(patchedTypeInfo), std::memory_order_release);
            }
        }
    }

    if (![[newSelf class] isSubclassOfClass:[self class]] || !shouldSubstitute) {
        // No previous associated object was set or it wasn't fitting for substitution.
        return self;
    }

    KotlinBase* retiredSelf = self; // old `self`
    self = [newSelf retain]; // new `self`, retained.

    // Fully release old `self`:
    [retiredSelf release]; // decrement ExternalRCRef refcount,
    [retiredSelf releaseAsAssociatedObject]; // and decrement NSObject refcount.

    // Return new `self`.
    return self;
}

- (void *)externalRCRef {
    auto ref = std::visit([](auto&& arg) noexcept -> kotlin::mm::RawExternalRCRef* {
        using T = std::decay_t<decltype(arg)>;
        if constexpr (std::is_same_v<T, PermanentRef>) {
            return kotlin::mm::permanentObjectAsExternalRCRef(arg);
        } else if constexpr (std::is_same_v<T, RegularRef>) {
            return arg.get()->toRaw();
        }
    }, refHolder);
    return static_cast<void *>(ref);
}

- (NSString *)description {
    kotlin::CalledFromNativeGuard guard;
    ObjHolder h1;
    ObjHolder h2;
    KRef obj = [self toKotlin:h1.slot()];
    if (VTableElement impl = nonRecursiveAnyMemberImpl(obj, anyReverseAdapters.toString)) {
        // Matches OBJ_GETTER(Kotlin_toString, KRef): the receiver first, the result slot last.
        using ToString = ObjHeader* (*)(KRef, ObjHeader**);
        return Kotlin_Interop_CreateNSStringFromKString(reinterpret_cast<ToString>(const_cast<void *>(impl))(obj, h2.slot()));
    }
    return Kotlin_Interop_CreateNSStringFromKString(Kotlin_toString(obj, h2.slot()));
}

- (NSUInteger)hash {
    kotlin::CalledFromNativeGuard guard;
    ObjHolder holder;
    KRef obj = [self toKotlin:holder.slot()];
    if (VTableElement impl = nonRecursiveAnyMemberImpl(obj, anyReverseAdapters.hashCode)) {
        using HashCode = KInt (*)(KRef);
        return static_cast<NSUInteger>(static_cast<uint32_t>(reinterpret_cast<HashCode>(const_cast<void *>(impl))(obj)));
    }
    return static_cast<NSUInteger>(static_cast<uint32_t>((Kotlin_hashCode(obj))));
}

- (BOOL)isEqual:(id)other {
    if (self == other) {
        return YES;
    }

    if (other == nil) {
        return NO;
    }

    // All `NSObject`'s, `__SwiftObject`'s and `NSProxy`-ies wrapping them should respond well to `toKotlin:`.
    // However, other system- or user- defined root classes may not.
    // But, at the very least, we expect them to conform to NSObject protocol. There's no test for that.
    if (![other respondsToSelector:Kotlin_ObjCExport_toKotlinSelector]) {
        return NO;
    }

    kotlin::CalledFromNativeGuard guard;
    ObjHolder lhsHolder;
    ObjHolder rhsHolder;
    KRef lhs = [self toKotlin:lhsHolder.slot()];
    KRef rhs = [other toKotlin:rhsHolder.slot()];
    if (VTableElement impl = nonRecursiveAnyMemberImpl(lhs, anyReverseAdapters.equals)) {
        using Equals = KBoolean (*)(KRef, KRef);
        return reinterpret_cast<Equals>(const_cast<void *>(impl))(lhs, rhs);
    }
    return Kotlin_equals(lhs, rhs);
}

@end

@interface NSObject (NSObjectToKotlin)
@end

@implementation NSObject (NSObjectToKotlin)
-(ObjHeader*)toKotlin:(ObjHeader**)OBJ_RESULT {
  RETURN_RESULT_OF(Kotlin_ObjCExport_convertUnmappedObjCObject, self);
}

-(void)releaseAsAssociatedObject {
  objc_release(self);
}
@end

@interface NSString (NSStringToKotlin)
@end

@implementation NSString (NSStringToKotlin)
-(ObjHeader*)toKotlin:(ObjHeader**)OBJ_RESULT {
  RETURN_RESULT_OF(Kotlin_Interop_CreateKStringFromNSString, self);
}
@end

extern "C" {

OBJ_GETTER(Kotlin_boxByte, KByte value);
OBJ_GETTER(Kotlin_boxShort, KShort value);
OBJ_GETTER(Kotlin_boxInt, KInt value);
OBJ_GETTER(Kotlin_boxLong, KLong value);
OBJ_GETTER(Kotlin_boxUByte, KUByte value);
OBJ_GETTER(Kotlin_boxUShort, KUShort value);
OBJ_GETTER(Kotlin_boxUInt, KUInt value);
OBJ_GETTER(Kotlin_boxULong, KULong value);
OBJ_GETTER(Kotlin_boxFloat, KFloat value);
OBJ_GETTER(Kotlin_boxDouble, KDouble value);

}

@interface NSNumber (NSNumberToKotlin)
@end

@implementation NSNumber (NSNumberToKotlin)
-(ObjHeader*)toKotlin:(ObjHeader**)OBJ_RESULT {
  const char* type = self.objCType;

  {
    // Extracting known primitive numbers and boxing them should be fast enough.
    kotlin::CallsCheckerIgnoreGuard guard;

    // TODO: the code below makes some assumption on char, short, int and long sizes.
    switch (type[0]) {
      case 'c': RETURN_RESULT_OF(Kotlin_boxByte, self.charValue);
      case 's': RETURN_RESULT_OF(Kotlin_boxShort, self.shortValue);
      case 'i': RETURN_RESULT_OF(Kotlin_boxInt, self.intValue);
      case 'l': if constexpr (sizeof(long) == 8) {
                  RETURN_RESULT_OF(Kotlin_boxLong, self.longLongValue);
                } else {
                  RETURN_RESULT_OF(Kotlin_boxInt, self.intValue);
                }
      case 'q': RETURN_RESULT_OF(Kotlin_boxLong, self.longLongValue);
      case 'C': RETURN_RESULT_OF(Kotlin_boxUByte, self.unsignedCharValue);
      case 'S': RETURN_RESULT_OF(Kotlin_boxUShort, self.unsignedShortValue);
      case 'I': RETURN_RESULT_OF(Kotlin_boxUInt, self.unsignedIntValue);
      case 'L': if constexpr (sizeof(long) == 8) {
                  RETURN_RESULT_OF(Kotlin_boxULong, self.unsignedLongLongValue);
                } else {
                  RETURN_RESULT_OF(Kotlin_boxUInt, self.unsignedIntValue);
                }
      case 'Q': RETURN_RESULT_OF(Kotlin_boxULong, self.unsignedLongLongValue);
      case 'f': RETURN_RESULT_OF(Kotlin_boxFloat, self.floatValue);
      case 'd': RETURN_RESULT_OF(Kotlin_boxDouble, self.doubleValue);
    }
  }

  RETURN_RESULT_OF(Kotlin_ObjCExport_convertUnmappedObjCObject, self);
}
@end

@interface NSDecimalNumber (NSDecimalNumberToKotlin)
@end

@implementation NSDecimalNumber (NSDecimalNumberToKotlin)
// Overrides [NSNumber toKotlin:] implementation.
-(ObjHeader*)toKotlin:(ObjHeader**)OBJ_RESULT {
  RETURN_RESULT_OF(Kotlin_ObjCExport_convertUnmappedObjCObject, self);
}
@end

static void injectToRuntimeImpl() {
  // If the code below fails, then it is most likely caused by KT-42254.
  constexpr const char* errorMessage = "runtime injected twice; https://youtrack.jetbrains.com/issue/KT-42254 might be related";

  RuntimeCheck(Kotlin_ObjCExport_toKotlinSelector == nullptr, errorMessage);
  Kotlin_ObjCExport_toKotlinSelector = @selector(toKotlin:);

  RuntimeCheck(Kotlin_ObjCExport_releaseAsAssociatedObjectSelector == nullptr, errorMessage);
  Kotlin_ObjCExport_releaseAsAssociatedObjectSelector = @selector(releaseAsAssociatedObject);
}

static void injectToRuntime() {
  static dispatch_once_t onceToken;
  dispatch_once(&onceToken, ^{
    injectToRuntimeImpl();
  });
}

namespace {

static void initializeAnyMemberReverseAdapters() noexcept {
  auto findAnyMemberReverseAdapter = [](SEL selector) noexcept -> const KotlinToObjCMethodAdapter *{
    const ObjCTypeAdapter *anyAdapter = kotlin::objCExport(theAnyTypeInfo).typeAdapter;
    if (anyAdapter == nullptr)
      return nullptr;
    for (int i = 0; i < anyAdapter->reverseAdapterNum; ++i) {
      const KotlinToObjCMethodAdapter *adapter = &anyAdapter->reverseAdapters[i];
      if (adapter->vtableIndex < 0 || adapter->kotlinImpl == nullptr)
        continue;
      if (sel_registerName(adapter->selector) == selector)
        return adapter;
    }
    return nullptr;
  };

  anyReverseAdapters = {
    .toString = findAnyMemberReverseAdapter(@selector(description)),
    .hashCode = findAnyMemberReverseAdapter(@selector(hash)),
    .equals = findAnyMemberReverseAdapter(@selector(isEqual:))
  };
}

VTableElement nonRecursiveAnyMemberImpl(KRef obj, const KotlinToObjCMethodAdapter *adapter) noexcept {
    if (!adapter)
        return nullptr;
    const TypeInfo* typeInfo = obj->type_info();
    const int vtableIndex = adapter->vtableIndex;
    // If the type is `TF_OBJC_DYNAMIC`, it's vtable entry for `Any` methods will point to
    // the reverse-adapter to the corresponding `NSObject` method. When an ObjC class (bound to a Kotlin class) does not
    // override these methods, they end up calling `KotlinBase`. `KotlinBase` now has to tie the recursive knot:
    // it must find the first non-`TF_OBJC_DYNAMIC` superclass and use its implementation; it acts as a sort
    // of a `super` call.
    while ((typeInfo->flags_ & TF_OBJC_DYNAMIC) != 0) {
        RuntimeAssert(typeInfo->superType_ != nullptr, "Type %p is TF_OBJC_DYNAMIC and doesn't have a super type", typeInfo);
        typeInfo = typeInfo->superType_;
    }
    return typeInfo->vtable()[vtableIndex];
}

} // namespace

#endif // KONAN_OBJC_INTEROP
