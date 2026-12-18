import SuspendInheritedLeaf = JS_TESTS.foo.suspendCase.InheritedLeaf;
import PlainInheritedLeaf = JS_TESTS.foo.plainCase.InheritedLeaf;

async function box(): Promise<string> {
    const suspendResult = await new SuspendInheritedLeaf().value();
    const plainResult = new PlainInheritedLeaf().value();
    return suspendResult === "OK7" && plainResult === "OK" ? "OK" : `${suspendResult};${plainResult}`;
}