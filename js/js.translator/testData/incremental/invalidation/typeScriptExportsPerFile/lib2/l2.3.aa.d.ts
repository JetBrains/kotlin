import { Lib1Class } from "../lib1/l1.export.mjs";

type Nullable<T> = T | null | undefined
declare function KtSingleton<T>(): T & (abstract new() => any);
export declare class MyClass {
    constructor(stepId: number);
    useLib1(value: Lib1Class): Lib1Class;
    qux(): number;
    get stepId(): number;
}
export declare namespace MyClass {
    /** @deprecated $metadata$ is used for internal purposes, please don't use it in your code, because it can be removed at any moment */
    namespace $metadata$ {
        const constructor: abstract new () => MyClass;
    }
}
