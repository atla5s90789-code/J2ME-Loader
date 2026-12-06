package javax.microedition.io;
import java.io.IOException;
public interface HttpConnection extends ContentConnection {
	String GET = "GET", HEAD = "HEAD", POST = "POST";
	int HTTP_OK = 200;
	String getURL(); String getProtocol(); String getHost(); String getFile(); int getPort();
	String getRequestMethod(); void setRequestMethod(String m) throws IOException;
	String getRequestProperty(String k); void setRequestProperty(String k, String v) throws IOException;
	int getResponseCode() throws IOException; String getResponseMessage() throws IOException;
	String getHeaderField(String name) throws IOException;
}
