import java.util.*;
public class Det implements Runnable {
	static Hashtable table = new Hashtable();
	static int ticks;
	int id;
	Det(int id) { this.id = id; }
	public void run() {
		Random r = new Random(id);
		for (int i = 0; i < 40; i++) {
			synchronized (table) {
				ticks++;
				table.put("k" + r.nextInt(30), new int[r.nextInt(200) + 1]);
				if (i % 8 == 0) System.out.println("t" + id + " i" + i + " ticks=" + ticks + " size=" + table.size());
			}
			long s = 0; for (int j = 0; j < 20000; j++) s += j * id;
			try { Thread.sleep(20 + id * 7); } catch (InterruptedException e) {}
		}
	}
	public static void main(String[] a) throws Exception {
		Thread[] ts = new Thread[4];
		for (int i = 0; i < 4; i++) { ts[i] = new Thread(new Det(i + 1)); ts[i].start(); }
		for (int i = 0; i < 4; i++) ts[i].join();
		System.out.println("final ticks=" + ticks + " size=" + table.size());
	}
}
