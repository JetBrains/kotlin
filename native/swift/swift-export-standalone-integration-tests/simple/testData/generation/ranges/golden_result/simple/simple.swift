@_implementationOnly import KotlinBridges_simple
import KotlinRuntime
import KotlinRuntimeSupport
import KotlinStdlib

public func accept(
    range: Swift.ClosedRange<Swift.Int32>
) -> Swift.ClosedRange<Swift.Int64> {
    return { let _ref = __root___accept__TypesOfArguments__Swift_ClosedRange_Swift_Int32___(kotlin_ranges_closedRange_create_int_simple(range.lowerBound, range.upperBound)); return kotlin_ranges_longRange_getStart_long_simple(_ref) ... kotlin_ranges_longRange_getEndInclusive_long_simple(_ref) }()
}
public func acceptClosed(
    range: Swift.ClosedRange<Swift.Int32>
) -> Swift.Range<Swift.Int32> {
    return { let _ref = __root___acceptClosed__TypesOfArguments__Swift_ClosedRange_Swift_Int32___(kotlin_ranges_closedRange_create_int_simple(range.lowerBound, range.upperBound)); return kotlin_ranges_openEndRange_getStart_int_simple(_ref) ..< kotlin_ranges_openEndRange_getEndExclusive_int_simple(_ref) }()
}
public func acceptStarProjected(
    range: any ExportedKotlinPackages.kotlin.ranges.ClosedRange
) -> Swift.Void {
    return { __root___acceptStarProjected__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_ranges_ClosedRange__(range.__externalRCRef()); return () }()
}
public func bar() -> Swift.ClosedRange<Swift.Int32> {
    return { let _ref = __root___bar(); return kotlin_ranges_closedRange_getStart_int_simple(_ref) ... kotlin_ranges_closedRange_getEndInclusive_int_simple(_ref) }()
}
public func baz() -> Swift.Range<Swift.Int64> {
    return { let _ref = __root___baz(); return kotlin_ranges_openEndRange_getStart_long_simple(_ref) ..< kotlin_ranges_openEndRange_getEndExclusive_long_simple(_ref) }()
}
public func foo() -> Swift.ClosedRange<Swift.Int32> {
    return { let _ref = __root___foo(); return kotlin_ranges_intRange_getStart_int_simple(_ref) ... kotlin_ranges_intRange_getEndInclusive_int_simple(_ref) }()
}
public func foo_opt() -> Swift.ClosedRange<Swift.Int32>? {
    return { switch __root___foo_opt() { case nil: .none; case let res?: { let _ref = res; return kotlin_ranges_intRange_getStart_int_simple(_ref) ... kotlin_ranges_intRange_getEndInclusive_int_simple(_ref) }(); } }()
}
public func returnStarProjected() -> any ExportedKotlinPackages.kotlin.ranges.OpenEndRange {
    return KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: __root___returnStarProjected(), conformsTo: ExportedKotlinPackages.kotlin.ranges.OpenEndRange.Type.self) as! any ExportedKotlinPackages.kotlin.ranges.OpenEndRange
}
public func unsupported() -> any ExportedKotlinPackages.kotlin.ranges.ClosedRange {
    return KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: __root___unsupported(), conformsTo: ExportedKotlinPackages.kotlin.ranges.ClosedRange.Type.self) as! any ExportedKotlinPackages.kotlin.ranges.ClosedRange
}
