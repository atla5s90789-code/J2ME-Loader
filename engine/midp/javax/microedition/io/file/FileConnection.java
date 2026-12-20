package javax.microedition.io.file;
import java.io.*;
import java.util.Enumeration;
public interface FileConnection extends javax.microedition.io.Connection {
	boolean isOpen(); InputStream openInputStream() throws IOException; DataInputStream openDataInputStream() throws IOException;
	OutputStream openOutputStream() throws IOException; DataOutputStream openDataOutputStream() throws IOException;
	OutputStream openOutputStream(long byteOffset) throws IOException;
	long totalSize(); long availableSize(); long usedSize(); long directorySize(boolean includeSubDirs) throws IOException; long fileSize() throws IOException;
	boolean canRead(); boolean canWrite(); boolean isHidden(); void setReadable(boolean r) throws IOException; void setWritable(boolean w) throws IOException; void setHidden(boolean h) throws IOException;
	Enumeration list() throws IOException; Enumeration list(String filter, boolean includeHidden) throws IOException;
	void create() throws IOException; boolean exists(); boolean isDirectory(); void delete() throws IOException; void rename(String newName) throws IOException;
	void truncate(long byteOffset) throws IOException; void setFileConnection(String fileName) throws IOException;
	String getName(); String getPath(); String getURL(); long lastModified(); void mkdir() throws IOException;
}
