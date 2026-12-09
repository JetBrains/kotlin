import java.io.File;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;

public class Main {
    public static void main(String[] args) throws Exception {
        URL[] urls = new URL[args.length];
        for (int i = 0; i < args.length; i++) {
            urls[i] = new File(args[i]).toURI().toURL();
        }

        URLClassLoader c1 = new URLClassLoader(urls, null);
        URLClassLoader c2 = new URLClassLoader(urls, null);

        Class<?> testKt = c1.loadClass("TestKt");
        Method test = testKt.getMethod("test", Class.class);
        Class<?> obj = c2.loadClass("Obj");
        test.invoke(null, obj);
    }
}
