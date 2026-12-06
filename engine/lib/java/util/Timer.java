package java.util;
public class Timer {
	private final Vector tasks = new Vector(); private boolean cancelled; private Thread thread;
	public Timer() {
		thread = new Thread(new Runnable() { public void run() { loop(); } }, "Timer");
		thread.start();
	}
	private void loop() {
		for (;;) {
			TimerTask run = null; long wait = 0;
			synchronized (tasks) {
				if (cancelled) return;
				long now = System.currentTimeMillis(); long best = Long.MAX_VALUE;
				for (int i = tasks.size() - 1; i >= 0; i--) {
					TimerTask t = (TimerTask) tasks.elementAt(i);
					if (t.cancelled) { tasks.removeElementAt(i); continue; }
					if (t.next < best) { best = t.next; run = t; }
				}
				if (run == null) { try { tasks.wait(); } catch (InterruptedException e) { } continue; }
				if (best > now) { wait = best - now; run = null; }
				else if (run.period > 0) run.next += run.period; else tasks.removeElement(run);
				if (run == null) { try { tasks.wait(wait); } catch (InterruptedException e) { } continue; }
			}
			try { run.run(); } catch (Throwable e) { synchronized (tasks) { cancelled = true; } return; }
		}
	}
	private void add(TimerTask t, long delay, long period) {
		if (delay < 0) throw new IllegalArgumentException("Negative delay.");
		synchronized (tasks) {
			if (cancelled) throw new IllegalStateException("Timer already cancelled.");
			if (t.scheduled) throw new IllegalStateException("Task already scheduled or cancelled");
			t.scheduled = true; t.next = System.currentTimeMillis() + delay; t.period = period;
			tasks.addElement(t); tasks.notify();
		}
	}
	public void schedule(TimerTask t, long delay) { add(t, delay, 0); }
	public void schedule(TimerTask t, long delay, long period) { if (period <= 0) throw new IllegalArgumentException(); add(t, delay, period); }
	public void scheduleAtFixedRate(TimerTask t, long delay, long period) { schedule(t, delay, period); }
	public void cancel() { synchronized (tasks) { cancelled = true; tasks.removeAllElements(); tasks.notify(); } }
}
