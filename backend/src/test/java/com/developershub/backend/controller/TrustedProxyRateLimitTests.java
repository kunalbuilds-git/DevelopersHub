package com.developershub.backend.controller;

import com.developershub.backend.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The other side of the trust rule: when the machine that opened the
 * connection is a proxy the operator trusts, its forwarding header is used to
 * work out who the client is.
 *
 * <p>The test client connects from the loopback address, so the loopback
 * ranges are the ones put in the trusted list.
 */
@TestPropertySource(properties = "app.rate-limit.trusted-proxies=127.0.0.0/8,0:0:0:0:0:0:0:1/128")
class TrustedProxyRateLimitTests extends IntegrationTestBase {

    private ResponseEntity<?> loginWithForwardedFor(String forwardedFor) {
        HttpHeaders requestHeaders = headers(null);
        if (forwardedFor != null) {
            requestHeaders.set("X-Forwarded-For", forwardedFor);
        }
        return rest.postForEntity(
                "/api/auth/login",
                new HttpEntity<>(Map.of("email", "ghost@test.dev", "password", "WrongPassword1!"),
                        requestHeaders),
                Map.class);
    }

    @Test
    void differentClientsBehindTheProxyGetTheirOwnBudget() {
        // The test profile allows 5 login attempts per window.
        for (int i = 0; i < 5; i++) {
            assertEquals(401, loginWithForwardedFor("203.0.113.1").getStatusCode().value());
        }
        // The first client has run out of budget.
        assertEquals(429, loginWithForwardedFor("203.0.113.1").getStatusCode().value());

        // A different client behind the same proxy still has its own budget.
        assertEquals(401, loginWithForwardedFor("203.0.113.2").getStatusCode().value());
        for (int i = 0; i < 4; i++) {
            assertEquals(401, loginWithForwardedFor("203.0.113.2").getStatusCode().value());
        }
        assertEquals(429, loginWithForwardedFor("203.0.113.2").getStatusCode().value());
    }

    @Test
    void theProxyChainIsWalkedFromTheRight() {
        // The right-most address is the one the proxy recorded, so that is the
        // client whose budget is used.
        for (int i = 0; i < 5; i++) {
            assertEquals(401, loginWithForwardedFor("6.6.6.6, 203.0.113.1").getStatusCode().value());
        }
        assertEquals(429, loginWithForwardedFor("6.6.6.6, 203.0.113.1").getStatusCode().value());

        // A different right-most address is a different client.
        assertEquals(401, loginWithForwardedFor("6.6.6.6, 203.0.113.2").getStatusCode().value());
    }

    @Test
    void aMalformedHeaderBehindTheProxyDoesNotCauseAServerError() {
        assertEquals(401, loginWithForwardedFor("not-an-address").getStatusCode().value());
    }
}
