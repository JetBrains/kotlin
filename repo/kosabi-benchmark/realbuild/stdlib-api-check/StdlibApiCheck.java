/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;
import kotlin.Metadata;
import kotlin.metadata.*;
import kotlin.metadata.jvm.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/**
 * StdlibApiCheck <substitution jar> <built jar> [ABI jar...]: is an ABI built against the substitution
 * jar (e.g. the bootstrap kotlin-stdlib) the same as one built against the built jar?
 * Reports (1) public API differences: classes and public/protected members missing on one side or with
 * a different access, descriptor or generic signature; (2) public inline functions whose bytecode
 * differs (kept inline bodies inline them, so their bytes reach consumers); (3) of (1), the members the
 * given ABI jars reference. Exit code 0 only when (1) and (2) are empty.
 */
public class StdlibApiCheck {
  record Api(Map<String, String> classes, Map<String, String> members, Map<String, String> inlineBodies) {}

  public static void main(String[] a) throws Exception {
    Api sub = read(Paths.get(a[0])), built = read(Paths.get(a[1]));
    List<String> api = diff("class", sub.classes, built.classes);
    api.addAll(diff("member", sub.members, built.members));
    List<String> inl = new ArrayList<>();
    for (String k : built.inlineBodies.keySet()) {
      String s = sub.inlineBodies.get(k);
      if (s != null && !s.equals(built.inlineBodies.get(k))) inl.add(k);
    }
    Collections.sort(inl);
    Set<String> refs = new TreeSet<>();
    for (int i = 2; i < a.length; i++) refs.addAll(references(Paths.get(a[i])));
    List<String> used = new ArrayList<>();
    for (String d : api) {
      String key = d.substring(d.indexOf(' ') + 1);
      key = key.substring(key.indexOf(' ') + 1);
      if (refs.contains(key) || refs.contains(key.split("\\.")[0])) used.add(d);
    }
    System.out.println("classes " + built.classes.size() + "/" + sub.classes.size() + ", members " + built.members.size() + "/" + sub.members.size() + ", inline functions " + built.inlineBodies.size() + "/" + sub.inlineBodies.size());
    System.out.println("public API differences: " + api.size());
    api.stream().limit(System.getenv("STDLIB_CHECK_ALL") != null ? Long.MAX_VALUE : 40).forEach(s -> System.out.println("  " + s));
    System.out.println("public inline functions with different bytecode: " + inl.size());
    inl.stream().limit(System.getenv("STDLIB_CHECK_ALL") != null ? Long.MAX_VALUE : 40).forEach(s -> System.out.println("  " + s));
    System.out.println("API differences referenced by the " + (a.length - 2) + " ABI jars: " + used.size());
    used.forEach(s -> System.out.println("  " + s));
    System.exit(api.isEmpty() && inl.isEmpty() ? 0 : 1);
  }

  static List<String> diff(String what, Map<String, String> sub, Map<String, String> built) {
    List<String> out = new ArrayList<>();
    for (String k : built.keySet()) {
      if (!sub.containsKey(k)) out.add(what + " only-in-built " + k);
      else if (!sub.get(k).equals(built.get(k))) out.add(what + " changed " + k + " [" + sub.get(k) + " -> " + built.get(k) + "]");
    }
    for (String k : sub.keySet()) if (!built.containsKey(k)) out.add(what + " only-in-substitution " + k);
    Collections.sort(out);
    return out;
  }

  static boolean visible(int access) { return (access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED)) != 0 && (access & Opcodes.ACC_SYNTHETIC) == 0; }

  static Api read(Path jar) throws Exception {
    Map<String, String> classes = new TreeMap<>(), members = new TreeMap<>(), inline = new TreeMap<>();
    try (ZipFile z = new ZipFile(jar.toFile())) {
      for (ZipEntry e : Collections.list(z.entries())) {
        if (!e.getName().endsWith(".class") || e.getName().startsWith("META-INF/")) continue;
        ClassNode c = new ClassNode();
        new ClassReader(z.getInputStream(e).readAllBytes()).accept(c, 0);
        // Multi-file class parts are package-private but hold public members and the inline bodies.
        if (visible(c.access)) classes.put(c.name, c.access + " " + c.superName + " " + c.interfaces + " " + c.signature);
        Set<String> inlineSigs = inlineSignatures(c);
        for (FieldNode f : c.fields) if (visible(f.access)) members.put(c.name + "." + f.name + ":" + f.desc, f.access + " " + f.signature);
        for (MethodNode m : c.methods) {
          boolean defaultStub = m.name.endsWith("$default") && (m.access & Opcodes.ACC_PUBLIC) != 0;
          if (!visible(m.access) && !defaultStub) continue;
          if (!defaultStub) members.put(c.name + "." + m.name + m.desc, m.access + " " + m.signature);
          boolean inl = inlineSigs.contains(m.name + m.desc);
          // A suspend inline function is inlined from its `$$forInline` copy; the regular method is not.
          if (inl && hasForInline(c, m)) inl = false;
          if (!inl && m.name.endsWith("$$forInline")) {
            String base = m.name.substring(0, m.name.length() - "$$forInline".length());
            inl = inlineSigs.contains(base + m.desc);
          }
          // The `$default` stub of an inline function with default values is inlined at call sites too.
          if (!inl && m.name.endsWith("$default")) {
            String base = m.name.substring(0, m.name.length() - "$default".length());
            for (String sig : inlineSigs) {
              if (!sig.startsWith(base + "(")) continue;
              String args = sig.substring(base.length() + 1, sig.indexOf(')')), ret = sig.substring(sig.indexOf(')') + 1);
              // `$default` takes the function's parameters, one int mask per 32 parameters and an Object marker.
              int params = org.objectweb.asm.Type.getArgumentTypes("(" + args + ")V").length;
              String masks = "I".repeat((params + 31) / 32);
              if (m.desc.equals("(" + args + masks + "Ljava/lang/Object;)" + ret)) { inl = true; break; }
            }
          }
          if (inl) inline.put(c.name + "." + m.name + m.desc, digest(c, m));
        }
      }
    }
    return new Api(classes, members, inline);
  }

  /** JVM signatures of the class's inline functions, from its Kotlin metadata. */
  static Set<String> inlineSignatures(ClassNode c) {
    Set<String> out = new HashSet<>();
    if (c.visibleAnnotations == null) return out;
    for (AnnotationNode an : c.visibleAnnotations) {
      if (!an.desc.equals("Lkotlin/Metadata;")) continue;
      Map<String, Object> v = new HashMap<>();
      for (int i = 0; i < an.values.size(); i += 2) v.put((String) an.values.get(i), an.values.get(i + 1));
      try {
        KotlinClassMetadata md = KotlinClassMetadata.readLenient(new MetadataImpl(v));
        List<KmFunction> fns = new ArrayList<>();
        if (md instanceof KotlinClassMetadata.Class k) fns.addAll(k.getKmClass().getFunctions());
        else if (md instanceof KotlinClassMetadata.FileFacade k) fns.addAll(k.getKmPackage().getFunctions());
        else if (md instanceof KotlinClassMetadata.MultiFileClassPart k) fns.addAll(k.getKmPackage().getFunctions());
        for (KmFunction f : fns) {
          if (!Attributes.isInline(f)) continue;
          JvmMethodSignature s = JvmExtensionsKt.getSignature(f);
          if (s != null) out.add(s.getName() + s.getDescriptor());
        }
      } catch (Throwable t) { if (System.getenv("STDLIB_CHECK_DEBUG") != null) t.printStackTrace(); }
    }
    return out;
  }

  /** The method's instructions and SMAP-relevant line numbers, as a hash. */
  static boolean hasForInline(ClassNode c, MethodNode m) {
    for (MethodNode o : c.methods) if (o.name.equals(m.name + "$$forInline") && o.desc.equals(m.desc)) return true;
    return false;
  }

  static String digest(ClassNode c, MethodNode m) throws Exception {
    ClassWriter w = new ClassWriter(0);
    ClassNode one = new ClassNode();
    one.version = c.version; one.access = c.access; one.name = "X"; one.superName = "java/lang/Object";
    one.sourceFile = c.sourceFile; if (System.getenv("STDLIB_CHECK_NO_SMAP") == null) one.sourceDebug = c.sourceDebug;
    if (System.getenv("STDLIB_CHECK_NO_LINES") != null) {
      MethodNode n = new MethodNode(m.access, m.name, m.desc, m.signature, m.exceptions == null ? null : m.exceptions.toArray(new String[0]));
      m.accept(new org.objectweb.asm.MethodVisitor(Opcodes.ASM9, n) { @Override public void visitLineNumber(int line, org.objectweb.asm.Label start) {} });
      m = n;
    }
    one.methods.add(m);
    one.accept(w);
    byte[] h = MessageDigest.getInstance("SHA-256").digest(w.toByteArray());
    return HexFormat.of().formatHex(h);
  }

  /** Classes and members (class.name+desc) of kotlin/ that the ABI jar's classes reference. */
  static Set<String> references(Path jar) throws Exception {
    Set<String> out = new HashSet<>();
    try (ZipFile z = new ZipFile(jar.toFile())) {
      for (ZipEntry e : Collections.list(z.entries())) {
        if (!e.getName().endsWith(".class")) continue;
        ClassNode c = new ClassNode();
        new ClassReader(z.getInputStream(e).readAllBytes()).accept(c, 0);
        java.util.function.Consumer<String> desc = d -> {
          for (Type t : d.startsWith("(") ? Type.getArgumentTypes(d) : new Type[] {Type.getType(d)}) addType(out, t);
          if (d.startsWith("(")) addType(out, Type.getReturnType(d));
        };
        if (c.superName != null) out.add(c.superName);
        out.addAll(c.interfaces);
        for (FieldNode f : c.fields) desc.accept(f.desc);
        for (MethodNode m : c.methods) {
          desc.accept(m.desc);
          for (AbstractInsnNode i : m.instructions) {
            if (i instanceof MethodInsnNode mi) out.add(mi.owner + "." + mi.name + mi.desc);
            else if (i instanceof FieldInsnNode fi) out.add(fi.owner + "." + fi.name + ":" + fi.desc);
            else if (i instanceof TypeInsnNode ti) out.add(ti.desc);
          }
        }
      }
    }
    out.removeIf(s -> !s.startsWith("kotlin/"));
    return out;
  }

  static void addType(Set<String> out, Type t) {
    while (t.getSort() == Type.ARRAY) t = t.getElementType();
    if (t.getSort() == Type.OBJECT) out.add(t.getInternalName());
  }

  /** kotlin.Metadata from the annotation's values. */
  record MetadataImpl(Map<String, Object> v) implements Metadata {
    @SuppressWarnings("unchecked") String[] strs(String k) { Object o = v.get(k); return o == null ? new String[0] : ((List<String>) o).toArray(new String[0]); }
    @SuppressWarnings("unchecked") int[] ints(String k) { Object o = v.get(k); if (o == null) return new int[0]; if (o instanceof int[] x) return x; List<Integer> l = (List<Integer>) o; int[] r = new int[l.size()]; for (int i = 0; i < r.length; i++) r[i] = l.get(i); return r; }
    public int k() { return (Integer) v.getOrDefault("k", 1); }
    public int[] mv() { return ints("mv"); }
    public int[] bv() { return ints("bv"); }
    public String[] d1() { return strs("d1"); }
    public String[] d2() { return strs("d2"); }
    public int xi() { return (Integer) v.getOrDefault("xi", 0); }
    public String xs() { return (String) v.getOrDefault("xs", ""); }
    public String pn() { return (String) v.getOrDefault("pn", ""); }
    public Class<? extends java.lang.annotation.Annotation> annotationType() { return Metadata.class; }
  }
}
