import java.util.*;
public class Hello implements Runnable {
	static int counter;
	public void run() { for (int i = 0; i < 3; i++) { synchronized (Hello.class) { counter++; } System.out.println("thread " + i); try { Thread.sleep(50); } catch (InterruptedException e) {} } }
	public static void main(String[] a) throws Exception {
		System.out.println("Hello J2ME " + 42 + " " + 3.5 + " " + 10L * 1000000000L);
		Vector v = new Vector();
		for (int i = 0; i < 100; i++) v.addElement(new Integer(i * i));
		System.out.println("vec " + v.size() + " " + v.elementAt(9));
		Hashtable h = new Hashtable();
		for (int i = 0; i < 50; i++) h.put("k" + i, new Integer(i));
		System.out.println("hash " + h.get("k33") + " size " + h.size());
		Thread t = new Thread(new Hello()); t.start();
		t.join();
		System.out.println("counter " + counter);
		try { Object o = null; o.hashCode(); } catch (NullPointerException e) { System.out.println("npe ok"); }
		try { int[] z = new int[2]; z[5] = 1; } catch (Exception e) { System.out.println("aioobe " + e); }
		StringBuffer sb = new StringBuffer(); for (int i = 0; i < 2000; i++) sb.append(i);
		System.out.println("sb " + sb.length());
		long s = 0; for (int i = 0; i < 3000000; i++) s += i ^ (i >> 3);
		System.out.println("loop " + s + " " + Math.sqrt(2.0));
		byte[] bb = "héllo".getBytes("UTF-8"); System.out.println(bb.length + " " + new String(bb, "UTF-8"));
		for (int i = 0; i < 200; i++) { byte[] junk = new byte[100000]; }
		System.out.println("gc ok");
	}
}
class Hello2 {
	public static void main(String[] a) {
		double d = 2.0; long L = 0x123456789abcL; float f = 1.5f;
		System.out.println("d=" + d + " sqrt=" + Math.sqrt(d) + " L=" + L + " f=" + f * 3 + " pi=" + Math.PI);
		System.out.println("sin=" + Math.sin(1.0) + " " + (int) (d * 100.7) + " " + (long) 1e12 + " " + 7 / 2.0);
	}
}
