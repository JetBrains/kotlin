import Test = JS_TESTS.foo.Test;
import TestChild = JS_TESTS.foo.TestChild;
import sum = JS_TESTS.foo.sum;
import varargInt = JS_TESTS.foo.varargInt;
import varargNullableInt = JS_TESTS.foo.varargNullableInt;
import varargWithOtherParameters = JS_TESTS.foo.varargWithOtherParameters;
import varargWithComplexType = JS_TESTS.foo.varargWithComplexType;
import sumNullable = JS_TESTS.foo.sumNullable;
import defaultParameters = JS_TESTS.foo.defaultParameters;
import generic1 = JS_TESTS.foo.generic1;
import generic2 = JS_TESTS.foo.generic2;
import generic3 = JS_TESTS.foo.generic3;
import genericWithConstraint = JS_TESTS.foo.genericWithConstraint;
import genericWithMultipleConstraints = JS_TESTS.foo.genericWithMultipleConstraints;
import genericWithTypeParameterConstraints = JS_TESTS.foo.genericWithTypeParameterConstraints;
import acceptTest = JS_TESTS.foo.acceptTest;
import generateOneMoreChildOfTest = JS_TESTS.foo.generateOneMoreChildOfTest;
import ExportedChild = JS_TESTS.foo.ExportedChild;
import acceptExportedChild = JS_TESTS.foo.acceptExportedChild;
import inlineFun = JS_TESTS.foo.inlineFun;
import inlineChain = JS_TESTS.foo.inlineChain;
import suspendExtensionFun = JS_TESTS.foo.suspendExtensionFun;
import suspendFunWithContext = JS_TESTS.foo.suspendFunWithContext;
import WithSuspendExtensionFunAndContext = JS_TESTS.foo.WithSuspendExtensionFunAndContext;
import acceptHolderOfSum = JS_TESTS.foo.acceptHolderOfSum;
import acceptHolderOfParentSuspendFun1 = JS_TESTS.foo.acceptHolderOfParentSuspendFun1;
import KotlinImplWithSuspend = JS_TESTS.foo.KotlinImplWithSuspend;
import KotlinImplWithSuspendAndDefaultArg = JS_TESTS.foo.KotlinImplWithSuspendAndDefaultArg;
import AbstractWithSuspend = JS_TESTS.foo.AbstractWithSuspend;
import AbstractWithSuspendAndDefaultArgument = JS_TESTS.foo.AbstractWithSuspendAndDefaultArgument;
import acceptAbstractWithSuspend = JS_TESTS.foo.acceptAbstractWithSuspend;
import acceptAbstractWithSuspendAndDefaultArgument = JS_TESTS.foo.acceptAbstractWithSuspendAndDefaultArgument;
import SomeExternalInterface = JS_TESTS.foo.SomeExternalInterface;

function assert(condition: boolean) {
    if (!condition) {
        throw new Error("Assertion failed");
    }
}

async function box(): Promise<string> {
    assert(await sum(1, 2) === 3);
    assert(await varargInt(new Int32Array([1, 2, 3])) === 3);
    assert(await varargNullableInt([1, null, 3]) === 3);
    assert(await varargWithOtherParameters("start", ["a", "b"], "end") === 10);
    assert(await varargWithComplexType([(x: Array<Int32Array>) => x]) === 1);
    assert(await sumNullable(null, 5) === 5);
    assert(await defaultParameters("test") === "test10OK");
    assert(await defaultParameters("test", 20) === "test20OK");
    assert(await defaultParameters("test", 20, "custom") === "test20custom");
    assert(await generic1("string") === "string");
    assert(await generic2<string>(null));
    assert(await generic3<number, string, boolean, (p0: number) => number, any>(42, "42", true, x => x) == null);
    assert(await genericWithConstraint("constrained") === "constrained");
    class CustomError extends Error implements SomeExternalInterface {}
    const customError = new CustomError("constrained");
    assert(await genericWithMultipleConstraints(customError) === customError);
    assert(await genericWithTypeParameterConstraints(customError) === customError);

    const test = new Test();
    await acceptTest(test);
    await acceptHolderOfSum(test);

    assert(await test.sum(1, 2) === 3);
    assert(await test.varargInt(new Int32Array([1, 2, 3])) === 3);
    assert(await test.varargNullableInt([1, null, 3]) === 3);
    assert(await test.varargWithOtherParameters("start", ["a", "b"], "end") === 10);
    assert(await test.varargWithComplexType([(x: Array<Int32Array>) => x]) === 1);
    assert(await test.sumNullable(null, 5) === 5);
    assert(await test.defaultParameters("test") === "test10OK");
    assert(await test.generic1("string") === "string");
    assert(await test.generic2<string>(null));
    assert(await test.genericWithConstraint("constrained") === "constrained");
    assert(await test.generic3<number, string, boolean, (p0: number) => number, any>(42, "42", true, x => x) == null);
    assert(await test.genericWithConstraint("constrained") === "constrained");


    assert(await inlineFun(42, x => x) == 42);
    assert(await inlineChain(42) == 42);
    assert(await suspendExtensionFun(42) == 42);
    assert(await suspendFunWithContext(42) == 42);
    const withSuspendExtensionFunAndContext = new WithSuspendExtensionFunAndContext();
    assert(await withSuspendExtensionFunAndContext.suspendFun(4, 2) == 6);

    const testChild = new TestChild();
    await acceptTest(testChild);
    await acceptHolderOfSum(testChild);

    assert(await testChild.varargInt(new Int32Array([1, 2, 3])) === 5);
    assert(await testChild.sumNullable(null, null) === 2);
    const testChildResult = await testChild.generic3<number, string, boolean, number, string>(1, "test", true, 1.0);
    assert(testChildResult === "OK");

    const anotherTestChild = generateOneMoreChildOfTest()
    await acceptTest(anotherTestChild);
    await acceptHolderOfSum(anotherTestChild);

    assert(await anotherTestChild.sum(1, 2) === 42);
    assert(await anotherTestChild.varargNullableInt([1, null, 3]) === 43);
    assert(await anotherTestChild.sumNullable(null, null) === 44);
    const anotherTestChildResult = await anotherTestChild.generic3<number, string, boolean, number, string>(1, "test", true, 1.0);
    assert(anotherTestChildResult === "45");

    class TypeScriptTest extends Test {
        override async varargInt(x: Int32Array): Promise<number> {
           return x.length + 2
        }

        override async defaultParameters(a: string, x: number = "O".charCodeAt(0), y: string = "K"): Promise<string> {
            return String.fromCharCode(x) + y;
        }

        override async generic2<T>(x: T | null | undefined): Promise<boolean> {
            return false
        }

        // override method that originally is defined inside Kotlin interface
        override async sum(x: number, y: number): Promise<number> {
            return await super.sum(x, y) + 50
        }
    }

    const typeScriptTest = new TypeScriptTest();
    assert(await typeScriptTest.varargInt(new Int32Array([1, 2, 3])) === 5);
    assert(await typeScriptTest.defaultParameters("test") === "OK");
    assert(!(await typeScriptTest.generic2<string>(null)));

    await acceptTest(typeScriptTest)
    await acceptHolderOfSum(typeScriptTest);

    const exportedChild = new ExportedChild()
    await acceptExportedChild(exportedChild)
    await acceptHolderOfParentSuspendFun1(exportedChild)

    assert(await exportedChild.parentSuspendFun1() === "NotExportedParent 1");
    assert(await exportedChild.parentSuspendFun1("Test") === "NotExportedParent Test");
    assert(await exportedChild.childSuspendFun() === "ExportedChild");
    assert(await exportedChild.withDefaultImpl() == "OK");
    class TypeScriptExportedChild extends ExportedChild {
        override async childSuspendFun(): Promise<string> {
            return "TypeScriptChild"
        }
        override async parentSuspendFun1(value: string = ""): Promise<string> {
            return value + "TypeScriptSuspendFun1"
        }
    }

    const typeScriptChild = new TypeScriptExportedChild()
    await acceptExportedChild(typeScriptChild)
    await acceptHolderOfParentSuspendFun1(typeScriptChild)

    assert(await typeScriptChild.parentSuspendFun1() === "TypeScriptSuspendFun1");
    assert(await typeScriptChild.parentSuspendFun1("Test") === "TestTypeScriptSuspendFun1");
    assert(await typeScriptChild.childSuspendFun() === "TypeScriptChild");

    assert(await new KotlinImplWithSuspend().value() === "KotlinImplWithSuspend");
    assert(await acceptAbstractWithSuspend(new KotlinImplWithSuspend()) === "KotlinImplWithSuspend");
    assert(await new KotlinImplWithSuspendAndDefaultArg().value("") === "KotlinImplWithSuspendAndDefaultArg");
    assert(await new KotlinImplWithSuspendAndDefaultArg().value() === "KotlinImplWithSuspendAndDefaultArg!");
    assert(await acceptAbstractWithSuspendAndDefaultArgument(new KotlinImplWithSuspendAndDefaultArg(), "") === "KotlinImplWithSuspendAndDefaultArg");
    assert(await acceptAbstractWithSuspendAndDefaultArgument(new KotlinImplWithSuspendAndDefaultArg(), null) === "KotlinImplWithSuspendAndDefaultArg!");

    class TypeScriptImplWithSuspend extends AbstractWithSuspend {
        override async value(): Promise<string> {
            return Promise.resolve("TypeScriptImplWithSuspend");
        }
    }

    assert(await new TypeScriptImplWithSuspend().value() === "TypeScriptImplWithSuspend");
    assert(await acceptAbstractWithSuspend(new TypeScriptImplWithSuspend()) === "TypeScriptImplWithSuspend");

    class TypeScriptImplWithSuspendAndDefaultArg extends AbstractWithSuspendAndDefaultArgument {
        override async value(suffix: string = "?"): Promise<string> {
            return Promise.resolve("TypeScriptImplWithSuspendAndDefaultArg" + suffix);
        }
    }
    assert(await new TypeScriptImplWithSuspendAndDefaultArg().value("") === "TypeScriptImplWithSuspendAndDefaultArg");
    assert(await new TypeScriptImplWithSuspendAndDefaultArg().value() === "TypeScriptImplWithSuspendAndDefaultArg?");
    assert(await acceptAbstractWithSuspendAndDefaultArgument(new TypeScriptImplWithSuspendAndDefaultArg(), "") === "TypeScriptImplWithSuspendAndDefaultArg");
    assert(await acceptAbstractWithSuspendAndDefaultArgument(new TypeScriptImplWithSuspendAndDefaultArg(), null) === "TypeScriptImplWithSuspendAndDefaultArg?");

    return "OK";
}
