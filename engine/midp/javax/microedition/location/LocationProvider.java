package javax.microedition.location;
import java.io.*;
import jvm.Host;
public class LocationProvider {
	public static final int AVAILABLE = 1, TEMPORARILY_UNAVAILABLE = 2, OUT_OF_SERVICE = 3;
	private static LocationProvider inst; private static Location last;
	private LocationListener listener; private Thread poller; private volatile boolean polling;
	private LocationProvider() {}
	public static LocationProvider getInstance(Criteria c) throws LocationException {
		try { Host.call("ping", null); } catch (IOException e) { throw new LocationException("location not supported"); }
		if (inst == null) inst = new LocationProvider();
		return inst;
	}
	public static Location getLastKnownLocation() { return last; }
	public int getState() { try { DataInputStream d = Host.callIn("loc.state", null); return d.readInt(); } catch (IOException e) { return OUT_OF_SERVICE; } }
	public Location getLocation(int timeout) throws LocationException, InterruptedException {
		if (timeout == 0 || timeout < -1) throw new IllegalArgumentException("timeout");
		try {
			DataInputStream d = Host.pollIn("loc.get", new Host.W().i(timeout < 0 ? 30 : timeout).done(), (timeout < 0 ? 30 : timeout) * 1000L + 130000L);
			if (d.readByte() == 0) throw new LocationException("no location available");
			double la = d.readDouble(), lo = d.readDouble(), al = d.readDouble();
			float hacc = d.readFloat(), vacc = d.readFloat(), sp = d.readFloat(), co = d.readFloat();
			long t = d.readLong();
			if (al != al) al = Float.NaN;
			Location l = new Location(true, new QualifiedCoordinates(la, lo, (float) al, hacc, vacc), sp, co, t, Location.MTY_TERMINALBASED | Location.MTE_SATELLITE);
			last = l; return l;
		} catch (IOException e) { throw new LocationException(e.getMessage()); }
	}
	public void setLocationListener(final LocationListener l, final int interval, final int timeout, final int maxAge) {
		polling = false; listener = l;
		if (l == null) return;
		polling = true;
		final LocationProvider self = this;
		poller = new Thread(new Runnable() { public void run() {
			while (polling && listener == l) {
				try { Location loc = getLocation(timeout > 0 ? timeout : 30); l.locationUpdated(self, loc); } catch (Exception e) { try { l.locationUpdated(self, new Location(false, null, Float.NaN, Float.NaN, System.currentTimeMillis(), 0)); } catch (Throwable t) {} }
				try { Thread.sleep(interval > 0 ? interval * 1000L : 1000L); } catch (InterruptedException e) { return; }
			}
		} });
		poller.start();
	}
	public void reset() { polling = false; listener = null; }
	public static void addProximityListener(ProximityListener l, Coordinates c, float r) throws LocationException {}
	public static void removeProximityListener(ProximityListener l) {}
}
