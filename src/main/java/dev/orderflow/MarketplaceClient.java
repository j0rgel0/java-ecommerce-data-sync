package dev.orderflow;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
class MarketplaceClient {
    // Only an explicit JSON null ends a feed. A missing field may indicate a partial response.
    record Page(List<String> rows, @JsonProperty(required = true) String nextCursor) {}
    static class UpstreamFailure extends RuntimeException {
        final int status;
        UpstreamFailure(int status) { this.status = status; }
    }

    private final RestClient http;

    MarketplaceClient(@Value("${marketplace.url}") String endpoint) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        http = RestClient.builder().requestFactory(factory).baseUrl(endpoint).build();
    }

    Page get(String seller, String cursor, int attempt) {
        try {
            return http.get().uri("/orders?seller={seller}&cursor={cursor}", seller, cursor)
                .header("X-Demo-Attempt", Integer.toString(attempt))
                .retrieve().body(Page.class);
        } catch (RestClientResponseException ex) {
            throw new UpstreamFailure(ex.getStatusCode().value());
        } catch (RestClientException ex) {
            throw new UpstreamFailure(502);
        }
    }
}
