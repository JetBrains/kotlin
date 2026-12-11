#ifndef RDSM_CORE_CLASSBUILDER_H
#define RDSM_CORE_CLASSBUILDER_H

#include "Fabricating/Allocator.h"
#include "Fabricating/FabricatedModule.h"

#include <string>
#include <vector>
#include <string_view>

namespace rdsm {

struct FieldSpec;
struct ObjCClassRoT;

/// Fabricates a non-generic subclass of an existing class.
class ClassBuilder {
  public:
    struct MethodOverride {
        const void *definingClassDescriptor;
        const void *methodDescriptor;
        const void *impl;
    };

    struct Field {
        std::string name;
        const void *typeMetadata;
        std::string objcTypeEncoding;
    };

    struct ObjCMethod {
        std::string selector;
        const void *imp;
        std::string types;
        bool isClassMethod;
    };

    struct ObjCProperty {
        std::string name;
        std::string attributes;
        bool isClassProperty;
    };

    ClassBuilder(std::string_view name, std::string_view module, const void *superclassMetadata);

    void setParentContext(const void *parentTypeMetadata);

    /// `definingClassDescriptor` is the class that introduced the method, which need not be the superclass.
    void addOverride(const void *definingClassDescriptor, const void *methodDescriptor, const void *impl);

    uint32_t addStored(
        std::string_view fieldName,
        const void *fieldTypeMetadata,
        std::string_view objcTypeEncoding = {}
    );

    void addObjCMethod(
        std::string_view selectorName,
        const void *imp,
        std::string_view typeEncoding,
        bool isClassMethod
    );

    void addObjCProperty(std::string_view name, std::string_view attributes, bool isClassProperty);

    void addObjCProtocol(const void *protocol);

    void setObjCName(std::string_view objcName);

    Status validate() const;

    /// Fails when a class with this module and name was committed before, by any builder.
    const void *commit(Allocator& allocator, Status *out);

  private:
    friend class ActorBuilder;

    size_t emissionBound(
        const ParentChain& chain,
        const std::string& mangled,
        const std::string& objcName,
        const std::string& superclassTypeName,
        const std::vector<FieldSpec>& specs
    ) const;
    Status emitObjCMembers(
        Allocator& allocator,
        ObjCClassRoT& classRO,
        ObjCClassRoT& metaRO,
        const void *destructionRecord
    ) const;

    std::string name_;
    std::string module_;
    const void *parentContext_ = nullptr;
    const void *superclassMetadata_;
    std::vector<MethodOverride> overrides_;
    std::vector<Field> fields_;
    std::vector<ObjCMethod> objcMethods_;
    std::vector<ObjCProperty> objcProperties_;
    std::vector<const void *> objcProtocols_;
    std::string objcName_; // empty: the mangled default

    // Set only by ActorBuilder; a plain class never claims to be an actor.
    bool actor_ = false;
};

} // namespace rdsm

#endif // RDSM_CORE_CLASSBUILDER_H
