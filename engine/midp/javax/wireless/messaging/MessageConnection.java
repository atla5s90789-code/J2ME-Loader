package javax.wireless.messaging;
import java.io.IOException;
public interface MessageConnection extends javax.microedition.io.Connection {
	String TEXT_MESSAGE = "text"; String BINARY_MESSAGE = "binary"; String MULTIPART_MESSAGE = "multipart";
	Message newMessage(String type); Message newMessage(String type, String address);
	void send(Message msg) throws IOException, java.io.InterruptedIOException; Message receive() throws IOException, java.io.InterruptedIOException;
	void setMessageListener(MessageListener l) throws IOException; int numberOfSegments(Message msg);
}
