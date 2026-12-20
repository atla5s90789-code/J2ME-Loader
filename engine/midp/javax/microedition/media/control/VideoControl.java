package javax.microedition.media.control;
public interface VideoControl extends javax.microedition.media.Control {
	int USE_GUI_PRIMITIVE = 0, USE_DIRECT_VIDEO = 1;
	Object initDisplayMode(int mode, Object arg);
	void setDisplayLocation(int x, int y); int getDisplayX(); int getDisplayY();
	void setVisible(boolean v); void setDisplaySize(int w, int h) throws javax.microedition.media.MediaException;
	void setDisplayFullScreen(boolean f) throws javax.microedition.media.MediaException;
	int getSourceWidth(); int getSourceHeight(); int getDisplayWidth(); int getDisplayHeight();
	byte[] getSnapshot(String t) throws javax.microedition.media.MediaException;
}
