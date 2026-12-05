/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

import java.io.*;
import java.nio.file.*;
import java.util.*;
import kotlin.metadata.*;
import kotlin.metadata.jvm.*;
import org.objectweb.asm.*;

/**
 * TypeDump classesRoot requests.tsv: for each request (classInternalName, field|method, name,
 * descriptor), finds the Kotlin declaration behind the JVM member in the class's Kotlin metadata
 * and prints its declared type as Kotlin source text (fully qualified).
 *
 * Output TSV: the four request columns, then status, source file, Kotlin kind, Kotlin name,
 * value-parameter count (functions), rendered type.
 */
public class TypeDump {
  static final class ClassInfo {
    String sourceFile;
    Map<String, Object> meta = new HashMap<>();
  }

  static ClassInfo read(Path f) throws IOException {
    ClassInfo info = new ClassInfo();
    new ClassReader(Files.readAllBytes(f)).accept(new ClassVisitor(Opcodes.ASM9) {
      @Override public void visitSource(String source, String debug) { info.sourceFile = source; }
      @Override public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
        if (!desc.equals("Lkotlin/Metadata;")) return null;
        return new AnnotationVisitor(Opcodes.ASM9) {
          @Override public void visit(String name, Object value) { info.meta.put(name, value); }
          @Override public AnnotationVisitor visitArray(String name) {
            List<String> l = new ArrayList<>();
            info.meta.put(name, l);
            return new AnnotationVisitor(Opcodes.ASM9) {
              @Override public void visit(String n, Object v) { l.add((String) v); }
            };
          }
        };
      }
    }, ClassReader.SKIP_CODE);
    return info;
  }

  @SuppressWarnings("unchecked")
  static KotlinClassMetadata metadata(ClassInfo info) {
    if (info.meta.isEmpty()) return null;
    Map<String, Object> m = info.meta;
    int k = (Integer) m.getOrDefault("k", 1);
    int[] mv = (int[]) m.get("mv");
    List<String> d1 = (List<String>) m.getOrDefault("d1", List.of());
    List<String> d2 = (List<String>) m.getOrDefault("d2", List.of());
    String xs = (String) m.getOrDefault("xs", "");
    String pn = (String) m.getOrDefault("pn", "");
    int xi = (Integer) m.getOrDefault("xi", 0);
    kotlin.Metadata md = JvmMetadataUtil.Metadata(k, mv, d1.toArray(new String[0]), d2.toArray(new String[0]), xs, pn, xi);
    return KotlinClassMetadata.readLenient(md);
  }

  static final class Found {
    String kind, name, type, status = "OK", owner = "C";
    int params = -1;
  }

  static String status;

  static String render(KmType t, Map<Integer, String> tp) {
    StringBuilder sb = new StringBuilder();
    if (t.getFlexibleTypeUpperBound() != null) status = "FLEXIBLE";
    if (Attributes.isSuspend(t)) status = "SUSPEND";
    KmType shown = t.getAbbreviatedType() != null ? t.getAbbreviatedType() : t;
    for (KmAnnotation a : JvmExtensionsKt.getAnnotations(shown)) {
      String an = a.getClassName();
      // Only the function-type marker is source-writable without arguments; Java nullability
      // annotations, compiler markers and annotations with arguments are dropped (byte identity checks it).
      if (!an.equals("kotlin/ExtensionFunctionType")) { if (!an.startsWith("org/jetbrains/annotations/") && !an.startsWith("kotlin/jvm/internal/")) status = "TYPEANNO"; continue; }
      sb.append('@').append(an.replace('/', '.')).append(' ');
    }
    KmClassifier c = shown.getClassifier();
    if (c instanceof KmClassifier.TypeParameter) {
      String n = tp.get(((KmClassifier.TypeParameter) c).getId());
      if (n == null) { status = "TYPEPARAM?"; n = "T" + ((KmClassifier.TypeParameter) c).getId(); }
      sb.append(n);
    } else {
      String name = c instanceof KmClassifier.Class ? ((KmClassifier.Class) c).getName()
          : ((KmClassifier.TypeAlias) c).getName();
      if (name.startsWith(".") || name.contains("$")) status = "LOCAL";
      String fq = name.replace('/', '.');
      if (shown.getOuterType() != null) {
        sb.append(render(shown.getOuterType(), tp)).append('.').append(fq.substring(fq.lastIndexOf('.') + 1));
      } else {
        sb.append(fq);
      }
      List<KmTypeProjection> args = shown.getArguments();
      if (shown.getOuterType() != null) {
        // The outer type carries its own arguments; this type's own come first in the list.
        args = args.subList(0, args.size() - shown.getOuterType().getArguments().size());
      }
      if (!args.isEmpty()) {
        sb.append('<');
        for (int i = 0; i < args.size(); i++) {
          if (i > 0) sb.append(", ");
          KmTypeProjection p = args.get(i);
          if (p.getType() == null) { sb.append('*'); continue; }
          if (p.getVariance() == KmVariance.IN) sb.append("in ");
          if (p.getVariance() == KmVariance.OUT) sb.append("out ");
          sb.append(render(p.getType(), tp));
        }
        sb.append('>');
      }
    }
    if (Attributes.isNullable(shown)) sb.append('?');
    if (Attributes.isDefinitelyNonNull(shown)) sb.insert(0, "(").append(" & Any)");
    return sb.toString();
  }

  static void addTypeParams(List<KmTypeParameter> l, Map<Integer, String> tp) {
    for (KmTypeParameter p : l) tp.put(p.getId(), p.getName());
  }

  static Found find(KotlinClassMetadata md, String kind, String name, String desc, Map<Integer, String> tp) {
    Found r = find0(md, kind, name, desc, tp);
    if (r != null && !(md instanceof KotlinClassMetadata.Class)) r.owner = "F";
    return r;
  }

  static Found find0(KotlinClassMetadata md, String kind, String name, String desc, Map<Integer, String> tp) {
    List<KmProperty> props;
    List<KmFunction> funs;
    if (md instanceof KotlinClassMetadata.Class) {
      KmClass kc = ((KotlinClassMetadata.Class) md).getKmClass();
      addTypeParams(kc.getTypeParameters(), tp);
      props = kc.getProperties();
      funs = kc.getFunctions();
    } else if (md instanceof KotlinClassMetadata.FileFacade) {
      KmPackage p = ((KotlinClassMetadata.FileFacade) md).getKmPackage();
      props = p.getProperties(); funs = p.getFunctions();
    } else if (md instanceof KotlinClassMetadata.MultiFileClassPart) {
      KmPackage p = ((KotlinClassMetadata.MultiFileClassPart) md).getKmPackage();
      props = p.getProperties(); funs = p.getFunctions();
    } else {
      return null;
    }
    for (KmProperty p : props) {
      JvmFieldSignature fs = JvmExtensionsKt.getFieldSignature(p);
      JvmMethodSignature gs = JvmExtensionsKt.getGetterSignature(p);
      boolean hit = kind.equals("field") ? fs != null && fs.getName().equals(name)
          : gs != null && gs.getName().equals(name) && sameParams(gs.getDescriptor(), desc);
      if (hit) {
        addTypeParams(p.getTypeParameters(), tp);
        Found f = new Found();
        f.kind = "property"; f.name = p.getName(); status = "OK";
        f.type = render(p.getReturnType(), tp); f.status = status;
        return f;
      }
    }
    if (kind.equals("method")) {
      for (KmFunction fn : funs) {
        JvmMethodSignature s = JvmExtensionsKt.getSignature(fn);
        if (s != null && s.getName().equals(name) && sameParams(s.getDescriptor(), desc)) {
          addTypeParams(fn.getTypeParameters(), tp);
          Found f = new Found();
          f.kind = "function"; f.name = fn.getName(); status = "OK";
          f.type = render(fn.getReturnType(), tp); f.status = status;
          f.params = fn.getValueParameters().size();
          return f;
        }
      }
    }
    return null;
  }

  /** Kosabi's descriptor carries error/NonExistentClass for the inferred return type: compare parameters. */
  static boolean sameParams(String real, String kosabi) {
    return real.substring(0, real.indexOf(')') + 1).equals(kosabi.substring(0, kosabi.indexOf(')') + 1));
  }

  public static void main(String[] a) throws Exception {
    Path root = Paths.get(a[0]);
    for (String line : Files.readAllLines(Paths.get(a[1]))) {
      if (line.isBlank()) continue;
      String[] r = line.split("\t", -1);
      String cls = r[0], kind = r[1], name = r[2], desc = r[3];
      String out;
      try {
        Path f = root.resolve(cls + ".class");
        ClassInfo info = read(f);
        Found found = find(metadata(info), kind, name, desc, new HashMap<>());
        String where = cls;
        if (found == null && cls.indexOf('$') < 0) {
          // A companion's property keeps its backing field in the outer class.
          Path comp = root.resolve(cls + "$Companion.class");
          if (Files.exists(comp)) { found = find(metadata(read(comp)), kind, name, desc, new HashMap<>()); where = cls + "$Companion"; }
        }
        out = found == null ? "NOTFOUND\t" + info.sourceFile + "\t\t\t\t"
            : found.status + "\t" + info.sourceFile + "\t" + found.kind + "\t" + found.name + "\t" + found.params + "\t" + found.type + "\t" + where + "\t" + found.owner;
      } catch (Exception e) {
        out = "ERROR\t\t\t\t\t" + e;
      }
      System.out.println(line + "\t" + out);
    }
  }
}
