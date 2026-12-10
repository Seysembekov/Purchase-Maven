package purchase.domain;

public class DownstreamRejected extends RuntimeException {
    private static final long serialVersionUID = 1L;
    public DownstreamRejected(String message) {
        super(message);
    }

    public DownstreamRejected(String message, Throwable cause) {
        super(message, cause);
    }
}
