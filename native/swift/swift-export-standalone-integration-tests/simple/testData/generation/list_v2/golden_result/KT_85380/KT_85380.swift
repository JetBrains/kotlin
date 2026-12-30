@_implementationOnly import KotlinBridges_KT_85380
import KotlinRuntime
import KotlinRuntimeSupport
import KotlinStdlib

public func badHiddenList() -> any ExportedKotlinPackages.kotlin.collections.List {
    return KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: __root___badHiddenList(), conformsTo: ExportedKotlinPackages.kotlin.collections.List.Type.self) as! any ExportedKotlinPackages.kotlin.collections.List
}
public func badKClassList() -> any ExportedKotlinPackages.kotlin.collections.List {
    return KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: __root___badKClassList(), conformsTo: ExportedKotlinPackages.kotlin.collections.List.Type.self) as! any ExportedKotlinPackages.kotlin.collections.List
}
@available(*, unavailable, message: "Declaration uses unsupported types")
public func takeBadHiddenList(
    l: Swift.Never
) -> Swift.Void {
    fatalError()
}
