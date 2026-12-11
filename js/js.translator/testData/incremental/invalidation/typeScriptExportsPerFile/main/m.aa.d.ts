import { Lib1Class } from "../lib1/l1.export.mjs";
import { MyClass } from "../lib2/l2.export.mjs";

type Nullable<T> = T | null | undefined
declare function KtSingleton<T>(): T & (abstract new() => any);
export declare function useClasses(lib1: Lib1Class, lib2: MyClass): Lib1Class;
export declare function box(stepId: number, isWasm: boolean): string;
