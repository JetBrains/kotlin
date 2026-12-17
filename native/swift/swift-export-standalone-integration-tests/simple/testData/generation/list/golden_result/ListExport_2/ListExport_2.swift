@_exported import ExportedKotlinPackages
@_implementationOnly import KotlinBridges_KotlinStdlib
@_implementationOnly import KotlinBridges_ListExport_2
import KotlinRuntime
import KotlinRuntimeSupport
import KotlinStdlib

@_documentation(visibility: internal)
extension ExportedKotlinPackages.list2.MyList where Self : ExportedKotlinPackages.list2.__MyList {
    public var size: Swift.Int32 {
        get {
            return kotlin_collections_List_size_get(self.__externalRCRef())
        }
    }
    public func containsAll(
        elements: any ExportedKotlinPackages.kotlin.collections.Collection
    ) -> Swift.Bool {
        return kotlin_collections_List_containsAll__TypesOfArguments__anyU20ExportedKotlinPackages_kotlin_collections_Collection__(self.__externalRCRef(), elements.__externalRCRef())
    }
    public func indexOf(
        element: (any KotlinRuntimeSupport._KotlinBridgeable)?
    ) -> Swift.Int32 {
        return kotlin_collections_List_indexOf__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(self.__externalRCRef(), element.map { it in it.__externalRCRef() } ?? nil)
    }
    public func isEmpty() -> Swift.Bool {
        return kotlin_collections_List_isEmpty(self.__externalRCRef())
    }
    public func lastIndexOf(
        element: (any KotlinRuntimeSupport._KotlinBridgeable)?
    ) -> Swift.Int32 {
        return kotlin_collections_List_lastIndexOf__TypesOfArguments__Swift_Optional_anyU20KotlinRuntimeSupport__KotlinBridgeable___(self.__externalRCRef(), element.map { it in it.__externalRCRef() } ?? nil)
    }
    public func listIterator() -> any ExportedKotlinPackages.kotlin.collections.ListIterator {
        return KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: kotlin_collections_List_listIterator(self.__externalRCRef()), conformsTo: ExportedKotlinPackages.kotlin.collections.ListIterator.Type.self) as! any ExportedKotlinPackages.kotlin.collections.ListIterator
    }
    public func listIterator(
        index: Swift.Int32
    ) -> any ExportedKotlinPackages.kotlin.collections.ListIterator {
        return KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: kotlin_collections_List_listIterator__TypesOfArguments__Swift_Int32__(self.__externalRCRef(), index), conformsTo: ExportedKotlinPackages.kotlin.collections.ListIterator.Type.self) as! any ExportedKotlinPackages.kotlin.collections.ListIterator
    }
    public func subList(
        fromIndex: Swift.Int32,
        toIndex: Swift.Int32
    ) -> [(any KotlinRuntimeSupport._KotlinBridgeable)?] {
        return kotlin_collections_List_subList__TypesOfArguments__Swift_Int32_Swift_Int32__(self.__externalRCRef(), fromIndex, toIndex) as! Swift.Array<Swift.Optional<any KotlinRuntimeSupport._KotlinBridgeable>>
    }
}
extension ExportedKotlinPackages.list2.MyList {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistential: ExportedKotlinPackages.list2.MyList, ExportedKotlinPackages.list2.__MyList where Wrapped : ExportedKotlinPackages.list2._MyList {
}
@_documentation(visibility: internal)
extension KotlinRuntimeSupport._KotlinExistentialPenBox: ExportedKotlinPackages.list2._MyList {
}
extension ExportedKotlinPackages.list2 {
    public protocol MyList: KotlinRuntime.KotlinBase, ExportedKotlinPackages.kotlin.collections.List, ExportedKotlinPackages.list2._MyList {
    }
    @objc(_ExportedKotlinPackages_list2_MyList)
    public protocol _MyList: ExportedKotlinPackages.kotlin.collections._List {
    }
    public protocol __MyList: KotlinRuntimeSupport._KotlinBridgeable, ExportedKotlinPackages.kotlin.collections.__List {
    }
    public static func testListOptAny(
        l: any ExportedKotlinPackages.list2.MyList
    ) -> any ExportedKotlinPackages.list2.MyList {
        return KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: list2_testListOptAny__TypesOfArguments__anyU20ExportedKotlinPackages_list2_MyList__(l.__externalRCRef()), conformsTo: ExportedKotlinPackages.list2.MyList.Type.self) as! any ExportedKotlinPackages.list2.MyList
    }
    public static func testStarList(
        l: any ExportedKotlinPackages.list2.MyList
    ) -> any ExportedKotlinPackages.list2.MyList {
        return KotlinRuntime.KotlinBase.__createProtocolWrapper(externalRCRef: list2_testStarList__TypesOfArguments__anyU20ExportedKotlinPackages_list2_MyList__(l.__externalRCRef()), conformsTo: ExportedKotlinPackages.list2.MyList.Type.self) as! any ExportedKotlinPackages.list2.MyList
    }
}
