package com.leaseledger.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/**
 * Status codes checked through a real HTTP server, not MockMvc.
 *
 * <p>Why this test exists: when a logged-in tenant hit a manager-only endpoint, the
 * MockMvc tests saw 403 but the running app answered 401. Spring Security rejects the
 * call with response.sendError(403), and a real servlet container then forwards the
 * request internally to /error to render the body. That second pass is a new dispatch:
 * our JWT filter does not run on it, so it is anonymous, and /error required
 * authentication, so the anonymous request was turned into 401. MockMvc does not
 * perform that forward, so it never saw the problem.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
class ForbiddenOverRealHttpTest {

    @Autowired
    TestRestTemplate http;

    private String tenantToken() {
        Map<?, ?> body = http.postForObject("/api/auth/register", Map.of(
                "email", "real-http-" + UUID.randomUUID() + "@example.com", "password", "correct-horse",
                "fullName", "Real Http", "role", "TENANT"), Map.class);
        return (String) body.get("accessToken");
    }

    @Test
    void loggedInUserWithTheWrongRoleGets403NotA401() {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tenantToken());

        ResponseEntity<String> response = http.exchange(
                "/api/properties", HttpMethod.GET, new HttpEntity<>(headers), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void requestWithoutATokenStillGets401() {
        assertThat(http.getForEntity("/api/properties", String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
