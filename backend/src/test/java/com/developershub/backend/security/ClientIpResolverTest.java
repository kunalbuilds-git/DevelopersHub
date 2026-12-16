package com.developershub.backend.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The client address used as a rate-limit key.
 *
 * <p>The rule under test is that a forwarding header only counts when the
 * machine that opened the connection is a proxy the operator trusts. Anything
 * else would let a client choose its own rate-limit bucket.
 */
class ClientIpResolverTest {

    private static final String CLIENT = "203.0.113.5";
    private static final String OTHER_CLIENT = "203.0.113.9";
    private static final String PROXY = "192.168.240.7";
    private static final String OUTSIDE = "198.51.100.7";

    private static MockHttpServletRequest request(String peer, String forwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(peer);
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }
        return request;
    }

    // ------------------------------------------------------------------ direct

    @Test
    void usesThePeerAddressWhenThereIsNoForwardingHeader() {
        ClientIpResolver resolver = new ClientIpResolver("");

        assertThat(resolver.resolve(request(OUTSIDE, null))).isEqualTo(OUTSIDE);
    }

    @Test
    void ignoresAForgedForwardingHeaderFromAnUntrustedPeer() {
        ClientIpResolver resolver = new ClientIpResolver("");

        assertThat(resolver.resolve(request(OUTSIDE, CLIENT))).isEqualTo(OUTSIDE);
    }

    @Test
    void ignoresSeveralForgedForwardingValuesFromAnUntrustedPeer() {
        ClientIpResolver resolver = new ClientIpResolver("");

        assertThat(resolver.resolve(request(OUTSIDE, "6.6.6.6, " + CLIENT + ", 7.7.7.7")))
                .isEqualTo(OUTSIDE);
    }

    @Test
    void ignoresAForwardingHeaderWhenNoProxyIsTrusted() {
        ClientIpResolver resolver = new ClientIpResolver("");

        assertThat(resolver.resolve(request(PROXY, CLIENT))).isEqualTo(PROXY);
    }

    // ----------------------------------------------------------- trusted proxy

    @Test
    void usesTheForwardedAddressWhenThePeerIsATrustedProxy() {
        ClientIpResolver resolver = new ClientIpResolver("192.168.240.0/24");

        assertThat(resolver.resolve(request(PROXY, CLIENT))).isEqualTo(CLIENT);
    }

    @Test
    void walksTheChainFromTheRightWhenThereAreSeveralHops() {
        ClientIpResolver resolver = new ClientIpResolver("192.168.240.0/24");

        // The right-most address is the one the proxy recorded, so it wins.
        assertThat(resolver.resolve(request(PROXY, "6.6.6.6, " + CLIENT))).isEqualTo(CLIENT);
    }

    @Test
    void skipsTrustedProxiesInsideTheChain() {
        ClientIpResolver resolver = new ClientIpResolver("192.168.240.0/24");

        // 192.168.240.8 is another proxy in front of ours, so the walk goes past
        // it and stops at the client address on its left.
        assertThat(resolver.resolve(request(PROXY, CLIENT + ", 192.168.240.8")))
                .isEqualTo(CLIENT);
    }

    @Test
    void fallsBackToThePeerWhenEveryHopIsATrustedProxy() {
        ClientIpResolver resolver = new ClientIpResolver("192.168.240.0/24");

        assertThat(resolver.resolve(request(PROXY, "192.168.240.8, 192.168.240.9")))
                .isEqualTo(PROXY);
    }

    @Test
    void fallsBackToThePeerWhenAForwardedHopCannotBeParsed() {
        ClientIpResolver resolver = new ClientIpResolver("192.168.240.0/24");

        assertThat(resolver.resolve(request(PROXY, "not-an-address"))).isEqualTo(PROXY);
    }

    @Test
    void fallsBackToThePeerWhenTheForwardingHeaderIsBlank() {
        ClientIpResolver resolver = new ClientIpResolver("192.168.240.0/24");

        assertThat(resolver.resolve(request(PROXY, "   "))).isEqualTo(PROXY);
    }

    @Test
    void fallsBackToThePeerWhenTheTrustedProxySendsNoHeader() {
        ClientIpResolver resolver = new ClientIpResolver("192.168.240.0/24");

        assertThat(resolver.resolve(request(PROXY, null))).isEqualTo(PROXY);
    }

    @Test
    void neverThrowsOnAMalformedForwardingHeader() {
        ClientIpResolver resolver = new ClientIpResolver("192.168.240.0/24");

        // The chain is walked from the right, so the malformed entries on the
        // left are never reached and the address the proxy recorded is used.
        assertThat(resolver.resolve(request(PROXY, "999.999.999.999, , ;;;, 1.2.3.4")))
                .isEqualTo("1.2.3.4");
    }

    @Test
    void fallsBackToThePeerWhenTheRightmostHopIsMalformed() {
        ClientIpResolver resolver = new ClientIpResolver("192.168.240.0/24");

        // The hop nearest the proxy is the one that has to be understood, so
        // when it cannot be parsed the chain is abandoned.
        assertThat(resolver.resolve(request(PROXY, "203.0.113.5, not-an-address")))
                .isEqualTo(PROXY);
    }

    // ---------------------------------------------------------------- IPv6

    @Test
    void handlesAnIpv6ClientAddress() {
        ClientIpResolver resolver = new ClientIpResolver("");

        assertThat(resolver.resolve(request("2001:db8::1", null)))
                .isEqualTo("2001:db8:0:0:0:0:0:1");
    }

    @Test
    void handlesAnIpv6ForwardedAddress() {
        // The proxy is in the trusted range and the client is not.
        ClientIpResolver resolver = new ClientIpResolver("2001:db8:ffff::/64");

        assertThat(resolver.resolve(request("2001:db8:ffff::1", "2001:db8::5")))
                .isEqualTo("2001:db8:0:0:0:0:0:5");
    }

    @Test
    void handlesAnIpv4MappedIpv6Address() {
        ClientIpResolver resolver = new ClientIpResolver("");

        assertThat(resolver.resolve(request("::ffff:203.0.113.5", null)))
                .isEqualTo(CLIENT);
    }

    @Test
    void treatsDifferentSpellingsOfTheSameAddressAsOneClient() {
        ClientIpResolver resolver = new ClientIpResolver("");

        assertThat(resolver.resolve(request("2001:db8:0:0:0:0:0:1", null)))
                .isEqualTo(resolver.resolve(request("2001:db8::1", null)));
    }

    @Test
    void doesNotResolveHostnames() {
        ClientIpResolver resolver = new ClientIpResolver("");

        // A name is not an address, so it must not be looked up and must not be
        // allowed to masquerade as one.
        assertThat(resolver.resolve(request("attacker.example.com", null)))
                .isEqualTo("attacker.example.com");
    }

    // ------------------------------------------------------- configuration

    @Test
    void trustsOnlyTheConfiguredRange() {
        ClientIpResolver resolver = new ClientIpResolver("192.168.240.0/24");

        assertThat(resolver.isTrusted("192.168.240.7")).isTrue();
        assertThat(resolver.isTrusted("192.168.240.255")).isTrue();
        assertThat(resolver.isTrusted("192.168.241.7")).isFalse();
        assertThat(resolver.isTrusted("192.168.239.255")).isFalse();
        assertThat(resolver.isTrusted(OUTSIDE)).isFalse();
    }

    @Test
    void trustsSeveralConfiguredRanges() {
        ClientIpResolver resolver = new ClientIpResolver("192.168.240.0/24, 10.0.0.0/8");

        assertThat(resolver.isTrusted("192.168.240.7")).isTrue();
        assertThat(resolver.isTrusted("10.1.2.3")).isTrue();
        assertThat(resolver.isTrusted(OUTSIDE)).isFalse();
    }

    @Test
    void treatsABareAddressAsASingleHost() {
        ClientIpResolver resolver = new ClientIpResolver("192.168.240.7");

        assertThat(resolver.isTrusted("192.168.240.7")).isTrue();
        assertThat(resolver.isTrusted("192.168.240.8")).isFalse();
    }

    @Test
    void trustsNothingWhenNoRangeIsConfigured() {
        ClientIpResolver resolver = new ClientIpResolver("");

        assertThat(resolver.isTrusted(PROXY)).isFalse();
        assertThat(resolver.isTrusted("127.0.0.1")).isFalse();
    }

    @Test
    void trustsNothingWhenTheConfigurationIsBlank() {
        ClientIpResolver resolver = new ClientIpResolver("   ");

        assertThat(resolver.isTrusted(PROXY)).isFalse();
    }

    @Test
    void refusesAConfigurationThatIsNotAnAddress() {
        assertThatThrownBy(() -> new ClientIpResolver("not-a-cidr"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not-a-cidr")
                .hasMessageContaining("app.rate-limit.trusted-proxies");
    }

    @Test
    void refusesAConfigurationWithAnImpossiblePrefix() {
        assertThatThrownBy(() -> new ClientIpResolver("192.168.240.0/33"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.rate-limit.trusted-proxies");
    }

    @Test
    void refusesAConfigurationWithANonNumericPrefix() {
        assertThatThrownBy(() -> new ClientIpResolver("192.168.240.0/abc"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.rate-limit.trusted-proxies");
    }

    @Test
    void refusesAnIpv6PrefixOnAnIpv4Range() {
        assertThatThrownBy(() -> new ClientIpResolver("192.168.240.0/129"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.rate-limit.trusted-proxies");
    }

    @Test
    void ignoresEmptyEntriesInTheConfiguration() {
        ClientIpResolver resolver = new ClientIpResolver("192.168.240.0/24, , 10.0.0.0/8");

        assertThat(resolver.isTrusted(PROXY)).isTrue();
        assertThat(resolver.isTrusted("10.1.2.3")).isTrue();
    }

    @Test
    void keepsDifferentClientsApartThroughATrustedProxy() {
        ClientIpResolver resolver = new ClientIpResolver("192.168.240.0/24");

        assertThat(resolver.resolve(request(PROXY, CLIENT))).isNotEqualTo(
                resolver.resolve(request(PROXY, OTHER_CLIENT)));
    }
}
