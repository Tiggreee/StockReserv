package lat.vmdev.inventory.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lat.vmdev.inventory.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = {
        "inventory.security.enabled=true",
        "inventory.security.roles-claim=roles"
})
@Import(SecurityIntegrationIT.JwtTestConfig.class)
class SecurityIntegrationIT extends AbstractIntegrationTest {

    @Autowired
    TestRestTemplate http;

    @Test
    void adminStockEndpointRejectsAnonymous() {
        var response = http.postForEntity("/api/v1/stock",
                Map.of("sku", sku(), "onHand", 5),
                Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void adminStockEndpointRejectsWrongRole() {
        var response = http.exchange(
                "/api/v1/stock",
                HttpMethod.POST,
                jsonWithBearer(Map.of("sku", sku(), "onHand", 5), "viewer-token"),
                new ParameterizedTypeReference<Map<String, Object>>() {});

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void adminStockEndpointAllowsOpsAdmin() {
        String sku = sku();

        var response = http.exchange(
                "/api/v1/stock",
                HttpMethod.POST,
                jsonWithBearer(Map.of("sku", sku, "onHand", 7), "ops-token"),
                new ParameterizedTypeReference<Map<String, Object>>() {});

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).containsEntry("sku", sku).containsEntry("onHand", 7);
    }

    @Test
    void deadLetterEndpointRejectsWrongRole() {
        var response = http.exchange(
                "/api/v1/dead-letters",
                HttpMethod.GET,
                bearerOnly("viewer-token"),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void customerReservationFlowStaysOpen() {
        String sku = sku();

        http.exchange(
                "/api/v1/stock",
                HttpMethod.POST,
                jsonWithBearer(Map.of("sku", sku, "onHand", 5), "ops-token"),
                new ParameterizedTypeReference<Map<String, Object>>() {});

        var created = http.postForEntity(
                "/api/v1/reservations",
                Map.of("sku", sku, "quantity", 1, "idempotencyKey", UUID.randomUUID().toString()),
                Map.class);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody()).containsEntry("status", "PENDING");
    }

    private static HttpEntity<Map<String, Object>> jsonWithBearer(Map<String, Object> body, String token) {
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return new HttpEntity<>(body, headers);
    }

    private static HttpEntity<Void> bearerOnly(String token) {
        var headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return new HttpEntity<>(headers);
    }

    private static String sku() {
        return "SEC-" + UUID.randomUUID().toString().substring(0, 8);
    }

    @TestConfiguration
    static class JwtTestConfig {

        @Bean
        JwtDecoder jwtDecoder() {
            return tokenValue -> {
                if ("ops-token".equals(tokenValue)) {
                    return token(tokenValue, List.of("ops_admin"));
                }
                if ("manager-token".equals(tokenValue)) {
                    return token(tokenValue, List.of("order_manager"));
                }
                if ("viewer-token".equals(tokenValue)) {
                    return token(tokenValue, List.of("viewer"));
                }
                throw new JwtException("invalid token");
            };
        }

        private static Jwt token(String value, List<String> roles) {
            Instant now = Instant.now();
            return Jwt.withTokenValue(value)
                    .header("alg", "none")
                    .subject("security-it")
                    .claim("roles", roles)
                    .issuedAt(now.minusSeconds(30))
                    .expiresAt(now.plusSeconds(600))
                    .build();
        }
    }
}
