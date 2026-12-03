package purchase.domain;

public class DownstreamRejected extends RuntimeException {
    public DownstreamRejected(String message) {
        super(message);
    }

    public DownstreamRejected(String message, Throwable cause) {
        super(message, cause);
    }
}
