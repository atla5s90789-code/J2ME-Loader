package javax.microedition.media;
public interface PlayerListener { String STARTED = "started", STOPPED = "stopped", END_OF_MEDIA = "endOfMedia", CLOSED = "closed", ERROR = "error"; void playerUpdate(Player p, String event, Object data); }
