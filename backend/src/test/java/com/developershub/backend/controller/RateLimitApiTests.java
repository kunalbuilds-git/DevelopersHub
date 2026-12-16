package com.developershub.backend.controller;

import com.developershub.backend.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rate limit is keyed on the address of the machine that opened the
 * connection. A forwarding header cannot be used to get a fresh budget.
 *
 * <p>No proxy is trusted in this profile, which is the default the API runs
 * with unless an operator configures a proxy range.
 */
class RateLimitApiTests extends IntegrationTestBase {

    private ResponseEntity<?> login(String email, String password) {
        return login(email, password, null);
    }

    private ResponseEntity<?> login(String email, String password, String forwardedFor) {
        HttpHeaders requestHeaders = headers(null);
        if (forwardedFor != null) {
            requestHeaders.set("X-Forwarded-For", forwardedFor);
        }
        return rest.postForEntity(
                "/api/auth/login",
                new HttpEntity<>(Map.of("email", email, "password", password), requestHeaders),
                Map.class);
    }

    private ResponseEntity<?> registerFlood(String email) {
        return rest.postForEntity(
                "/api/auth/register",
                new HttpEntity<>(Map.of("email", email, "password", PASSWORD), headers(null)),
                Map.class);
    }

    @Test
    void loginIsRateLimitedAfterTheConfiguredAttemptBudget() {
        // Test profile allows 5 login attempts per window.
        for (int i = 0; i < 5; i++) {
            assertEquals(401, login("ghost@test.dev", "WrongPassword1!").getStatusCode().value());
        }
        assertEquals(429, login("ghost@test.dev", "WrongPassword1!").getStatusCode().value());
    }

    @Test
    void registerIsRateLimitedAfterTheConfiguredAttemptBudget() {
        // Test profile allows 10 registration attempts per window; responses
        // alternate between 201 (new) and 409 (duplicate) but all count.
        for (int i = 0; i < 10; i++) {
            registerFlood("flood@test.dev");
        }
        assertEquals(429, registerFlood("flood@test.dev").getStatusCode().value());
    }

    @Test
    void loginBudgetIsNotSharedWithRegister() {
        for (int i = 0; i < 5; i++) {
            assertEquals(401, login("ghost@test.dev", "WrongPassword1!").getStatusCode().value());
        }
        assertEquals(429, login("ghost@test.dev", "WrongPassword1!").getStatusCode().value());

        // The register bucket is separate, so registration still succeeds.
        assertEquals(201, registerFlood("still-allowed@test.dev").getStatusCode().value());
    }

    @Test
    void changingTheForwardedForHeaderCannotResetTheBudget() {
        // Every attempt claims a different address. The peer is the same, so
        // they all share one budget.
        for (int i = 0; i < 5; i++) {
            assertEquals(401, login("ghost@test.dev", "WrongPassword1!", "203.0.113." + i)
                    .getStatusCode().value());
        }
        assertEquals(429, login("ghost@test.dev", "WrongPassword1!", "203.0.113.99")
                .getStatusCode().value());
    }

    @Test
    void aForgedForwardedForHeaderSharesTheBudgetOfTheSameClient() {
        for (int i = 0; i < 3; i++) {
            assertEquals(401, login("ghost@test.dev", "WrongPassword1!", "203.0.113." + i)
                    .getStatusCode().value());
        }
        // The next two attempts come from the same machine without a header at
        // all, and they finish the budget.
        assertEquals(401, login("ghost@test.dev", "WrongPassword1!").getStatusCode().value());
        assertEquals(401, login("ghost@test.dev", "WrongPassword1!").getStatusCode().value());
        assertEquals(429, login("ghost@test.dev", "WrongPassword1!").getStatusCode().value());
    }

    @Test
    void aMalformedForwardedForHeaderDoesNotCauseAServerError() {
        for (String header : new String[]{"not-an-address", "999.999.999.999", ";;;,,,", "   "}) {
            ResponseEntity<?> response = login("ghost@test.dev", "WrongPassword1!", header);
            assertTrue(response.getStatusCode().value() < 500,
                    "expected no server error for header '" + header + "' but got "
                            + response.getStatusCode());
        }
    }

    @Test
    void aMalformedForwardedForHeaderStillCountsTowardsTheBudget() {
        for (int i = 0; i < 5; i++) {
            assertEquals(401, login("ghost@test.dev", "WrongPassword1!", "not-an-address")
                    .getStatusCode().value());
        }
        assertEquals(429, login("ghost@test.dev", "WrongPassword1!", "not-an-address")
                .getStatusCode().value());
    }
}
