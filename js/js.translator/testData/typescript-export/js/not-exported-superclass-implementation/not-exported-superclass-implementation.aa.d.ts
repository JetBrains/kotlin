declare namespace JS_TESTS {
    type Nullable<T> = T | null | undefined
    function KtSingleton<T>(): T & (abstract new() => any);
    namespace foo.suspendCase {
        abstract class Base {
            constructor();
            abstract value(x?: number): Promise<string>;
        }
        namespace Base {
            /** @deprecated $metadata$ is used for internal purposes, please don't use it in your code, because it can be removed at any moment */
            namespace $metadata$ {
                const constructor: abstract new () => Base;
            }
        }
        abstract class Middle extends foo.suspendCase.Base.$metadata$.constructor {
            constructor();
            abstract value(x?: number): Promise<string>;
        }
        namespace Middle {
            /** @deprecated $metadata$ is used for internal purposes, please don't use it in your code, because it can be removed at any moment */
            namespace $metadata$ {
                const constructor: abstract new () => Middle;
            }
        }
        class InheritedLeaf extends /* foo.suspendCase.HiddenImplementation */ foo.suspendCase.Middle.$metadata$.constructor {
            constructor();
            value(x?: number): Promise<string>;
        }
        namespace InheritedLeaf {
            /** @deprecated $metadata$ is used for internal purposes, please don't use it in your code, because it can be removed at any moment */
            namespace $metadata$ {
                const constructor: abstract new () => InheritedLeaf;
            }
        }
    }
    namespace foo.plainCase {
        abstract class Base {
            constructor();
            abstract value(): string;
        }
        namespace Base {
            /** @deprecated $metadata$ is used for internal purposes, please don't use it in your code, because it can be removed at any moment */
            namespace $metadata$ {
                const constructor: abstract new () => Base;
            }
        }
        class InheritedLeaf extends /* foo.plainCase.HiddenImplementation */ foo.plainCase.Base.$metadata$.constructor {
            constructor();
            value(): string;
        }
        namespace InheritedLeaf {
            /** @deprecated $metadata$ is used for internal purposes, please don't use it in your code, because it can be removed at any moment */
            namespace $metadata$ {
                const constructor: abstract new () => InheritedLeaf;
            }
        }
    }
}


