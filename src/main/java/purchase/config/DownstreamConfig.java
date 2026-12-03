package purchase.config;

import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class DownstreamConfig {

    @Bean
    RestClient downstreamRestClient(
            RestClient.Builder builder,
            DownstreamProperties properties
    ) {
        return downstream(builder, properties);
    }

    public static RestClient downstream(
            RestClient.Builder builder,
            DownstreamProperties properties
    ) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.timeout());
        factory.setReadTimeout(properties.timeout());

        return builder
                .baseUrl(properties.baseUrl().toString())
                .requestFactory(factory)
                .requestInterceptor((request, body, execution) -> {
                    String id = MDC.get("correlationId");
                    if (id != null) {
                        request.getHeaders().set("X-Correlation-Id", id);
                    }
                    return execution.execute(request, body);
                })
                .build();
    }
}
