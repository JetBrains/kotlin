// An actor is a class with one descriptor bit; it behaves as an actor through its base's Actor conformance.

#ifndef RDSM_CORE_ACTORBUILDER_H
#define RDSM_CORE_ACTORBUILDER_H

#include "Fabricating/Allocator.h"
#include "Fabricating/ClassBuilder.h"

#include <string_view>

namespace rdsm {

/// Fabricates a non-generic subclass of a custom-executor actor.
class ActorBuilder {
  public:
    /// A default actor is rejected as a base: hops would reach runtime-owned storage that nothing initializes.
    ActorBuilder(std::string_view name, std::string_view module, const void *baseActorMetadata);

    void setParentContext(const void *parentTypeMetadata);

    uint32_t addStored(
        std::string_view fieldName,
        const void *fieldTypeMetadata,
        std::string_view objcTypeEncoding = {}
    );

    void addOverride(const void *definingClassDescriptor, const void *methodDescriptor, const void *impl);

    Status validate() const;

    const void *commit(Allocator& allocator, Status *out);

  private:
    ClassBuilder inner_;
    const void *baseActorMetadata_;
};

} // namespace rdsm

#endif // RDSM_CORE_ACTORBUILDER_H
