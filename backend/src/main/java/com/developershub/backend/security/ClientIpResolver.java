package com.developershub.backend.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Works out which client a request really came from, for use as a rate-limit key.
 *
 * <p>The only value a client cannot forge is the address of the machine that
 * opened the connection, so {@link HttpServletRequest#getRemoteAddr()} is the
 * trust anchor. A forwarding header is only consulted when that immediate peer
 * is a reverse proxy the operator has explicitly trusted.
 *
 * <p>This matters because the API can be reached directly as well as through
 * nginx. A client that talks straight to the API must not be able to choose its
 * own rate-limit bucket by sending an {@code X-Forwarded-For} header, so an
 * untrusted peer's header is ignored completely.
 *
 * <p>For a trusted peer the forwarding chain is walked from right to left,
 * skipping addresses that are themselves trusted proxies, and the first
 * untrusted address is the client. That is the same rule Spring's
 * {@code ForwardedHeaderFilter} and Tomcat's {@code RemoteIpValve} apply.
 *
 * <p>Addresses are parsed by hand rather than through
 * {@link InetAddress#getByName(String)} so that no name resolution can ever be
 * triggered by a client-supplied value.
 */
@Component
public class ClientIpResolver {

    private static final String FORWARDED_FOR_HEADER = "X-Forwarded-For";

    private final List<CidrBlock> trustedProxies;

    /**
     * @param trustedProxies comma-separated CIDR ranges whose requests may carry
     *                        a forwarding header, for example {@code 192.168.240.0/24}.
     *                        Empty means no proxy is trusted, which is the default
     *                        and the correct setting when the API is reached directly.
     * @throws IllegalStateException if a configured range is not a valid CIDR, so a
     *                               typo fails at startup instead of silently
     *                               trusting the wrong addresses.
     */
    public ClientIpResolver(@Value("${app.rate-limit.trusted-proxies:}") String trustedProxies) {
        this.trustedProxies = parseTrustedProxies(trustedProxies);
    }

    /**
     * The client address to use as a rate-limit key.
     *
     * @return the canonical text form of the client address, or the peer address
     *         when the forwarding chain cannot be trusted or understood
     */
    public String resolve(HttpServletRequest request) {
        String peer = normalise(request.getRemoteAddr());
        byte[] peerBytes = parseLiteral(peer);

        if (peerBytes == null) {
            // The peer address is not something we understand, so nothing can be
            // trusted and the raw value is used as the key.
            return peer;
        }

        // The canonical form is used everywhere, so the same client gets the
        // same key whether it reaches the API directly or through a proxy.
        String canonicalPeer = canonical(peerBytes);

        // Only a trusted proxy is allowed to speak for somebody else. An
        // untrusted peer is the client, whatever headers it sent.
        if (!isTrusted(peerBytes)) {
            return canonicalPeer;
        }

        String forwarded = request.getHeader(FORWARDED_FOR_HEADER);
        if (forwarded == null || forwarded.isBlank()) {
            return canonicalPeer;
        }

        String[] hops = forwarded.split(",");
        for (int i = hops.length - 1; i >= 0; i--) {
            String candidate = normalise(hops[i]);
            byte[] candidateBytes = parseLiteral(candidate);
            if (candidateBytes == null) {
                // A hop that cannot be parsed means the chain cannot be walked
                // safely, so the chain is abandoned rather than guessed at.
                return canonicalPeer;
            }
            if (isTrusted(candidateBytes)) {
                // Another trusted proxy in front of us; keep walking left.
                continue;
            }
            return canonical(candidateBytes);
        }

        // Every hop was a trusted proxy, so there is no client address in the
        // chain that we are allowed to believe.
        return canonicalPeer;
    }

    /** Whether the given address falls inside one of the trusted ranges. */
    public boolean isTrusted(String address) {
        byte[] bytes = parseLiteral(normalise(address));
        return bytes != null && isTrusted(bytes);
    }

    private boolean isTrusted(byte[] address) {
        for (CidrBlock block : trustedProxies) {
            if (block.contains(address)) {
                return true;
            }
        }
        return false;
    }

    private static List<CidrBlock> parseTrustedProxies(String configured) {
        if (configured == null || configured.isBlank()) {
            return List.of();
        }
        List<CidrBlock> blocks = new ArrayList<>();
        for (String entry : configured.split(",")) {
            String candidate = entry.trim();
            if (candidate.isEmpty()) {
                continue;
            }
            blocks.add(CidrBlock.parse(candidate));
        }
        return Collections.unmodifiableList(blocks);
    }

    private static String normalise(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        // A zone index (fe80::1%eth0) identifies the interface, not the address.
        int zone = trimmed.indexOf('%');
        return zone >= 0 ? trimmed.substring(0, zone) : trimmed;
    }

    /** The canonical text form of an address, so one client cannot use several buckets. */
    private static String canonical(byte[] address) {
        try {
            return InetAddress.getByAddress(address).getHostAddress();
        } catch (UnknownHostException e) {
            // Only reachable if the byte array is the wrong length, which cannot
            // happen for addresses produced by the parsers below.
            throw new IllegalStateException("Could not format a parsed address", e);
        }
    }

    /**
     * Parses a literal IPv4 or IPv6 address into its bytes, or returns null when
     * the text is not a literal address.
     *
     * <p>Nothing here performs a name lookup, so a value such as
     * {@code attacker.example.com} is rejected rather than resolved.
     */
    private static byte[] parseLiteral(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        return value.indexOf(':') >= 0 ? parseIpv6(value) : parseIpv4(value);
    }

    private static byte[] parseIpv4(String value) {
        String[] parts = value.split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }
        byte[] bytes = new byte[4];
        for (int i = 0; i < 4; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.length() > 3) {
                return null;
            }
            // Leading zeros are rejected: "010.1.1.1" is read as octal by some
            // parsers and as decimal by others, and that ambiguity is a classic
            // way of slipping one address past a filter as another.
            if (part.length() > 1 && part.charAt(0) == '0') {
                return null;
            }
            int octet;
            try {
                octet = Integer.parseInt(part, 10);
            } catch (NumberFormatException e) {
                return null;
            }
            if (octet < 0 || octet > 255) {
                return null;
            }
            bytes[i] = (byte) octet;
        }
        return bytes;
    }

    private static byte[] parseIpv6(String value) {
        int compression = value.indexOf("::");
        if (compression >= 0 && value.indexOf("::", compression + 1) >= 0) {
            return null; // more than one "::"
        }

        String head = compression >= 0 ? value.substring(0, compression) : value;
        String tail = compression >= 0 ? value.substring(compression + 2) : "";

        List<byte[]> headGroups = parseIpv6Groups(head);
        List<byte[]> tailGroups = parseIpv6Groups(tail);
        if (headGroups == null || tailGroups == null) {
            return null;
        }

        int headBytes = headGroups.size() * 2;
        int tailBytes = tailGroups.size() * 2;
        if (compression >= 0) {
            if (headBytes + tailBytes > 14) {
                return null; // "::" must stand for at least one group of zeros
            }
        } else if (headBytes + tailBytes != 16) {
            return null;
        }

        byte[] bytes = new byte[16];
        int position = 0;
        for (byte[] group : headGroups) {
            bytes[position++] = group[0];
            bytes[position++] = group[1];
        }
        position += 16 - headBytes - tailBytes; // the zeros "::" stands for
        for (byte[] group : tailGroups) {
            bytes[position++] = group[0];
            bytes[position++] = group[1];
        }
        return bytes;
    }

    /** Parses a colon-separated run of IPv6 groups, or returns null when it is malformed. */
    private static List<byte[]> parseIpv6Groups(String part) {
        if (part == null || part.isEmpty()) {
            return List.of();
        }
        String[] segments = part.split(":", -1);
        List<byte[]> groups = new ArrayList<>(segments.length);
        for (int i = 0; i < segments.length; i++) {
            String segment = segments[i];
            if (segment.isEmpty()) {
                return null;
            }
            if (segment.indexOf('.') >= 0) {
                // A trailing dotted quad, for example ::ffff:192.0.2.1
                if (i != segments.length - 1) {
                    return null;
                }
                byte[] embedded = parseIpv4(segment);
                if (embedded == null) {
                    return null;
                }
                groups.add(new byte[]{embedded[0], embedded[1]});
                groups.add(new byte[]{embedded[2], embedded[3]});
                continue;
            }
            if (segment.length() > 4) {
                return null;
            }
            int value;
            try {
                value = Integer.parseInt(segment, 16);
            } catch (NumberFormatException e) {
                return null;
            }
            groups.add(new byte[]{(byte) (value >>> 8), (byte) value});
        }
        return groups;
    }

    /** One trusted range: a network address and the number of leading bits that matter. */
    private static final class CidrBlock {

        private final byte[] network;
        private final int prefixBits;
        private final String source;

        private CidrBlock(byte[] network, int prefixBits, String source) {
            this.network = network;
            this.prefixBits = prefixBits;
            this.source = source;
        }

        static CidrBlock parse(String value) {
            int slash = value.indexOf('/');
            String addressPart = slash < 0 ? value : value.substring(0, slash);
            byte[] address = parseLiteral(normalise(addressPart));
            if (address == null) {
                throw new IllegalStateException(
                        "Invalid trusted proxy address '" + value + "' in app.rate-limit.trusted-proxies");
            }
            int maxBits = address.length * 8;
            int prefixBits = maxBits;
            if (slash >= 0) {
                String prefixPart = value.substring(slash + 1).trim();
                try {
                    prefixBits = Integer.parseInt(prefixPart);
                } catch (NumberFormatException e) {
                    throw new IllegalStateException(
                            "Invalid trusted proxy prefix '" + value + "' in app.rate-limit.trusted-proxies");
                }
                if (prefixBits < 0 || prefixBits > maxBits) {
                    throw new IllegalStateException(
                            "Invalid trusted proxy prefix '" + value + "' in app.rate-limit.trusted-proxies");
                }
            }
            return new CidrBlock(address, prefixBits, value);
        }

        boolean contains(byte[] address) {
            if (address.length != network.length) {
                return false;
            }
            int wholeBytes = prefixBits / 8;
            for (int i = 0; i < wholeBytes; i++) {
                if (network[i] != address[i]) {
                    return false;
                }
            }
            int remainingBits = prefixBits % 8;
            if (remainingBits > 0) {
                int mask = (0xFF << (8 - remainingBits)) & 0xFF;
                if ((network[wholeBytes] & mask) != (address[wholeBytes] & mask)) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public String toString() {
            return source;
        }
    }
}
