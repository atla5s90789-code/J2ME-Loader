package java.lang;
import java.io.InputStream;
import java.io.ByteArrayInputStream;
public final class Class {
	int id;
	private Class() {}
	public native String getName();
	public static native Class forName(String name) throws ClassNotFoundException;
	public native Object newInstance() throws InstantiationException, IllegalAccessException;
	public native boolean isInstance(Object o);
	public native boolean isAssignableFrom(Class c);
	public native boolean isInterface();
	public native boolean isArray();
	private static native byte[] resource(String name);
	public InputStream getResourceAsStream(String name) {
		if (name.length() > 0 && name.charAt(0) != '/') {
			String n = getName();
			int i = n.lastIndexOf('.');
			name = "/" + (i >= 0 ? n.substring(0, i).replace('.', '/') + "/" : "") + name;
		}
		byte[] b = resource(name);
		return b == null ? null : new ByteArrayInputStream(b);
	}
	public String toString() { return (isInterface() ? "interface " : "class ") + getName(); }
}
