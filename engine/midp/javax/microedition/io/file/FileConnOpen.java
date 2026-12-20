package javax.microedition.io.file;
import java.io.IOException;
public final class FileConnOpen {
	public static javax.microedition.io.Connection open(String url, int mode) throws IOException { return new FileConnImpl(url, mode); }
}
