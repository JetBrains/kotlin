#if defined(__LP64__)

#include "Fabricating/ClassBuilder.h"
#include "rdsm/internal.h"

#include "Reflecting/AbiReaders.h"
#include "Fabricating/Allocator.h"
#include "Fabricating/FabricatedModule.h"
#include "Fabricating/FieldDescriptor.h"
#include "Fabricating/ObjCLayout.h"
#include "Fabricating/Registry.h"
#include "Fabricating/Trampoline.h"

// extern "C" functions here return MetadataResponse, as the runtime's own do; no C code calls them.
#pragma clang diagnostic ignored "-Wreturn-type-c-linkage"

#include "Util/PointerAuth.h"
#include "Util/VendoredABI.h"

#include <objc/runtime.h>

#include <algorithm>
#include <atomic>
#include <cassert>
#include <cstddef>
#include <dlfcn.h>
#include <mutex>
#include <unordered_map>
#include <unordered_set>

using namespace swift;

namespace rdsm {

const void *emptyObjCCache() {
    static const void *cache = dlsym(RTLD_DEFAULT, "_objc_empty_cache");
    return cache;
}

// Declared here because swift/Runtime/Metadata.h pulls in stdlib-internal headers.
namespace swiftrt {

// swift/Runtime/Metadata.h:226-229. `description` is in the form typeDescriptorArgument makes.
extern "C" SWIFT_CC(
    swift
) MetadataResponse swift_getSingletonMetadata(MetadataRequest request, const void *description);

// swift/Runtime/Metadata.h:768-774.
extern "C" SWIFT_CC(swift) MetadataDependency swift_initClassMetadata2(
    ClassMetadata *self,
    ClassLayoutFlags flags,
    size_t numFields,
    const TypeLayout *const *fieldTypes,
    size_t *fieldOffsets
);

} // namespace swiftrt

// Byte-layout mirrors. RD is a RelativeDirectPointer; RI a RelativeIndirectablePointer, whose low bit marks a cell.

namespace {

// TargetSingletonMetadataInitialization (Metadata.h:3937-3961), with the ResilientPattern arm of its union.
struct RawSingletonMetadataInitialization {
    int32_t initializationCache; // RD
    int32_t resilientPattern;    // RD
    int32_t completionFunction;  // RD
};
static_assert(sizeof(RawSingletonMetadataInitialization) == 12, "singleton-init record is 12 bytes");

// TargetClassDescriptor and its context-descriptor bases (Metadata.h:4234-4386).
struct RawClassDescriptorBase {
    uint32_t flags;                   // ContextDescriptorFlags       @0
    int32_t parent;                   // RI -> module or type         @4
    int32_t name;                     // RD -> C string               @8
    int32_t accessFunctionPtr;        // RD -> function               @12
    int32_t fields;                   // RD -> field descriptor       @16
    int32_t superclassType;           // RD -> mangled name           @20
    int32_t resilientMetadataBounds;  // RD -> bounds cell            @24
    uint32_t extraClassFlags;         // ExtraClassDescriptorFlags    @28
    uint32_t numImmediateMembers;     //                              @32
    uint32_t numFields;               //                              @36
    uint32_t fieldOffsetVectorOffset; //                              @40
};
static_assert(sizeof(RawClassDescriptorBase) == 44, "class descriptor base is 44 bytes");

// The trailing objects of a non-generic class with a resilient superclass (Metadata.h:4240-4258).
struct RawClassDescriptor {
    RawClassDescriptorBase base;                  // @0
    int32_t resilientSuperclass;                  // RD -> cell  @44
    RawSingletonMetadataInitialization singleton; // @48
};
static_assert(sizeof(RawClassDescriptor) == 60, "class descriptor total is 60 bytes");
static_assert(offsetof(RawClassDescriptor, resilientSuperclass) == 44, "");
static_assert(offsetof(RawClassDescriptor, singleton) == 48, "");

// TargetOverrideTableHeader (Metadata.h:741-745), at byte 60, since a fabricated class has no vtable.

struct RawOverrideTableHeader {
    uint32_t numEntries;
};
static_assert(sizeof(RawOverrideTableHeader) == 4, "override table header is 4 bytes");

// TargetMethodOverrideDescriptor (Metadata.h:710-723).
struct RawMethodOverrideDescriptor {
    int32_t classRef;  // RI -> cell -> defining class's descriptor
    int32_t methodRef; // RI -> cell -> its MethodDescriptor
    int32_t impl;      // RD -> function
};
static_assert(sizeof(RawMethodOverrideDescriptor) == 12, "method override descriptor is 12 bytes (Metadata.h:710-723)");

// TargetResilientClassMetadataPattern (Metadata.h:3903-3927).
struct RawResilientClassMetadataPattern {
    int32_t relocationFunction; // RD -> function; null selects swift_relocateClassMetadata
    int32_t destroy;            // RD -> function
    int32_t ivarDestroyer;      // RD -> function
    uint32_t flags;             // ClassFlags
    int32_t data;               // RD -> class_ro_t
    int32_t metaclass;          // RD -> metaclass
};
static_assert(sizeof(RawResilientClassMetadataPattern) == 24, "resilient pattern is 24 bytes");

// Field layouts for the shared completion function, keyed by class descriptor.

namespace {

std::mutex& fieldLayoutRegistryMutex() {
    static std::mutex m;
    return m;
}

std::unordered_map<const void *, std::vector<const TypeLayout *>>& fieldLayoutRegistry() {
    static std::unordered_map<const void *, std::vector<const TypeLayout *>> registry;
    return registry;
}

void registerFieldLayouts(const void *descriptor, std::vector<const TypeLayout *> layouts) {
    std::lock_guard<std::mutex> lock(fieldLayoutRegistryMutex());
    fieldLayoutRegistry()[descriptor] = std::move(layouts);
}

// Entries are never erased, so the returned pointer outlives the lock.
const std::vector<const TypeLayout *> *fabricatedFieldLayouts(const void *descriptor) {
    std::lock_guard<std::mutex> lock(fieldLayoutRegistryMutex());
    auto& registry = fieldLayoutRegistry();
    auto it = registry.find(descriptor);
    return it == registry.end() ? nullptr : &it->second;
}

// Above MALLOC_ALIGN_MASK an instance is AlignedAlloc'd, but the compiled ancestor's destroyer would free() it.
constexpr size_t kMaximumFieldAlignmentMask = 15;

struct DestroyableField {
    size_t offset;
    const Metadata *type;
};

// What the shared destroyers need for one fabricated class.
struct FabricatedClassRecord {
    // Fields of this class and its fabricated ancestors, which always form a suffix of the chain.
    std::vector<DestroyableField> fields;
    // The first compiled ancestor's destroyer.
    const void *chainedDestroyer = nullptr;
    // This class's own fields, for its `.cxx_destruct`.
    std::vector<DestroyableField> ownFields;
};

std::mutex& classRecordRegistryMutex() {
    static std::mutex m;
    return m;
}

std::unordered_map<const void *, FabricatedClassRecord>& classRecordRegistry() {
    static std::unordered_map<const void *, FabricatedClassRecord> registry;
    return registry;
}

// A class has a record exactly when its destroy word is rdsm_class_shared_destroy.
const FabricatedClassRecord *fabricatedClassRecord(const void *descriptor) {
    std::lock_guard<std::mutex> lock(classRecordRegistryMutex());
    auto& registry = classRecordRegistry();
    auto it = registry.find(descriptor);
    return it == registry.end() ? nullptr : &it->second;
}

// The map is node-based and never erased from, so the returned pointer stays valid.
FabricatedClassRecord *insertFabricatedClassRecord(const void *descriptor) {
    std::lock_guard<std::mutex> lock(classRecordRegistryMutex());
    return &classRecordRegistry()[descriptor];
}

} // namespace

// The completion function of every fabricated class (MetadataCompleter, Metadata.h:3537-3541).
extern "C" SWIFT_CC(swift) MetadataDependency rdsm_class_shared_completion(
    const Metadata *metadata,
    MetadataCompletionContext *,
    const TargetGenericMetadataPattern<InProcess> *
) {
    auto *cls = const_cast<ClassMetadata *>(reinterpret_cast<const ClassMetadata *>(metadata));

    const ClassDescriptor *description = cls->getDescription();
    const std::vector<const TypeLayout *> *fieldLayouts = fabricatedFieldLayouts(description);
    if (!fieldLayouts || fieldLayouts->empty()) {
        return swiftrt::swift_initClassMetadata2(
            cls,
            ClassLayoutFlags::Swift5Algorithm,
            /*numFields*/ 0,
            /*fieldTypes*/ nullptr,
            /*fieldOffsets*/ nullptr
        );
    }

    // swift_relocateClassMetadata has cached the descriptor's bounds before any completion function runs.
    uint32_t vectorWordIndex = 0;
    if (!abi::classFieldOffsetVectorIndex(description, vectorWordIndex)) {
        // Unreachable: commit() emits a field-offset vector for every class it registers layouts for.
        fatal("a fabricated class has field layouts but no field-offset vector");
    }
    auto *fieldOffsets = reinterpret_cast<size_t *>(reinterpret_cast<void **>(cls) + vectorWordIndex);

    return swiftrt::swift_initClassMetadata2(
        cls,
        ClassLayoutFlags::Swift5Algorithm,
        fieldLayouts->size(),
        fieldLayouts->data(),
        fieldOffsets
    );
}

// Destroys the fields of every fabricated level, then chains to the first compiled ancestor's destroyer.
extern "C" SWIFT_CC(swift) void rdsm_class_shared_destroy(SWIFT_CONTEXT HeapObject *object) {
    // A subclass from objc_allocateClassPair inherits this destroy word, but no descriptor.
    const FabricatedClassRecord *record = nullptr;
    for (const void *cls = object->metadata; cls && !record; cls = abi::classSuperclass(cls))
        if (const ClassDescriptor *descriptor = abi::classDescriptor(cls))
            record = fabricatedClassRecord(descriptor);
    if (!record) {
        fatal("the universal destroyer reached a class with no destruction record");
    }

    auto *bytes = reinterpret_cast<char *>(object);
    for (const DestroyableField& field : record->fields)
        field.type->vw_destroy(reinterpret_cast<OpaqueValue *>(bytes + field.offset));

    reinterpret_cast<HeapObjectDestroyer *>(const_cast<void *>(record->chainedDestroyer))(object);
}

// objc_destructInstance calls each class's own `.cxx_destruct`, so each class binds its own record.
extern "C" void rdsm_class_cxx_destruct(void *self, const FabricatedClassRecord *record) {
    if (!record)
        return;
    auto *bytes = reinterpret_cast<char *>(self);
    for (const DestroyableField& field : record->ownFields)
        field.type->vw_destroy(reinterpret_cast<OpaqueValue *>(bytes + field.offset));
}

// The access function of every fabricated class, reached through a trampoline that supplies the descriptor.
extern "C" SWIFT_CC(
    swift
) MetadataResponse rdsm_class_shared_access(MetadataRequest request, SWIFT_CONTEXT const void *descriptor) {
    return swiftrt::swift_getSingletonMetadata(request, typeDescriptorArgument(descriptor));
}

// The runtime resolves the superclass from SuperclassType; left null, the superclass becomes SwiftObject.
const char *emitSuperclassMangledName(Allocator& allocator, const void **cell) {
    auto *blob = static_cast<unsigned char *>(allocator.allocate(6, 1));
    blob[0] = 0x02; // symbolic reference to a context, through a cell (Demangler.h:381-395)
    int32_t relative = Allocator::relativeDirect(blob + 1, cell);
    __builtin_memcpy(blob + 1, &relative, sizeof(relative)); // unaligned
    blob[5] = 0x00;
    return reinterpret_cast<const char *>(blob);
}

// Committed classes by mangled name.

std::mutex& classCacheMutex() {
    static std::mutex m;
    return m;
}

std::unordered_set<std::string>& classCache() {
    static std::unordered_set<std::string> cache;
    return cache;
}

const char *const alreadyFabricated = "a class with this module and name has already been fabricated";

bool committedHere(const std::string& mangled) {
    std::lock_guard<std::mutex> lock(classCacheMutex());
    return classCache().count(mangled) != 0;
}

// Swift accessors assert on a pure Objective-C class, so its facts come from the Objective-C runtime.
struct SuperclassShape {
    const void *metadata = nullptr; // never the wrapper
    const ClassDescriptor *descriptor = nullptr; // null for a pure Objective-C class
    bool isPureObjC = false;
    bool usesSwiftRefcounting = false;
    size_t instanceSize = 0;
    const char *rejection = nullptr;
    int rejectionCode = 0;
};

SuperclassShape resolveSuperclass(const void *superclass) {
    SuperclassShape shape;
    if (!superclass) {
        shape.rejection = "superclass metadata must not be null";
        shape.rejectionCode = RDSM_ERRORS_CLASS + 1;
        return shape;
    }
    if (const void *wrapped = abi::objcClassWrapperClass(superclass))
        superclass = wrapped;
    shape.metadata = superclass;
    // getKind() reports every Objective-C class as Class.
    if (reinterpret_cast<const Metadata *>(superclass)->getKind() != MetadataKind::Class) {
        shape.rejection = "superclass is not class metadata";
        shape.rejectionCode = RDSM_ERRORS_CLASS + 2;
        return shape;
    }
    if (auto *descriptor = abi::classDescriptor(superclass)) {
        shape.descriptor = descriptor;
        shape.usesSwiftRefcounting =
            reinterpret_cast<const ClassMetadata *>(superclass)->Flags & ClassFlags::UsesSwiftRefcounting;
        shape.instanceSize = abi::classInstanceSize(superclass);
        return shape;
    }
    if (abi::classIsSwift(superclass)) {
        shape.rejection = "superclass is an artificial subclass, such as one key-value observing made; subclass the "
                          "class it was made from";
        shape.rejectionCode = RDSM_ERRORS_CLASS + 3;
        return shape;
    }
    auto cls = reinterpret_cast<Class>(const_cast<void *>(superclass));
    if (class_isMetaClass(cls)) {
        shape.rejection = "superclass is a metaclass";
        shape.rejectionCode = RDSM_ERRORS_CLASS + 4;
        return shape;
    }
    shape.isPureObjC = true;
    shape.usesSwiftRefcounting = false;
    // At least the rodata's instanceSize, so objc4 never slides the new ivars (reconcileInstanceVariables).
    shape.instanceSize = class_getInstanceSize(cls);
    return shape;
}

} // namespace

// Swift never calls the destroy word of an Objective-C-refcounted object.
extern "C" SWIFT_CC(swift) void rdsm_class_objc_root_destroy_trap(SWIFT_CONTEXT HeapObject *object) {
    (void)object;
    fatal("the Swift destroyer of a class with pure Objective-C heritage was called");
}


ClassBuilder::ClassBuilder(std::string_view name, std::string_view module, const void *superclassMetadata)
    : name_(name), module_(module), superclassMetadata_(superclassMetadata) {}

void ClassBuilder::setParentContext(const void *parentTypeMetadata) {
    parentContext_ = parentTypeMetadata;
}

void ClassBuilder::addOverride(const void *definingClassDescriptor, const void *methodDescriptor, const void *impl) {
    overrides_.push_back(MethodOverride{definingClassDescriptor, methodDescriptor, impl});
}

uint32_t ClassBuilder::addStored(
    std::string_view fieldName,
    const void *fieldTypeMetadata,
    std::string_view objcTypeEncoding
) {
    fields_.push_back(Field{std::string(fieldName), fieldTypeMetadata, std::string(objcTypeEncoding)});
    return static_cast<uint32_t>(fields_.size() - 1);
}

void ClassBuilder::addObjCMethod(
    std::string_view selectorName,
    const void *imp,
    std::string_view typeEncoding,
    bool isClassMethod
) {
    objcMethods_.push_back(ObjCMethod{std::string(selectorName), imp, std::string(typeEncoding), isClassMethod});
}

void ClassBuilder::addObjCProperty(std::string_view name, std::string_view attributes, bool isClassProperty) {
    objcProperties_.push_back(ObjCProperty{std::string(name), std::string(attributes), isClassProperty});
}

void ClassBuilder::addObjCProtocol(const void *protocol) {
    objcProtocols_.push_back(protocol);
}

void ClassBuilder::setObjCName(std::string_view objcName) {
    objcName_ = std::string(objcName);
}

namespace {

Status validateFields(const std::vector<ClassBuilder::Field>& fields) {
    std::unordered_set<std::string> seen;
    for (const ClassBuilder::Field& field : fields) {
        if (Status s = validateIdentifier(field.name, "field name must not be empty", RDSM_ERRORS_CLASS + 11); !s.ok())
            return s;
        if (!seen.insert(field.name).second)
            return {"two stored fields share a name", RDSM_ERRORS_CLASS + 12};
        if (!field.typeMetadata)
            return {"stored field type metadata must not be null", RDSM_ERRORS_CLASS + 13};

        auto *fieldType = reinterpret_cast<const Metadata *>(field.typeMetadata);
        const ValueWitnessTable *witnesses = fieldType->getValueWitnesses();
        if (!witnesses)
            return {"stored field type has no value witness table", RDSM_ERRORS_CLASS + 14};
        if (witnesses->getAlignmentMask() > kMaximumFieldAlignmentMask) {
            return {
                "a fabricated class cannot store a field that requires more than 16-byte alignment",
                RDSM_ERRORS_CLASS + 15
            };
        }
    }
    return {};
}

Status validateOverrides(const std::vector<ClassBuilder::MethodOverride>& overrides) {
    for (const ClassBuilder::MethodOverride& o : overrides) {
        abi::OverrideTargetInfo target = abi::overrideTarget(
            reinterpret_cast<const ClassDescriptor *>(o.definingClassDescriptor),
            o.methodDescriptor
        );
        if (!target.present)
            return {
                "an override's method descriptor is not one of its defining class's own vtable entries; name the "
                "class that introduced the member",
                RDSM_ERRORS_CLASS + 16
            };
        if (target.implIsData)
            return {
                "overriding an async method or a callee-allocated coroutine is not supported",
                RDSM_ERRORS_CLASS + 17
            };
    }
    return {};
}

Status validateObjCMethods(const std::vector<ClassBuilder::ObjCMethod>& methods) {
    std::unordered_set<std::string> instanceSelectors, classSelectors;
    for (const ClassBuilder::ObjCMethod& m : methods) {
        if (m.selector.empty())
            return {"an Objective-C method's selector must not be empty", RDSM_ERRORS_CLASS + 18};
        if (m.selector.find('\0') != std::string::npos)
            return {"an Objective-C method's selector must not contain a NUL byte", RDSM_ERRORS_CLASS + 19};
        if (!m.imp)
            return {"an Objective-C method's implementation must not be null", RDSM_ERRORS_CLASS + 20};
        if (m.selector == ".cxx_destruct" || m.selector == ".cxx_construct")
            return {
                "`.cxx_destruct` and `.cxx_construct` cannot be supplied; the builder emits `.cxx_destruct` itself",
                RDSM_ERRORS_CLASS + 21
            };
        if (m.types.empty())
            return {"an Objective-C method's type encoding must not be empty", RDSM_ERRORS_CLASS + 22};
        auto& seen = m.isClassMethod ? classSelectors : instanceSelectors;
        if (!seen.insert(m.selector).second)
            return {
                "two Objective-C methods on the same side (instance or class) share a selector",
                RDSM_ERRORS_CLASS + 23
            };
    }
    return {};
}

Status validateObjCProperties(const std::vector<ClassBuilder::ObjCProperty>& properties) {
    std::unordered_set<std::string> instanceProperties, classProperties;
    for (const ClassBuilder::ObjCProperty& p : properties) {
        if (p.name.empty())
            return {"an Objective-C property's name must not be empty", RDSM_ERRORS_CLASS + 24};
        if (p.attributes.empty())
            return {"an Objective-C property's attribute string must not be empty", RDSM_ERRORS_CLASS + 25};
        auto& seen = p.isClassProperty ? classProperties : instanceProperties;
        if (!seen.insert(p.name).second)
            return {
                "two Objective-C properties on the same side (instance or class) share a name",
                RDSM_ERRORS_CLASS + 26
            };
    }
    return {};
}

Status validateObjCName(const std::string& objcName) {
    if (objcName.empty())
        return {};
    if (objcName.find('\0') != std::string::npos)
        return {"the Objective-C class name must not contain a NUL byte", RDSM_ERRORS_CLASS + 28};
    if (objc_lookUpClass(objcName.c_str()) != nullptr)
        return {"an Objective-C class with this name is already registered in this process", RDSM_ERRORS_CLASS + 29};
    return {};
}

/// Emits a list with its entry size and no fixed-up flag, so the runtime registers and sorts selectors at realization.
template <class Entry> void *emitObjCList(Allocator& allocator, const std::vector<Entry>& entries) {
    if (entries.empty())
        return nullptr;
    auto *list = static_cast<ObjCListHeader *>(
        allocator.allocate(sizeof(ObjCListHeader) + entries.size() * sizeof(Entry), alignof(void *))
    );
    list->entsizeAndFlags = sizeof(Entry);
    list->count = static_cast<uint32_t>(entries.size());
    std::copy(entries.begin(), entries.end(), reinterpret_cast<Entry *>(list + 1));
    return list;
}

/// Emits one ivar per field, in order. The Swift runtime writes a size_t offset; objc4 reads its low 32 bits.
void *emitIvarList(Allocator& allocator, const std::vector<ClassBuilder::Field>& fields) {
    std::vector<ObjCIvarT> ivars;
    ivars.reserve(fields.size());
    for (const ClassBuilder::Field& field : fields) {
        const TypeLayout *layout = reinterpret_cast<const Metadata *>(field.typeMetadata)->getTypeLayout();
        auto *cell = static_cast<size_t *>(allocator.allocate(sizeof(size_t), alignof(size_t)));
        *cell = 0;
        ivars.push_back(
            ObjCIvarT{
                cell,
                allocator.emitCString(field.name),
                allocator.emitCString(field.objcTypeEncoding),
                static_cast<uint32_t>(__builtin_ctzl(layout->flags.getAlignmentMask() + 1)),
                static_cast<uint32_t>(layout->size)
            }
        );
    }
    return emitObjCList(allocator, ivars);
}

std::vector<ObjCPropertyT> propertyEntries(
    Allocator& allocator,
    const std::vector<ClassBuilder::ObjCProperty>& properties,
    bool classSide
) {
    std::vector<ObjCPropertyT> entries;
    for (const ClassBuilder::ObjCProperty& p : properties) {
        if (p.isClassProperty == classSide)
            entries.push_back(ObjCPropertyT{allocator.emitCString(p.name), allocator.emitCString(p.attributes)});
    }
    return entries;
}

void *emitProtocolList(Allocator& allocator, const std::vector<const void *>& protocols) {
    if (protocols.empty())
        return nullptr;
    auto *list = static_cast<ObjCProtocolListHeader *>(
        allocator.allocate(sizeof(ObjCProtocolListHeader) + protocols.size() * sizeof(const void *), alignof(void *))
    );
    list->count = protocols.size();
    std::copy(protocols.begin(), protocols.end(), reinterpret_cast<const void **>(list + 1));
    return list;
}

/// Stores a relative reference to `code` in `slot`, through a veneer when it is out of reach.
Status linkCode(Allocator& allocator, int32_t *slot, const void *code, const char *fallback, int32_t site) {
    Status reach;
    const void *target = allocator.reachableCode(slot, code, reach);
    if (!target)
        return relabeled(reach, fallback, site);
    *slot = Allocator::relativeDirect(slot, target);
    return {};
}

// `impl` has no indirect form, and an override body in another image can be over 2 GB away.
Status emitOverrideTable(
    Allocator& allocator,
    RawOverrideTableHeader *header,
    RawMethodOverrideDescriptor *entries,
    const std::vector<ClassBuilder::MethodOverride>& overrides
) {
    header->numEntries = static_cast<uint32_t>(overrides.size());
    for (size_t i = 0; i < overrides.size(); ++i) {
        const ClassBuilder::MethodOverride& o = overrides[i];
        entries[i].classRef = Allocator::relativeIndirectable(
            &entries[i].classRef,
            allocator.emitDescriptorCell(o.definingClassDescriptor)
        );
        entries[i].methodRef = Allocator::relativeIndirectable(
            &entries[i].methodRef,
            allocator.emitMethodDescriptorCell(o.methodDescriptor)
        );
        Status s = linkCode(
            allocator,
            &entries[i].impl,
            o.impl,
            "override implementation is out of relative-pointer range and no veneer could be placed",
            RDSM_ERRORS_CLASS + 34
        );
        if (!s.ok())
            return s;
    }
    return {};
}

/// Fills the record's field lists. Field offsets exist only after layout, and nothing outside a commit can allocate
/// an instance before this runs.
Status fillDestructionRecord(
    FabricatedClassRecord& record,
    const void *chainedDestroyer,
    std::vector<DestroyableField> inheritedFields,
    const void *metadata,
    const ObjCClassRoT& classRO,
    const std::vector<ClassBuilder::Field>& fields
) {
    record.chainedDestroyer = chainedDestroyer;
    record.fields = std::move(inheritedFields);
    record.fields.reserve(record.fields.size() + fields.size());
    record.ownFields.reserve(fields.size());
    auto *ivars =
        classRO.ivars ? reinterpret_cast<const ObjCIvarT *>(static_cast<ObjCListHeader *>(classRO.ivars) + 1) : nullptr;
    for (uint32_t i = 0; i < fields.size(); ++i) {
        abi::FieldInfo info = abi::typeField(metadata, i);
        const size_t *cell = ivars ? static_cast<const size_t *>(ivars[i].offset) : nullptr;
        if (!info.present || (!info.hasOffset && !cell))
            return {
                "a stored field could not be read back from the class's completed metadata",
                RDSM_ERRORS_CLASS + 36
            };
        DestroyableField field{
            info.hasOffset ? info.offset : *cell,
            reinterpret_cast<const Metadata *>(fields[i].typeMetadata)
        };
        record.fields.push_back(field);
        record.ownFields.push_back(field);
    }
    return {};
}

} // namespace

Status ClassBuilder::validate() const {
    if (Status s = validateIdentifier(name_, "class name must not be empty", RDSM_ERRORS_CLASS + 5); !s.ok())
        return s;
    ParentChain chain;
    if (Status s = resolveParentChain(parentContext_, module_, chain); !s.ok())
        return s;
    if (Status s = validateIdentifier(chain.module, "module name must not be empty", RDSM_ERRORS_CLASS + 6); !s.ok())
        return s;
    SuperclassShape super = resolveSuperclass(superclassMetadata_);
    if (super.rejection)
        return {super.rejection, super.rejectionCode};
    if (emptyObjCCache() == nullptr)
        return {"libobjc does not export _objc_empty_cache, which a fabricated metaclass needs", RDSM_ERRORS_CLASS + 7};
    // The pattern's Destroy and the descriptor's CompletionFunction are reached through veneers.
    if (!TrampolinePool::available()) {
        return {"class fabrication requires trampolines, which this build cannot make", RDSM_ERRORS_CLASS + 8};
    }
    // getSuperclassMetadata calls this access function; a null one is a fatalError there.
    if (super.descriptor) {
        auto *superDesc = reinterpret_cast<const RawClassDescriptor *>(super.descriptor);
        if (superDesc->base.accessFunctionPtr == 0)
            return {
                "superclass has no metadata access function, so the runtime cannot resolve it",
                RDSM_ERRORS_CLASS + 9
            };
    }
    // The runtime caches the first type found under a name, so a second type under that name would be unfindable.
    std::string mangled = mangledNestedTypeName(chain, name_, 'C');
    if (committedHere(mangled))
        return {alreadyFabricated, RDSM_ERRORS_CLASS + 42};
    if (typeNameAlreadyResolves(mangled))
        return {"a type with this module and name already exists in this process", RDSM_ERRORS_CLASS + 10};

    if (Status s = validateFields(fields_); !s.ok())
        return s;
    if (Status s = validateOverrides(overrides_); !s.ok())
        return s;
    if (Status s = validateObjCMethods(objcMethods_); !s.ok())
        return s;
    if (Status s = validateObjCProperties(objcProperties_); !s.ok())
        return s;
    for (const void *proto : objcProtocols_) {
        if (!proto)
            return {"an adopted Objective-C protocol must not be null", RDSM_ERRORS_CLASS + 27};
    }
    return validateObjCName(objcName_);
}

size_t ClassBuilder::emissionBound(
    const ParentChain& chain,
    const std::string& mangled,
    const std::string& objcName,
    const std::string& superclassTypeName,
    const std::vector<FieldSpec>& specs
) const {
    size_t bound = headroom::kBase + headroom::forString(name_) + headroom::forString(chain.module) +
        headroom::forString(objcName) + headroom::forString(superclassTypeName) + fieldDescriptorBound(mangled, specs) +
        overrides_.size() * headroom::kPerMember + objcProtocols_.size() * headroom::kPerMember;
    for (const Field& field : fields_)
        bound += headroom::kPerMember + headroom::forString(field.name) + headroom::forString(field.objcTypeEncoding);
    for (const ObjCMethod& method : objcMethods_)
        bound += headroom::kPerMember + headroom::forString(method.types);
    for (const ObjCProperty& property : objcProperties_)
        bound += headroom::kPerMember + headroom::forString(property.name) + headroom::forString(property.attributes);
    return bound;
}

Status ClassBuilder::emitObjCMembers(
    Allocator& allocator,
    ObjCClassRoT& classRO,
    ObjCClassRoT& metaRO,
    const void *destructionRecord
) const {
    classRO.ivars = emitIvarList(allocator, fields_);

    std::vector<ObjCMethodT> instanceMethods, classMethods;
    for (const ObjCMethod& m : objcMethods_) {
        ObjCMethodT entry{sel_registerName(m.selector.c_str()), allocator.emitCString(m.types), rawCodeAddress(m.imp)};
        (m.isClassMethod ? classMethods : instanceMethods).push_back(entry);
    }
    // objc_destructInstance also runs for a native object that had associated objects or weak references.
    if (destructionRecord && !fields_.empty()) {
        Status bound;
        const void *imp = allocator.trampolines().make(
            TrampolineKind::ReplaceSecondArgument,
            reinterpret_cast<const void *>(&rdsm_class_cxx_destruct),
            destructionRecord,
            bound
        );
        if (!imp)
            return relabeled(bound, "could not bind the .cxx_destruct trampoline", RDSM_ERRORS_CLASS + 33);
        // The encoding clang and swiftc emit for `.cxx_destruct`.
        instanceMethods.push_back(ObjCMethodT{sel_registerName(".cxx_destruct"), "v16@0:8", imp});
        classRO.flags |= static_cast<uint32_t>(ObjCClassFlags::HasCXXStructors | ObjCClassFlags::HasCXXDestructorOnly);
    }
    classRO.baseMethodList = emitObjCList(allocator, instanceMethods);
    metaRO.baseMethodList = emitObjCList(allocator, classMethods);

    classRO.baseProperties = emitObjCList(allocator, propertyEntries(allocator, objcProperties_, /*classSide*/ false));
    metaRO.baseProperties = emitObjCList(allocator, propertyEntries(allocator, objcProperties_, /*classSide*/ true));

    // Both rodatas share the protocol list, as in compiled classes.
    classRO.baseProtocols = emitProtocolList(allocator, objcProtocols_);
    metaRO.baseProtocols = classRO.baseProtocols;
    return {};
}

const void *ClassBuilder::commit(Allocator& allocator, Status *out) {
    if (Status s = validate(); !s.ok())
        return failed(s, out);

    ParentChain chain;
    if (Status s = resolveParentChain(parentContext_, module_, chain); !s.ok())
        return failed(s, out);

    // One lock covers the build from the cache check to registration.
    std::string mangledName = mangledNestedTypeName(chain, name_, 'C');
    std::lock_guard<std::mutex> lock(classCacheMutex());
    auto& cache = classCache();
    if (cache.count(mangledName) != 0) {
        Status lost{alreadyFabricated, RDSM_ERRORS_CLASS + 43};
        return failed(lost, out);
    }

    SuperclassShape super = resolveSuperclass(superclassMetadata_);
    const void *superclassObject = super.metadata;
    const ClassDescriptor *superDescriptor = super.descriptor;

    // On arm64e a class object's isa is signed, so object_getClass reads it.
    const void *superMetaclass = object_getClass(reinterpret_cast<id>(const_cast<void *>(superclassObject)));
    const void *rootMetaclass = object_getClass(reinterpret_cast<id>(const_cast<void *>(superMetaclass)));

    const std::string objcName = objcName_.empty() ? objcNestedClassName(chain, name_) : objcName_;
    // A pure Objective-C superclass is named `So…C`, which demangles to its ObjCClassWrapper.
    const std::string superclassObjCTypeName = super.isPureObjC
        ? mangledTypeName("__C", class_getName(reinterpret_cast<Class>(const_cast<void *>(superclassObject))), 'C')
        : std::string();
    std::vector<FieldSpec> specs;
    specs.reserve(fields_.size());
    for (const Field& field : fields_)
        specs.push_back(FieldSpec{field.name, field.typeMetadata, /*isVar*/ true});

    Status room;
    Allocator::Reservation reservation(
        allocator,
        emissionBound(chain, mangledName, objcName, superclassObjCTypeName, specs),
        room
    );
    if (!reservation)
        return failed(room, out);

    const void *moduleDescriptor =
        chain.parentTypeDescriptor ? nullptr : fabricatedModuleDescriptor(allocator, chain.module);
    const void **parentCell =
        chain.parentTypeDescriptor ? allocator.emitDescriptorCell(chain.parentTypeDescriptor) : nullptr;
    const char *nameCStr = allocator.emitCString(name_);

    auto *classRO = allocator.emit<ObjCClassRoT>();
    // As compiled; with null layout bitmaps, the Objective-C ivar APIs treat every ivar as unretained.
    classRO->flags = static_cast<uint32_t>(ObjCClassFlags::CompiledByARC);
    classRO->instanceStart = static_cast<uint32_t>(super.instanceSize);
    classRO->instanceSize = static_cast<uint32_t>(super.instanceSize);
    classRO->reserved = 0;
    classRO->ivarLayout = nullptr;
    classRO->name = allocator.emitCString(objcName);
    classRO->baseMethodList = nullptr;
    classRO->baseProtocols = nullptr;
    classRO->ivars = nullptr;
    classRO->weakIvarLayout = nullptr;
    classRO->baseProperties = nullptr;

    auto *metaRO = allocator.emit<ObjCClassRoT>();
    *metaRO = *classRO;
    metaRO->flags = static_cast<uint32_t>(ObjCClassFlags::Meta | ObjCClassFlags::CompiledByARC);
    metaRO->instanceStart = sizeof(RawObjCClass);
    metaRO->instanceSize = sizeof(RawObjCClass);

    auto *metaclass = allocator.emit<RawObjCClass>();
    metaclass->isa = rootMetaclass;
    metaclass->superclass = superMetaclass;
    metaclass->cache1 = const_cast<void *>(emptyObjCCache());
    metaclass->cache2 = nullptr;
    metaclass->data = metaRO; // no is-Swift tag on metaclasses

    // A cell reaches a superclass outside the allocator's region. A pure Objective-C superclass is an
    // IndirectObjCClass reference, as the compiler emits under library evolution.
    const TypeReferenceKind superclassReferenceKind =
        super.isPureObjC ? TypeReferenceKind::IndirectObjCClass : TypeReferenceKind::IndirectTypeDescriptor;
    const void **superclassCell =
        super.isPureObjC ? allocator.emitCell(superclassObject) : allocator.emitDescriptorCell(superDescriptor);

    auto *boundsCell = allocator.emit<TargetStoredClassMetadataBounds<InProcess>>();
    auto *initCacheCell = allocator.emit<TargetSingletonMetadataCache<InProcess>>();

    auto *pattern = allocator.emit<RawResilientClassMetadataPattern>();
    pattern->relocationFunction = 0;

    // Without storage, the class inherits its superclass's destroy word, which is then the compiled ancestor's.
    const void *superDestroyWord = super.isPureObjC
        ? reinterpret_cast<const void *>(&rdsm_class_objc_root_destroy_trap)
        : reinterpret_cast<const void *>(
              asFullMetadata(reinterpret_cast<const ClassMetadata *>(superclassObject))->destroy
          );
    const FabricatedClassRecord *superRecord = superDescriptor ? fabricatedClassRecord(superDescriptor) : nullptr;
    const void *chainedDestroyer = superRecord ? superRecord->chainedDestroyer : superDestroyWord;
    const bool segmentHasStorage = !fields_.empty() || (superRecord && !superRecord->fields.empty());
    std::vector<DestroyableField> inheritedFields = superRecord ? superRecord->fields : std::vector<DestroyableField>{};
    const void *destroySource =
        segmentHasStorage ? reinterpret_cast<const void *>(&rdsm_class_shared_destroy) : superDestroyWord;
    Status destroyerLinked =
        linkCode(allocator, &pattern->destroy, destroySource, "could not reach the destroyer", RDSM_ERRORS_CLASS + 30);
    if (!destroyerLinked.ok())
        return failed(destroyerLinked, out);
    pattern->ivarDestroyer = 0;
    pattern->flags = (super.usesSwiftRefcounting ? static_cast<uint32_t>(ClassFlags::UsesSwiftRefcounting) : 0u) |
        (!objcName_.empty() ? static_cast<uint32_t>(ClassFlags::HasCustomObjCName) : 0u);
    pattern->data = Allocator::relativeDirect(&pattern->data, classRO);
    pattern->metaclass = Allocator::relativeDirect(&pattern->metaclass, metaclass);

    // The override table must directly follow the descriptor, so both share one allocation.
    size_t numOverrides = overrides_.size();
    size_t descBytes = sizeof(RawClassDescriptor);
    if (numOverrides > 0) {
        descBytes += sizeof(RawOverrideTableHeader) + numOverrides * sizeof(RawMethodOverrideDescriptor);
    }
    auto *descRaw = static_cast<unsigned char *>(allocator.allocate(descBytes, alignof(RawClassDescriptor)));
    auto *desc = reinterpret_cast<RawClassDescriptor *>(descRaw);
    auto *overrideHeader =
        numOverrides > 0 ? reinterpret_cast<RawOverrideTableHeader *>(descRaw + sizeof(RawClassDescriptor)) : nullptr;
    auto *overrideEntries = numOverrides > 0 ? reinterpret_cast<RawMethodOverrideDescriptor *>(
                                                   descRaw + sizeof(RawClassDescriptor) + sizeof(RawOverrideTableHeader)
                                               )
                                             : nullptr;

    TypeContextDescriptorFlags typeFlags;
    typeFlags.setMetadataInitialization(TypeContextDescriptorFlags::SingletonMetadataInitialization);
    typeFlags.class_setHasResilientSuperclass(true);
    typeFlags.class_setResilientSuperclassReferenceKind(superclassReferenceKind);
    // A fabricated class introduces no methods, so it has no vtable. A fabricated actor is never a default actor.
    if (actor_)
        typeFlags.class_setIsActor(true);
    if (numOverrides > 0)
        typeFlags.class_setHasOverrideTable(true);

    ContextDescriptorFlags ctxFlags(
        ContextDescriptorKind::Class,
        /*isGeneric*/ false,
        /*isUnique*/ true,
        /*hasInvertibleProtocols*/ false,
        typeFlags.getOpaqueValue()
    );
    desc->base.flags = ctxFlags.getIntValue();
    desc->base.parent = parentCell ? Allocator::relativeIndirectable(&desc->base.parent, parentCell)
                                   : Allocator::relativeDirect(&desc->base.parent, moduleDescriptor);
    desc->base.name = Allocator::relativeDirect(&desc->base.name, nameCStr);
    desc->base.accessFunctionPtr = 0;
    // Mirror and the runtime's key-path builders read added storage from here; layout does not.
    if (fields_.empty()) {
        desc->base.fields = 0;
    } else {
        const void *fieldDescriptor = emitFieldDescriptor(allocator, mangledName, FieldDescriptorKind::Class, specs);
        desc->base.fields = Allocator::relativeDirect(&desc->base.fields, fieldDescriptor);
    }
    const char *superclassTypeName = super.isPureObjC ? allocator.emitCString(superclassObjCTypeName)
                                                      : emitSuperclassMangledName(allocator, superclassCell);
    desc->base.superclassType = Allocator::relativeDirect(&desc->base.superclassType, superclassTypeName);
    desc->base.resilientMetadataBounds = Allocator::relativeDirect(&desc->base.resilientMetadataBounds, boundsCell);
    desc->base.extraClassFlags = ExtraClassDescriptorFlags().getOpaqueValue();
    // Relative to the immediate members under a resilient superclass, so 0 is not "absent" (Metadata.h:1096-1104).
    desc->base.numImmediateMembers = static_cast<uint32_t>(fields_.size());
    desc->base.numFields = static_cast<uint32_t>(fields_.size());
    desc->base.fieldOffsetVectorOffset = 0;

    // Always a direct offset; the reference kind in the flags says how to dereference it.
    desc->resilientSuperclass = Allocator::relativeDirect(&desc->resilientSuperclass, superclassCell);

    desc->singleton.initializationCache =
        Allocator::relativeDirect(&desc->singleton.initializationCache, initCacheCell);
    desc->singleton.resilientPattern = Allocator::relativeDirect(&desc->singleton.resilientPattern, pattern);
    Status completionLinked = linkCode(
        allocator,
        &desc->singleton.completionFunction,
        reinterpret_cast<const void *>(&rdsm_class_shared_completion),
        "could not reach the completion function",
        RDSM_ERRORS_CLASS + 31
    );
    if (!completionLinked.ok())
        return failed(completionLinked, out);

    // The trampoline comes from this allocator's pool, so AccessFunctionPtr reaches it without a veneer.
    Status bound;
    const void *accessor =
        allocator.trampolines()
            .make(TrampolineKind::ReplaceSelf, reinterpret_cast<const void *>(&rdsm_class_shared_access), desc, bound);
    if (!accessor)
        return failed(relabeled(bound, "could not bind the metadata access function", RDSM_ERRORS_CLASS + 32), out);
    desc->base.accessFunctionPtr = Allocator::relativeDirect(&desc->base.accessFunctionPtr, accessor);

    // The record exists now so the `.cxx_destruct` trampoline can bind it; its offsets come after layout.
    FabricatedClassRecord *record = segmentHasStorage ? insertFabricatedClassRecord(desc) : nullptr;
    if (Status s = emitObjCMembers(allocator, *classRO, *metaRO, super.usesSwiftRefcounting ? nullptr : record);
        !s.ok())
        return failed(s, out);

    if (overrideHeader) {
        if (Status s = emitOverrideTable(allocator, overrideHeader, overrideEntries, overrides_); !s.ok())
            return failed(s, out);
    }

    // The vendored accessors must agree with the offsets computed here.
    [[maybe_unused]] auto *cd = reinterpret_cast<const ClassDescriptor *>(desc);
    assert(
        reinterpret_cast<const char *>(&cd->getResilientSuperclass()) ==
        reinterpret_cast<const char *>(desc) + offsetof(RawClassDescriptor, resilientSuperclass)
    );
    assert(
        reinterpret_cast<const char *>(&cd->getSingletonMetadataInitialization()) ==
        reinterpret_cast<const char *>(desc) + offsetof(RawClassDescriptor, singleton)
    );
    assert(
        !overrideHeader ||
        reinterpret_cast<const char *>(cd->getOverrideTable()) == reinterpret_cast<const char *>(overrideHeader)
    );
    assert(
        !overrideHeader ||
        reinterpret_cast<const char *>(cd->getMethodOverrideDescriptors().data()) ==
            reinterpret_cast<const char *>(overrideEntries)
    );
    assert(!overrideHeader || cd->getMethodOverrideDescriptors().size() == numOverrides);

    // Registered first: swift_getSingletonMetadata below runs the completion function, which reads them.
    if (!fields_.empty()) {
        std::vector<const TypeLayout *> layouts;
        layouts.reserve(fields_.size());
        for (const Field& field : fields_) {
            layouts.push_back(reinterpret_cast<const Metadata *>(field.typeMetadata)->getTypeLayout());
        }
        registerFieldLayouts(desc, std::move(layouts));
    }

    // Only through the singleton path: calling the relocate or init steps directly realizes a second class.
    MetadataResponse response = swiftrt::swift_getSingletonMetadata(
        MetadataRequest(MetadataState::Complete, /*isNonBlocking*/ false),
        typeDescriptorArgument(desc)
    );

    if (record) {
        Status s = fillDestructionRecord(
            *record,
            chainedDestroyer,
            std::move(inheritedFields),
            response.Value,
            *classRO,
            fields_
        );
        if (!s.ok())
            return failed(s, out);
    }

    // Registered last: another thread can find the class by name as soon as this returns.
    registerTypeMetadataRecord(allocator, desc);

    cache.insert(mangledName);
    if (out)
        *out = {};
    return response.Value;
}

} // namespace rdsm

#endif  // defined(__LP64__)
