
package purchase.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;

@ConfigurationProperties(prefix = "app.downstream")
public record DownstreamProperties(
        URI baseUrl,
        Duration timeout
) {
    public DownstreamProperties {
        if (baseUrl == null
                || baseUrl.getHost() == null
                || !("http".equals(baseUrl.getScheme())
                || "https".equals(baseUrl.getScheme()))) {
            throw new IllegalArgumentException(
                    "A valid downstream HTTP URL is required"
            );
        }

        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException(
                    "Downstream timeout must be positive"
            );
        }
    }
}
