
package purchase.config;

import org.slf4j.MDC;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(DownstreamProperties.class)
public class DownstreamConfig {

    @Bean
    public RestClient budgetRestClient(
            RestClient.Builder builder,
            DownstreamProperties properties
    ) {

        SimpleClientHttpRequestFactory factory =
                new SimpleClientHttpRequestFactory();

        factory.setConnectTimeout(properties.timeout());
        factory.setReadTimeout(properties.timeout());

        return builder
                .baseUrl(properties.baseUrl().toString())
                .requestFactory(factory)
                .requestInterceptor((request, body, execution) -> {

                    String correlationId = MDC.get("correlationId");

                    if (correlationId != null && !correlationId.isBlank()) {
                        request.getHeaders().set(
                                "X-Correlation-Id",
                                correlationId
                        );
                    }

                    return execution.execute(request, body);
                })
                .build();
    }
}

