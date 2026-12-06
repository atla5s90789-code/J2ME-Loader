package java.util;
public class Calendar {
	public static final int ERA = 0, YEAR = 1, MONTH = 2, WEEK_OF_YEAR = 3, WEEK_OF_MONTH = 4, DATE = 5, DAY_OF_MONTH = 5,
		DAY_OF_YEAR = 6, DAY_OF_WEEK = 7, AM_PM = 9, HOUR = 10, HOUR_OF_DAY = 11, MINUTE = 12, SECOND = 13, MILLISECOND = 14;
	public static final int SUNDAY = 1, MONDAY = 2, TUESDAY = 3, WEDNESDAY = 4, THURSDAY = 5, FRIDAY = 6, SATURDAY = 7;
	public static final int AM = 0, PM = 1;
	private long time; private int[] f = new int[15]; private boolean computed;
	protected Calendar() { time = System.currentTimeMillis(); }
	public static Calendar getInstance() { return new Calendar(); }
	public static Calendar getInstance(TimeZone z) { return new Calendar(); }
	public final Date getTime() { return new Date(time); }
	public final void setTime(Date d) { time = d.getTime(); computed = false; }
	public long getTimeInMillis() { return time; }
	public void setTimeInMillis(long t) { time = t; computed = false; }
	private void compute() {
		if (computed) return;
		long days = time / 86400000L, ms = time % 86400000L;
		if (ms < 0) { ms += 86400000L; days--; }
		long z = days + 719468, era = (z >= 0 ? z : z - 146096) / 146097, doe = z - era * 146097;
		long yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365, y = yoe + era * 400;
		long doy = doe - (365 * yoe + yoe / 4 - yoe / 100), mp = (5 * doy + 2) / 153;
		long d = doy - (153 * mp + 2) / 5 + 1, m = mp < 10 ? mp + 3 : mp - 9;
		if (m <= 2) y++;
		f[YEAR] = (int) y; f[MONTH] = (int) m - 1; f[DATE] = (int) d;
		f[HOUR_OF_DAY] = (int) (ms / 3600000L); f[MINUTE] = (int) (ms / 60000L % 60); f[SECOND] = (int) (ms / 1000 % 60); f[MILLISECOND] = (int) (ms % 1000);
		f[HOUR] = f[HOUR_OF_DAY] % 12; f[AM_PM] = f[HOUR_OF_DAY] < 12 ? AM : PM;
		f[DAY_OF_WEEK] = (int) (((days % 7) + 11) % 7) + 1;
		computed = true;
	}
	public final int get(int field) { compute(); return f[field]; }
	public final void set(int field, int value) {
		compute();
		f[field] = value;
		if (field == HOUR) f[HOUR_OF_DAY] = value + (f[AM_PM] == PM ? 12 : 0);
		long y = f[YEAR], m = f[MONTH] + 1, d = f[DATE];
		if (m <= 2) y--;
		long era = (y >= 0 ? y : y - 399) / 400, yoe = y - era * 400;
		long doy = (153 * (m > 2 ? m - 3 : m + 9) + 2) / 5 + d - 1, doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
		long days = era * 146097 + doe - 719468;
		time = days * 86400000L + f[HOUR_OF_DAY] * 3600000L + f[MINUTE] * 60000L + f[SECOND] * 1000L + f[MILLISECOND];
		computed = false;
	}
}
