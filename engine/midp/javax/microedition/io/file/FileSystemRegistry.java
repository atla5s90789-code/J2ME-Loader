package javax.microedition.io.file;
import java.util.*;
public class FileSystemRegistry {
	private FileSystemRegistry() {}
	public static boolean addFileSystemListener(FileSystemListener l) { return false; }
	public static boolean removeFileSystemListener(FileSystemListener l) { return false; }
	public static Enumeration listRoots() { Vector v = new Vector(); v.addElement("root1/"); return v.elements(); }
}
