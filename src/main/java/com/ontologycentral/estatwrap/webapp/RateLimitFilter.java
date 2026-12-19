package com.ontologycentral.estatwrap.webapp;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletMapping;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.MappingMatch;
import java.io.IOException;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import org.apache.jena.atlas.json.JSON;
import org.apache.jena.atlas.json.JsonValue;

/**
 * Per-IP rate limit: 50 requests per 10 minutes, and on top of that 20 SPARQL
 * queries per day (a {@code /sparql} request carrying {@code query}; the empty
 * form is not a query). A self-issued key lifts the per-address limits but gets
 * 500 SPARQL queries per day, counted per key; static keys, exempt ranges and
 * loopback are not counted at all. Bots running SPARQL queries were most of the load: each
 * query fetches its {@code FROM} graphs from this wrapper and so from Eurostat.
 * A 429 carries {@code Retry-After}, the seconds until the next token is back.
 *
 * <p>The client IP is the LAST {@code X-Forwarded-For} value, the one the nearest
 * proxy appended; everything before it is the client's own text (family
 * checklist, "Loopback IS exempt"). Counters expire once idle for their window,
 * when their bucket would be full again anyway, so the map stays bounded.
 *
 * FAU Erlangen-Nürnberg ranges are exempt:
 *   IPv4 131.188.0.0/16, IPv6 2001:638:a000::/48.
 * Fraunhofer IIS range exempt:
 *   IPv4 192.44.12.0/24.
 * Local ranges exempt:
 *   IPv4 192.168.0.0/16, IPv6 fc00::/7 and fe80::/10.
 *
 * <p>Requests carrying a valid API key in an {@code Authorization: Bearer <key>}
 * header are also exempt (a self-issued one up to its SPARQL limit). A key is valid if either
 * <ul>
 *   <li>{@code <sha256-hex(key)>.json} exists in the directory given by the
 *       {@code keys-dir} context parameter and names a {@code principal}. Keys
 *       are self-issued through the Wunderfacts account service after a WebID
 *       login; deleting the file revokes the key. The raw key is never stored.
 *       Unset {@code keys-dir} turns this off; or</li>
 *   <li>it is one of the legacy static keys in {@code api-keys}
 *       (comma-separated).</li>
 * </ul>
 * Both context parameters are filtered from the {@code keys.dir} / {@code api.keys}
 * Maven properties in {@code ~/.m2/settings.xml}. No environment variable (family
 * checklist; the old {@code ESTATWRAP_API_KEYS} is gone).
 *
 * <p>The filter is mapped on {@code /*}, so every new route is limited. Not
 * counted: a file packaged in the webapp ({@link #isStaticFile}) and the servlets
 * in {@link #FREE}.
 */
public class RateLimitFilter implements Filter {

    private static final int    REQUESTS   = 50;
    private static final Duration WINDOW   = Duration.ofMinutes(10);

    static final int      SPARQL_QUERIES = 20;
    /** SPARQL queries per day for a self-issued key, counted per key, not per address. */
    static final int      KEY_SPARQL_QUERIES = 500;
    static final Duration SPARQL_WINDOW  = Duration.ofDays(1);

    /** Most addresses tracked per limit; past it the least recently used goes. */
    private static final long MAX_TRACKED = 100_000;

    private static final Logger _log = Logger.getLogger(RateLimitFilter.class.getName());

    // FAU IPv4: 131.188.0.0/16
    private static final byte[] FAU4_NET    = { (byte)131, (byte)188, 0, 0 };
    private static final int    FAU4_PREFIX = 16;

    // FAU IPv6: 2001:638:a000::/48
    private static final byte[] FAU6_NET;
    private static final int    FAU6_PREFIX = 48;

    // Fraunhofer IIS IPv4: 192.44.12.0/24
    private static final byte[] FRAUNHOFER4_NET    = { (byte)192, (byte)44, (byte)12, 0 };
    private static final int    FRAUNHOFER4_PREFIX = 24;

    // Local IPv4: 192.168.0.0/16
    private static final byte[] LOCAL4_NET = { (byte)192, (byte)168, 0, 0 };
    private static final int    LOCAL4_PREFIX = 16;

    // Local IPv6: fc00::/7 (Unique Local Addresses)
    private static final byte[] LOCAL6_NET;
    private static final int    LOCAL6_PREFIX = 7;

    // Local IPv6 Link-Local: fe80::/10
    private static final byte[] LOCAL6_LINK_NET;
    private static final int    LOCAL6_LINK_PREFIX = 10;

    static {
        try {
            FAU6_NET = InetAddress.getByName("2001:638:a000::").getAddress();
            LOCAL6_NET = InetAddress.getByName("fc00::").getAddress();
            LOCAL6_LINK_NET = InetAddress.getByName("fe80::").getAddress();
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static final String KEYS_PARAM     = "api-keys";
    private static final String KEYS_DIR_PARAM = "keys-dir";

    /** What a self-issued key looks like; anything else is never looked up. */
    private static final Pattern TOKEN_SHAPE = Pattern.compile("[A-Za-z0-9_-]{1,128}");

    /** Servlets not counted, with the reason. A data route is never here. */
    static final Map<String, String> FREE = Map.of(
            "status", "reports only what was seen, never calls Eurostat, safe to poll",
            "index", "a fixed document, never calls Eurostat",
            "routes", "a fixed document, never calls Eurostat");

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .expireAfterAccess(WINDOW).maximumSize(MAX_TRACKED).build();

    private final Cache<String, Bucket> sparqlBuckets = Caffeine.newBuilder()
            .expireAfterAccess(SPARQL_WINDOW).maximumSize(MAX_TRACKED).build();

    /** Keyed by sha256-hex of the key, so no raw key is held. */
    private final Cache<String, Bucket> keySparqlBuckets = Caffeine.newBuilder()
            .expireAfterAccess(SPARQL_WINDOW).maximumSize(MAX_TRACKED).build();

    private volatile Set<String> apiKeys = Set.of();

    /** Directory of self-issued keys, or {@code null} when that lookup is off. */
    private volatile Path keysDir;

    private volatile ServletContext ctx;

    @Override
    public void init(FilterConfig cfg) {
        ctx = cfg.getServletContext();
        apiKeys = parseKeys(ctx.getInitParameter(KEYS_PARAM));
        keysDir = parseDir(ctx.getInitParameter(KEYS_DIR_PARAM));
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest  req  = (HttpServletRequest)  request;
        HttpServletResponse resp = (HttpServletResponse) response;

        if (isFree(req) || isStaticFile(ctx, req)) {
            chain.doFilter(request, response);
            return;
        }

        String ip = clientIp(req);
        String token = bearerToken(req.getHeader("Authorization"));

        // Our own clients: static keys, exempt ranges, this machine. Not counted at all.
        if (matchesStaticKey(token) || isExempt(ip) || isLoopbackRequest(req)) {
            chain.doFilter(request, response);
            return;
        }

        // A self-issued key: no per-address limit, but SPARQL is counted per key.
        if (keyPrincipal(keysDir, token) != null) {
            if (isSparqlQuery(req)) {
                String keyId = sha256Hex(token);
                if (!admit(keySparqlBuckets.get(keyId, k -> newBucket(KEY_SPARQL_QUERIES, SPARQL_WINDOW)), resp,
                        "at most " + KEY_SPARQL_QUERIES + " SPARQL queries per day per key")) {
                    _log.fine("SPARQL limit reached for key " + keyId);
                    return;
                }
            }
            chain.doFilter(request, response);
            return;
        }

        if (!admit(buckets.get(ip, k -> newBucket(REQUESTS, WINDOW)), resp,
                "at most " + REQUESTS + " requests per " + WINDOW.toMinutes() + " minutes per address")) {
            return;
        }
        if (isSparqlQuery(req)
                && !admit(sparqlBuckets.get(ip, k -> newBucket(SPARQL_QUERIES, SPARQL_WINDOW)), resp,
                        "at most " + SPARQL_QUERIES + " SPARQL queries per day per address")) {
            _log.fine("SPARQL limit reached for " + ip);
            return;
        }

        chain.doFilter(request, response);
    }

    @Override
    public void destroy() {}

    static Bucket newBucket(int capacity, Duration window) {
        return Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(capacity)
                        .refillGreedy(capacity, window)
                        .build())
                .build();
    }

    /** Takes one token, or answers 429 with {@code Retry-After} and returns false. */
    private static boolean admit(Bucket bucket, HttpServletResponse resp, String limit) throws IOException {
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            return true;
        }
        long wait = retryAfterSeconds(probe.getNanosToWaitForRefill());
        resp.setHeader("Retry-After", Long.toString(wait));
        ServletUtil.sendError(resp, 429, limit + "; retry in " + wait + " s");
        return false;
    }

    /** Whole seconds, rounded up, at least 1. */
    static long retryAfterSeconds(long nanos) {
        return Math.max(1, (nanos + 999_999_999L) / 1_000_000_000L);
    }

    /** A query to the SPARQL endpoint; the form ({@code /sparql} without {@code query}) is not one. */
    static boolean isSparqlQuery(HttpServletRequest req) {
        if (!"sparql".equals(req.getHttpServletMapping().getServletName())) {
            return false;
        }
        String q = req.getParameter("query");
        return q != null && !q.isBlank();
    }

    private boolean matchesStaticKey(String token) {
        if (token == null || apiKeys.isEmpty()) {
            return false;
        }
        byte[] tokenBytes = token.getBytes(StandardCharsets.UTF_8);
        boolean match = false;
        // Constant-time comparison against every key so timing reveals nothing.
        for (String key : apiKeys) {
            match |= MessageDigest.isEqual(tokenBytes, key.getBytes(StandardCharsets.UTF_8));
        }
        return match;
    }

    static Set<String> parseKeys(String csv) {
        if (csv == null || csv.isBlank()) {
            return Set.of();
        }
        Set<String> keys = new HashSet<>();
        for (String key : csv.split(",")) {
            key = key.trim();
            if (!key.isEmpty()) {
                keys.add(key);
            }
        }
        return Set.copyOf(keys);
    }

    static Path parseDir(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return Paths.get(value.trim());
    }

    /**
     * The principal (WebID) of self-issued key {@code token}, read from
     * {@code dir/<sha256-hex(token)>.json}; {@code null} if there is no such
     * key file or it names no principal. The file name is derived from the
     * hash, never from the token itself, so no token can escape the directory.
     */
    static String keyPrincipal(Path dir, String token) {
        if (dir == null || token == null || !TOKEN_SHAPE.matcher(token).matches()) {
            return null;
        }
        Path f = dir.resolve(sha256Hex(token) + ".json");
        if (!Files.isRegularFile(f)) {
            return null;
        }
        try {
            JsonValue principal = JSON.read(f.toString()).get("principal");
            return principal != null && principal.isString()
                    && !principal.getAsString().value().isEmpty()
                    ? principal.getAsString().value() : null;
        } catch (RuntimeException e) { // JsonParseException, or the file vanished (revoked)
            _log.warning("unreadable key file " + f + ": " + e);
            return null;
        }
    }

    /** Same function as in the Wunderfacts account service ({@code KeyStore}, {@code Credits}). */
    static String sha256Hex(String s) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xf, 16))
                   .append(Character.forDigit(b & 0xf, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A servlet in {@link #FREE}. */
    static boolean isFree(HttpServletRequest req) {
        HttpServletMapping m = req.getHttpServletMapping();
        return m != null && FREE.containsKey(m.getServletName());
    }

    /**
     * A request for a file packaged in the webapp, which is not counted: it falls
     * through to the catch-all mapping ({@link MappingMatch#DEFAULT}) and its path
     * is a file, not a directory, not under {@code /WEB-INF} or {@code /META-INF}.
     * {@code /} is CONTEXT_ROOT and stays counted. Copied from
     * linked-gebaeudemodell (no MultiViews here).
     */
    static boolean isStaticFile(ServletContext ctx, HttpServletRequest req) {
        if (ctx == null) {
            return false;
        }
        HttpServletMapping m = req.getHttpServletMapping();
        if (m == null || m.getMappingMatch() != MappingMatch.DEFAULT) {
            return false;
        }
        String uri = req.getRequestURI();
        String context = req.getContextPath() == null ? "" : req.getContextPath();
        if (uri == null || !uri.startsWith(context)) {
            return false;
        }
        String p = uri.substring(context.length());
        if (p.isEmpty() || p.endsWith("/") || p.contains("/../") || p.contains("//")
                || p.toUpperCase(Locale.ROOT).startsWith("/WEB-INF")
                || p.toUpperCase(Locale.ROOT).startsWith("/META-INF")) {
            return false;
        }
        try {
            if (ctx.getResource(p) != null) {
                // a file, not a directory (asked with or without its trailing slash). For a
                // file Tomcat answers null and Jetty an empty set: only a non-empty listing
                // is a directory.
                return isEmpty(ctx.getResourcePaths(p)) && isEmpty(ctx.getResourcePaths(p + "/"));
            }
        } catch (MalformedURLException e) {
            _log.warning("static-file check failed for '" + p + "', counted: " + e);
        }
        return false;
    }

    private static boolean isEmpty(Set<String> paths) {
        return paths == null || paths.isEmpty();
    }

    static String bearerToken(String authHeader) {
        if (authHeader == null || !authHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return null;
        }
        String token = authHeader.substring(7).trim();
        return token.isEmpty() ? null : token;
    }

    static String clientIp(HttpServletRequest req) {
        String xff = lastForwarded(req.getHeader("X-Forwarded-For"));
        return xff != null ? xff : req.getRemoteAddr();
    }

    /**
     * The last value of a comma-separated forwarding header: the one the nearest
     * proxy appended. Earlier values come from the client and are spoofable.
     */
    static String lastForwarded(String header) {
        if (header == null) {
            return null;
        }
        String v = header.substring(header.lastIndexOf(',') + 1).trim();
        return v.isEmpty() ? null : v;
    }

    /**
     * A request that genuinely originated on this machine.
     *
     * <p>Exempted so a local smoke run does not trip the limiter halfway and
     * report throttling as breakage. Every suite in this family is longer than
     * one window.
     *
     * <p><strong>Loopback is deliberately NOT in {@link #isExempt}.</strong>
     * That
     * set is tested against the client IP, which prefers
     * {@code X-Forwarded-For}
     * — a header anybody may send. Putting 127.0.0.1 there would let a request
     * from the internet claim the exemption by writing one line of its own
     * headers. The test here is narrower and unspoofable from outside: the
     * connection's own peer address is loopback AND there is no forwarding
     * header at all. Behind a reverse proxy every request carries one, so this
     * can never
     * exempt public traffic.
     */
    static boolean isLoopbackRequest(HttpServletRequest req) {
        if (req.getHeader("X-Forwarded-For") != null
                || req.getHeader("X-Real-IP") != null) {
            return false;
        }
        try {
            return java.net.InetAddress.getByName(req.getRemoteAddr())
                    .isLoopbackAddress();
        } catch (java.net.UnknownHostException e) {
            return false;
        }
    }

    static boolean isExempt(String ip) {
        try {
            byte[] addr = InetAddress.getByName(ip).getAddress();
            if (addr.length == 4) {
                return inSubnet(addr, FAU4_NET, FAU4_PREFIX) ||
                       inSubnet(addr, FRAUNHOFER4_NET, FRAUNHOFER4_PREFIX) ||
                       inSubnet(addr, LOCAL4_NET, LOCAL4_PREFIX);
            }
            if (addr.length == 16) {
                return inSubnet(addr, FAU6_NET, FAU6_PREFIX) ||
                       inSubnet(addr, LOCAL6_NET, LOCAL6_PREFIX) ||
                       inSubnet(addr, LOCAL6_LINK_NET, LOCAL6_LINK_PREFIX);
            }
        } catch (Exception e) {
            _log.log(Level.WARNING, "client address not parseable, counted: " + ip + " (" + e + ")");
        }
        return false;
    }

    private static boolean inSubnet(byte[] addr, byte[] net, int prefix) {
        BigInteger a = new BigInteger(1, addr);
        BigInteger n = new BigInteger(1, net);
        int bits = addr.length * 8;
        BigInteger mask = BigInteger.ONE.shiftLeft(bits - prefix).subtract(BigInteger.ONE).not();
        return a.and(mask).equals(n.and(mask));
    }
}
