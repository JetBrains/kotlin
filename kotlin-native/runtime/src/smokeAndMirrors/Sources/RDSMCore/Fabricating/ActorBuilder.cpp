// ClassBuilder does the fabrication; this adds the check that the base is a custom-executor actor.

#if defined(__LP64__)

#include "Fabricating/ActorBuilder.h"
#include "rdsm/internal.h"

#include "Reflecting/AbiReaders.h"

#include "Util/VendoredABI.h"

using namespace swift;

namespace rdsm {

ActorBuilder::ActorBuilder(std::string_view name, std::string_view module, const void *baseActorMetadata)
    : inner_(name, module, baseActorMetadata), baseActorMetadata_(baseActorMetadata) {}

void ActorBuilder::setParentContext(const void *parentTypeMetadata) {
    inner_.setParentContext(parentTypeMetadata);
}

uint32_t ActorBuilder::addStored(
    std::string_view fieldName,
    const void *fieldTypeMetadata,
    std::string_view objcTypeEncoding
) {
    return inner_.addStored(fieldName, fieldTypeMetadata, objcTypeEncoding);
}

void ActorBuilder::addOverride(const void *definingClassDescriptor, const void *methodDescriptor, const void *impl) {
    inner_.addOverride(definingClassDescriptor, methodDescriptor, impl);
}

Status ActorBuilder::validate() const {
    // ClassBuilder's checks first, since its messages diagnose a bad superclass better.
    if (Status inner = inner_.validate(); !inner.ok())
        return inner;
    // An ObjCClassWrapper arrives unwrapped, as in ClassBuilder.
    const void *base = baseActorMetadata_;
    if (const void *wrapped = abi::objcClassWrapperClass(base))
        base = wrapped;
    const ClassDescriptor *descriptor = abi::classDescriptor(base);
    if (!descriptor || !descriptor->isActor()) {
        return {"the base of a fabricated actor is not an actor class", RDSM_ERRORS_ACTOR + 1};
    }
    if (descriptor->isDefaultActor()) {
        return {
            "the base of a fabricated actor is a default actor; only a custom-executor actor can be a base",
            RDSM_ERRORS_ACTOR + 2
        };
    }
    return {};
}

const void *ActorBuilder::commit(Allocator& allocator, Status *out) {
    if (Status gate = validate(); !gate.ok()) {
        if (out)
            *out = gate;
        return nullptr;
    }
    inner_.actor_ = true;
    return inner_.commit(allocator, out);
}

} // namespace rdsm

#endif  // defined(__LP64__)
