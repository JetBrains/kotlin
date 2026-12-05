import java.nio.file.*; import java.util.*; import java.util.zip.*;
import org.objectweb.asm.*; import org.objectweb.asm.tree.*;
// LineDiff <abi jar> <real jar> <list file of class.method+desc>: for each, compare line numbers; classify as synthetic-only (all
// differing lines > the SMAP's first-file line count) or real.
public class LineDiff {
  static Map<String, ClassNode> cache = new HashMap<>();
  static ClassNode load(ZipFile z, String c) throws Exception {
    String k = z.getName() + "!" + c; ClassNode n = cache.get(k); if (n != null) return n;
    ZipEntry e = z.getEntry(c + ".class"); if (e == null) return null;
    n = new ClassNode(); new ClassReader(z.getInputStream(e).readAllBytes()).accept(n, 0); cache.put(k, n); return n;
  }
  static int fileLines(ClassNode c) {
    if (c.sourceDebug == null) return Integer.MAX_VALUE;
    for (String l : c.sourceDebug.split("\n")) { if (l.startsWith("1#1,")) { return Integer.parseInt(l.substring(4, l.indexOf(':'))); } }
    return Integer.MAX_VALUE;
  }
  static List<Integer> lines(MethodNode m) { List<Integer> r = new ArrayList<>(); for (AbstractInsnNode i : m.instructions) if (i instanceof LineNumberNode) r.add(((LineNumberNode) i).line); return r; }
  public static void main(String[] a) throws Exception {
    ZipFile abi = new ZipFile(a[0]), real = new ZipFile(a[1]);
    int syn = 0, rl = 0; List<String> realList = new ArrayList<>();
    for (String s : Files.readAllLines(Paths.get(a[2]))) {
      s = s.trim(); if (s.isEmpty()) continue;
      String cls = s.substring(0, s.indexOf('.')), md = s.substring(s.indexOf('.') + 1), name = md.substring(0, md.indexOf('(')), desc = md.substring(md.indexOf('('));
      ClassNode ca = load(abi, cls), cr = load(real, cls);
      MethodNode ma = ca.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc)).findFirst().get();
      MethodNode mr = cr.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc)).findFirst().get();
      List<Integer> la = lines(ma), lr = lines(mr); int na = fileLines(ca), nr = fileLines(cr);
      boolean ok = la.size() == lr.size() && na == nr;
      for (int i = 0; ok && i < la.size(); i++) if (!la.get(i).equals(lr.get(i)) && (la.get(i) <= na || lr.get(i) <= nr)) ok = false;
      if (ok) syn++; else { rl++; realList.add(s + "  abi=" + la + " real=" + lr + " fileLines=" + na + "/" + nr); }
    }
    System.out.println("synthetic-only " + syn + ", other " + rl);
    realList.stream().limit(15).forEach(System.out::println);
  }
}
