package purchase.domain;

public class DownstreamUnavailable extends RuntimeException {
    private static final long serialVersionUID = 1L;
    public DownstreamUnavailable(String message) {
        super(message);
    }

    public DownstreamUnavailable(String message, Throwable cause) {
        super(message, cause);
    }
}
