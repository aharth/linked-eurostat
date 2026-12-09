package com.ontologycentral.estatwrap.webapp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletMapping;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.MappingMatch;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Subnet exemption and API key logic of the per-IP rate limit. */
public class RateLimitFilterTest {

    @Test
    public void localIpv4RangeIsExempt() {
        assertTrue(RateLimitFilter.isExempt("192.168.0.1"));
        assertTrue(RateLimitFilter.isExempt("192.168.255.255"));
    }

    @Test
    public void fauRangesAreExempt() {
        assertTrue(RateLimitFilter.isExempt("131.188.0.1"));
        assertTrue(RateLimitFilter.isExempt("2001:638:a000::1"));
        assertTrue(RateLimitFilter.isExempt("2001:638:a000:ffff::1"));
    }

    @Test
    public void fraunhoferRangeIsExempt() {
        assertTrue(RateLimitFilter.isExempt("192.44.12.1"));
        assertFalse(RateLimitFilter.isExempt("192.44.13.1"));
    }

    @Test
    public void localIpv6RangesAreExempt() {
        assertTrue(RateLimitFilter.isExempt("fc00::1"));
        assertTrue(RateLimitFilter.isExempt("fd12:3456:789a::1"));
        assertTrue(RateLimitFilter.isExempt("fe80::1"));
    }

    @Test
    public void publicAddressesAreNotExempt() {
        assertFalse(RateLimitFilter.isExempt("8.8.8.8"));
        assertFalse(RateLimitFilter.isExempt("192.169.0.1"));
        assertFalse(RateLimitFilter.isExempt("131.189.0.1"));
        assertFalse(RateLimitFilter.isExempt("2001:638:a001::1"));
    }

    @Test
    public void garbageInputIsNotExempt() {
        assertFalse(RateLimitFilter.isExempt("not-an-ip !!"));
        assertFalse(RateLimitFilter.isExempt(""));
    }

    @Test
    public void parseKeysSplitsAndTrims() {
        assertEquals(Set.of("abc", "def"), RateLimitFilter.parseKeys(" abc , def "));
        assertEquals(Set.of("abc"), RateLimitFilter.parseKeys("abc,,"));
        assertEquals(Set.of(), RateLimitFilter.parseKeys(null));
        assertEquals(Set.of(), RateLimitFilter.parseKeys("  "));
    }

    @Test
    public void bearerTokenExtraction() {
        assertEquals("abc123", RateLimitFilter.bearerToken("Bearer abc123"));
        assertEquals("abc123", RateLimitFilter.bearerToken("bearer abc123"));
        assertNull(RateLimitFilter.bearerToken(null));
        assertNull(RateLimitFilter.bearerToken("Bearer "));
        assertNull(RateLimitFilter.bearerToken("Basic abc123"));
        assertNull(RateLimitFilter.bearerToken("abc123"));
    }

    @Test
    public void lastForwardedTakesTheNearestProxysValue() {
        assertEquals("9.9.9.9", RateLimitFilter.lastForwarded("1.2.3.4, 9.9.9.9"));
        assertEquals("9.9.9.9", RateLimitFilter.lastForwarded("9.9.9.9"));
        assertNull(RateLimitFilter.lastForwarded("1.2.3.4, "));
        assertNull(RateLimitFilter.lastForwarded(null));
    }

    @Test
    public void retryAfterRoundsUp() {
        assertEquals(1, RateLimitFilter.retryAfterSeconds(0));
        assertEquals(1, RateLimitFilter.retryAfterSeconds(1));
        assertEquals(2, RateLimitFilter.retryAfterSeconds(1_000_000_001L));
    }

    /** What one call of doFilter answered: the status (200 when passed on) and headers. */
    private static final class Outcome {
        int status = 200;
        final Map<String, String> headers = new HashMap<>();
    }

    private static Outcome call(RateLimitFilter f, String servlet, String query, String xff) throws Exception {
        return call(f, servlet, query, xff, null);
    }

    private static Outcome call(RateLimitFilter f, String servlet, String query, String xff, String key)
            throws Exception {
        Outcome out = new Outcome();
        HttpServletMapping mapping = (HttpServletMapping) Proxy.newProxyInstance(
                RateLimitFilterTest.class.getClassLoader(), new Class<?>[] {HttpServletMapping.class},
                (p, m, a) -> switch (m.getName()) {
                    case "getServletName" -> servlet;
                    case "getMappingMatch" -> MappingMatch.EXACT;
                    default -> null;
                });
        HttpServletRequest req = (HttpServletRequest) Proxy.newProxyInstance(
                RateLimitFilterTest.class.getClassLoader(), new Class<?>[] {HttpServletRequest.class},
                (p, m, a) -> switch (m.getName()) {
                    case "getHttpServletMapping" -> mapping;
                    case "getParameter" -> "query".equals(a[0]) ? query : null;
                    case "getHeader" -> "X-Forwarded-For".equals(a[0]) ? xff
                            : "Authorization".equals(a[0]) && key != null ? "Bearer " + key : null;
                    case "getRemoteAddr" -> "127.0.0.1";
                    default -> null;
                });
        ServletOutputStream os = new ServletOutputStream() {
            @Override public void write(int b) { }
            @Override public boolean isReady() { return true; }
            @Override public void setWriteListener(WriteListener l) { }
        };
        HttpServletResponse resp = (HttpServletResponse) Proxy.newProxyInstance(
                RateLimitFilterTest.class.getClassLoader(), new Class<?>[] {HttpServletResponse.class},
                (p, m, a) -> switch (m.getName()) {
                    case "isCommitted" -> false;
                    case "setStatus" -> { out.status = (Integer) a[0]; yield null; }
                    case "setHeader" -> { out.headers.put((String) a[0], (String) a[1]); yield null; }
                    case "getOutputStream" -> os;
                    default -> null;
                });
        FilterChain chain = (rq, rs) -> { };
        f.doFilter(req, resp, chain);
        return out;
    }

    @Test
    public void twentySparqlQueriesPerDayThen429WithRetryAfter() throws Exception {
        RateLimitFilter f = new RateLimitFilter();
        for (int i = 0; i < RateLimitFilter.SPARQL_QUERIES; i++) {
            assertEquals("query " + (i + 1), 200, call(f, "sparql", "ASK {}", "8.8.8.8").status);
        }
        Outcome refused = call(f, "sparql", "ASK {}", "8.8.8.8");
        assertEquals(429, refused.status);
        long wait = Long.parseLong(refused.headers.get("Retry-After"));
        long perToken = RateLimitFilter.SPARQL_WINDOW.toSeconds() / RateLimitFilter.SPARQL_QUERIES;
        assertTrue("Retry-After " + wait, wait > perToken - 60 && wait <= perToken);

        // the form is not a query, and other routes still have their own budget
        assertEquals(200, call(f, "sparql", null, "8.8.8.8").status);
        assertEquals(200, call(f, "da", null, "8.8.8.8").status);
        // another address has its own
        assertEquals(200, call(f, "sparql", "ASK {}", "8.8.4.4").status);
    }

    @Test
    public void forgedForwardedForBuysNoFreshBudgetAndNoExemption() throws Exception {
        RateLimitFilter f = new RateLimitFilter();
        for (int i = 0; i < RateLimitFilter.SPARQL_QUERIES; i++) {
            // a fresh forged first value every time, the proxy's own last value the same
            assertEquals(200, call(f, "sparql", "ASK {}", "10.0.0." + i + ", 8.8.8.8").status);
        }
        assertEquals(429, call(f, "sparql", "ASK {}", "131.188.0.1, 8.8.8.8").status);
    }

    @Test
    public void general429CarriesRetryAfter() throws Exception {
        RateLimitFilter f = new RateLimitFilter();
        for (int i = 0; i < 50; i++) {
            assertEquals(200, call(f, "da", null, "8.8.8.8").status);
        }
        Outcome refused = call(f, "da", null, "8.8.8.8");
        assertEquals(429, refused.status);
        long wait = Long.parseLong(refused.headers.get("Retry-After"));
        assertTrue("Retry-After " + wait, wait >= 1 && wait <= 12);
    }

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void selfIssuedKeyIsFoundByItsHash() throws Exception {
        Path dir = tmp.getRoot().toPath();
        Files.writeString(dir.resolve(RateLimitFilter.sha256Hex("k3y_ok") + ".json"),
                "{\"principal\": \"https://example.org/me#i\"}", StandardCharsets.UTF_8);
        Files.writeString(dir.resolve(RateLimitFilter.sha256Hex("noprincipal") + ".json"),
                "{}", StandardCharsets.UTF_8);
        assertEquals("https://example.org/me#i", RateLimitFilter.keyPrincipal(dir, "k3y_ok"));
        assertNull(RateLimitFilter.keyPrincipal(dir, "noprincipal"));
        assertNull(RateLimitFilter.keyPrincipal(dir, "unknown"));
        assertNull(RateLimitFilter.keyPrincipal(dir, "../k3y_ok"));
        assertNull(RateLimitFilter.keyPrincipal(null, "k3y_ok"));
        assertNull(RateLimitFilter.keyPrincipal(dir, null));
    }

    @Test
    public void sha256HexMatchesTheAccountService() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                RateLimitFilter.sha256Hex("abc"));
    }

    @Test
    public void statusIsNotCounted() throws Exception {
        RateLimitFilter f = new RateLimitFilter();
        for (int i = 0; i < 60; i++) {
            assertEquals(200, call(f, "status", null, "8.8.8.8").status);
        }
        assertEquals(200, call(f, "da", null, "8.8.8.8").status);
    }

    private static HttpServletRequest fileRequest(String uri, MappingMatch match) {
        HttpServletMapping mapping = (HttpServletMapping) Proxy.newProxyInstance(
                RateLimitFilterTest.class.getClassLoader(), new Class<?>[] {HttpServletMapping.class},
                (p, m, a) -> switch (m.getName()) {
                    case "getServletName" -> "default";
                    case "getMappingMatch" -> match;
                    default -> null;
                });
        return (HttpServletRequest) Proxy.newProxyInstance(
                RateLimitFilterTest.class.getClassLoader(), new Class<?>[] {HttpServletRequest.class},
                (p, m, a) -> switch (m.getName()) {
                    case "getHttpServletMapping" -> mapping;
                    case "getRequestURI" -> "/estat" + uri;
                    case "getContextPath" -> "/estat";
                    default -> null;
                });
    }

    /** A webapp holding the file /index.html and the directory /js/ with /js/app.js. */
    private static ServletContext webapp() {
        return (ServletContext) Proxy.newProxyInstance(
                RateLimitFilterTest.class.getClassLoader(), new Class<?>[] {ServletContext.class},
                (p, m, a) -> switch (m.getName()) {
                    case "getResource" -> switch ((String) a[0]) {
                        case "/index.html", "/js", "/js/", "/js/app.js", "/WEB-INF/web.xml" ->
                                new URL("file:/x" + a[0]);
                        default -> null;
                    };
                    case "getResourcePaths" -> switch ((String) a[0]) {
                        case "/js", "/js/" -> Set.of("/js/app.js");
                        default -> null;
                    };
                    default -> null;
                });
    }

    @Test
    public void packagedFilesAreFreeEverythingElseCounted() {
        ServletContext ctx = webapp();
        assertTrue(RateLimitFilter.isStaticFile(ctx, fileRequest("/index.html", MappingMatch.DEFAULT)));
        assertTrue(RateLimitFilter.isStaticFile(ctx, fileRequest("/js/app.js", MappingMatch.DEFAULT)));
        assertFalse(RateLimitFilter.isStaticFile(ctx, fileRequest("/js", MappingMatch.DEFAULT)));
        assertFalse(RateLimitFilter.isStaticFile(ctx, fileRequest("/js/", MappingMatch.DEFAULT)));
        assertFalse(RateLimitFilter.isStaticFile(ctx, fileRequest("/WEB-INF/web.xml", MappingMatch.DEFAULT)));
        assertFalse(RateLimitFilter.isStaticFile(ctx, fileRequest("/no-such-file", MappingMatch.DEFAULT)));
        assertFalse(RateLimitFilter.isStaticFile(ctx, fileRequest("/", MappingMatch.CONTEXT_ROOT)));
        // a servlet route over a same-named file stays counted
        assertFalse(RateLimitFilter.isStaticFile(ctx, fileRequest("/index.html", MappingMatch.EXACT)));
        assertFalse(RateLimitFilter.isStaticFile(null, fileRequest("/index.html", MappingMatch.DEFAULT)));
    }

    @Test
    public void webXmlMapsTheLimiterOnEverythingAndDeclaresEveryFreeServlet() throws Exception {
        String web = Files.readString(Paths.get("src/main/webapp/WEB-INF/web.xml"), StandardCharsets.UTF_8);
        assertTrue(web.matches("(?s).*<filter-name>ratelimit</filter-name>\\s*<url-pattern>/\\*</url-pattern>.*"));
        for (String name : RateLimitFilter.FREE.keySet()) {
            assertTrue(name, web.contains("<servlet-name>" + name + "</servlet-name>"));
        }
        // CORS first, so preflights spend no budget
        int cors = web.indexOf("<filter-name>cors</filter-name>\n    <url-pattern>");
        int limit = web.indexOf("<filter-name>ratelimit</filter-name>\n    <url-pattern>");
        assertTrue(cors >= 0 && limit >= 0 && cors < limit);
    }

    /** A filter initialised with a keys directory holding two self-issued keys, and static key "static1". */
    private RateLimitFilter keyedFilter() throws Exception {
        Path dir = tmp.newFolder("keys").toPath();
        for (String k : new String[] {"alpha", "beta"}) {
            Files.writeString(dir.resolve(RateLimitFilter.sha256Hex(k) + ".json"),
                    "{\"principal\": \"https://example.org/" + k + "#i\"}", StandardCharsets.UTF_8);
        }
        ServletContext ctx = (ServletContext) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {ServletContext.class},
                (p, m, a) -> "getInitParameter".equals(m.getName())
                        ? switch ((String) a[0]) {
                            case "keys-dir" -> dir.toString();
                            case "api-keys" -> "static1";
                            default -> null;
                        }
                        : null);
        FilterConfig cfg = (FilterConfig) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {FilterConfig.class},
                (p, m, a) -> "getServletContext".equals(m.getName()) ? ctx : null);
        RateLimitFilter f = new RateLimitFilter();
        f.init(cfg);
        return f;
    }

    @Test
    public void selfIssuedKeyGets500SparqlQueriesPerDayPerKey() throws Exception {
        RateLimitFilter f = keyedFilter();
        for (int i = 0; i < RateLimitFilter.KEY_SPARQL_QUERIES; i++) {
            // from one address, far past both per-address limits
            assertEquals("query " + (i + 1), 200, call(f, "sparql", "ASK {}", "8.8.8.8", "alpha").status);
        }
        Outcome refused = call(f, "sparql", "ASK {}", "8.8.8.8", "alpha");
        assertEquals(429, refused.status);
        long wait = Long.parseLong(refused.headers.get("Retry-After"));
        long perToken = (RateLimitFilter.SPARQL_WINDOW.toSeconds() + RateLimitFilter.KEY_SPARQL_QUERIES - 1)
                / RateLimitFilter.KEY_SPARQL_QUERIES; // 172.8 s, rounded up
        assertTrue("Retry-After " + wait, wait > perToken - 10 && wait <= perToken);

        // the same key from another address is the same count
        assertEquals(429, call(f, "sparql", "ASK {}", "8.8.4.4", "alpha").status);
        // other routes are not limited for the key
        for (int i = 0; i < 60; i++) {
            assertEquals(200, call(f, "da", null, "8.8.8.8", "alpha").status);
        }
        // another key has its own count
        assertEquals(200, call(f, "sparql", "ASK {}", "8.8.8.8", "beta").status);
    }

    @Test
    public void staticKeyAndUnknownKey() throws Exception {
        RateLimitFilter f = keyedFilter();
        for (int i = 0; i < RateLimitFilter.KEY_SPARQL_QUERIES + 10; i++) {
            assertEquals(200, call(f, "sparql", "ASK {}", "8.8.8.8", "static1").status);
        }
        // an unknown key counts as no key: the per-address limit applies
        for (int i = 0; i < RateLimitFilter.SPARQL_QUERIES; i++) {
            assertEquals(200, call(f, "sparql", "ASK {}", "9.9.9.9", "nope").status);
        }
        assertEquals(429, call(f, "sparql", "ASK {}", "9.9.9.9", "nope").status);
    }
}
