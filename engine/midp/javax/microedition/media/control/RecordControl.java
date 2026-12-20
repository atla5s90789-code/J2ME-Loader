package javax.microedition.media.control;
import java.io.*;
public interface RecordControl extends javax.microedition.media.Control {
	void setRecordStream(OutputStream stream); void setRecordLocation(String locator) throws java.io.IOException, javax.microedition.media.MediaException;
	String getContentType(); void startRecord(); void stopRecord(); void commit() throws java.io.IOException; int setRecordSizeLimit(int size) throws javax.microedition.media.MediaException; void reset() throws java.io.IOException;
}
