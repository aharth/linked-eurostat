package com.ontologycentral.estatwrap.webapp;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.ontologycentral.estatwrap.DataFilter;
import com.ontologycentral.estatwrap.HttpClientUtil;
import com.ontologycentral.estatwrap.UrlBuilder;
import com.ontologycentral.estatwrap.convert.Comext;
import com.ontologycentral.estatwrap.convert.Sdmx;
import com.ontologycentral.estatwrap.convert.Sdmx.Codelist;
import com.ontologycentral.estatwrap.convert.Sdmx.Dataflow;
import com.ontologycentral.estatwrap.convert.Sdmx.Dimension;
import com.ontologycentral.estatwrap.convert.Sdmx.Structure;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * {@code /comext/da/{dataset}}, {@code /comext/ds/{dataset}} and {@code /comext/cl/{codelist}}:
 * Eurostat Comext as Turtle ({@link Comext}). Dataflows, structures and code lists are kept a
 * day; the product code list is 24 MB upstream, so the first document that uses it waits for it.
 */
@SuppressWarnings("serial")
public class ComextServlet extends HttpServlet {
    private static final Logger _log = Logger.getLogger(ComextServlet.class.getName());

    static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]*");
    static final String TURTLE = "text/turtle;charset=utf-8";

    /** An upstream answer other than 200, carried to the client with its status. */
    static final class UpstreamException extends IOException {
        final int status;

        UpstreamException(int status, String msg) {
            super(msg);
            this.status = status;
        }
    }

    private static final Cache<String, Dataflow> FLOWS = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofDays(1)).maximumSize(100).build();
    private static final Cache<String, Structure> STRUCTURES = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofDays(1)).maximumSize(100).build();
    private static final Cache<String, Codelist> CODELISTS = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofDays(1)).maximumSize(30).build();

    @Override
    public void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String path = req.getPathInfo();
        String[] parts = path == null ? new String[0] : path.split("/", -1);
        // "/da/DS-045409" → ["", "da", "DS-045409"]
        if (parts.length != 3 || !ID.matcher(parts[2]).matches()) {
            ServletUtil.sendError(resp, 404, "Comext documents are comext/da/{dataset},"
                    + " comext/ds/{dataset} and comext/cl/{codelist}");
            return;
        }
        String id = parts[2];
        try {
            switch (parts[1]) {
                case "da" -> data(req, resp, id);
                case "ds" -> structure(resp, id);
                case "cl" -> codelist(resp, id);
                default -> ServletUtil.sendError(resp, 404, "Comext documents are comext/da/{dataset},"
                        + " comext/ds/{dataset} and comext/cl/{codelist}");
            }
        } catch (UpstreamException e) {
            _log.warning(req.getRequestURI() + ": " + e.getMessage());
            ServletUtil.sendError(resp, e.status, e.getMessage());
        } catch (IOException | RuntimeException e) {
            _log.warning(req.getRequestURI() + ": " + e);
            ServletUtil.sendError(resp, 502, "Comext: " + e.getMessage());
        }
    }

    // ---- upstream

    /** The body of a 200 from Comext, else an {@link UpstreamException} with Eurostat's reason. */
    static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection conn = HttpClientUtil.createConnection(url);
        int code = HttpClientUtil.respond(conn);
        if (code != 200) {
            String fault = DaServlet.upstreamFault(conn);
            // Comext's 400 and 404 are the client's (an unknown code or dataset); anything else
            // is a fault on the way
            int status = code == 400 || code == 404 ? code : 502;
            throw new UpstreamException(status, "Comext answered " + code + " for " + url + ": " + fault);
        }
        return conn;
    }

    private interface Parser<T> {
        T parse(InputStream in) throws IOException;
    }

    private static <T> T load(Cache<String, T> cache, String url, Parser<T> parser) throws IOException {
        try {
            return cache.get(url, u -> {
                try {
                    HttpURLConnection conn = open(u);
                    try (InputStream in = HttpClientUtil.getInputStream(conn)) {
                        return parser.parse(in);
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    static Dataflow dataflow(String id) throws IOException {
        return load(FLOWS, UrlBuilder.buildComextDataflowUrl(id), Sdmx::dataflow);
    }

    static Structure structure(Dataflow f) throws IOException {
        return load(STRUCTURES, UrlBuilder.buildComextDataStructureUrl(f.structureId(), f.structureVersion()),
                Sdmx::structure);
    }

    static Codelist codelist(String id, String version) throws IOException {
        return load(CODELISTS, UrlBuilder.buildComextCodeListUrl(id, version), Sdmx::codelist);
    }

    private static Writer writer(HttpServletResponse resp, String cacheControl) throws IOException {
        resp.setContentType(TURTLE);
        resp.setHeader("Cache-Control", cacheControl);
        return new BufferedWriter(new OutputStreamWriter(resp.getOutputStream(), StandardCharsets.UTF_8));
    }

    // ---- routes

    private void structure(HttpServletResponse resp, String id) throws IOException {
        Dataflow f = dataflow(id);
        Structure s = structure(f);
        Writer w = writer(resp, "max-age=86400");
        Comext.writeStructure(w, f, s,
                UrlBuilder.buildComextDataStructureUrl(f.structureId(), f.structureVersion()), Instant.now());
    }

    private void codelist(HttpServletResponse resp, String segment) throws IOException {
        // the path is lower case, Comext's ids upper case (as /cl/ does it)
        String id = segment.toUpperCase(java.util.Locale.ROOT);
        Codelist cl = codelist(id, null);
        Writer w = writer(resp, "max-age=86400");
        Comext.writeCodelist(w, cl, UrlBuilder.buildComextCodeListUrl(id, null), Instant.now());
    }

    private void data(HttpServletRequest req, HttpServletResponse resp, String id) throws IOException {
        Map<String, String[]> params = new LinkedHashMap<>(req.getParameterMap());
        String[] level = params.remove(Comext.LEVEL);

        Dataflow f = dataflow(id);
        Structure s = structure(f);

        if (params.isEmpty() && level == null) {
            Writer w = writer(resp, "max-age=86400");
            Comext.writeDataset(w, f, s, UrlBuilder.buildComextDataflowUrl(id), Instant.now());
            return;
        }

        DataFilter filter;
        try {
            filter = DataFilter.parse(params);
        } catch (IllegalArgumentException e) {
            ServletUtil.sendError(resp, 400, e.getMessage());
            return;
        }
        String problem = check(s, filter, level);
        if (problem != null) {
            ServletUtil.sendError(resp, 400, problem);
            return;
        }
        Set<Integer> levels = new TreeSet<>();
        if (level != null) {
            for (String l : String.join(",", level).split(",")) {
                levels.add(Integer.parseInt(l));
            }
        }

        // every code list the document describes, before anything is written
        Map<String, Codelist> codelists = new HashMap<>();
        for (Dimension d : s.dimensions()) {
            if (d.coded() && !codelists.containsKey(d.codelistId())) {
                codelists.put(d.codelistId(), codelist(d.codelistId(), d.codelistVersion()));
            }
        }

        String upstream = UrlBuilder.buildComextDataUrl(id, f.version() == null ? "1.0" : f.version(), filter);
        HttpURLConnection conn = open(upstream);
        try (InputStream is = HttpClientUtil.getInputStream(conn);
                BufferedReader in = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String reporter = filter.filters().get(Comext.REPORTER);
            List<String> sel = new ArrayList<>();
            for (Map.Entry<String, String> e : filter.filters().entrySet()) {
                if (!e.getKey().equals(Comext.REPORTER)) {
                    sel.add(e.getKey() + "=" + e.getValue());
                }
            }
            if (!levels.isEmpty()) {
                sel.add(Comext.LEVEL + "=" + String.join(",", level));
            }
            String selection = (reporter == null ? "" : reporter + " ") + String.join(", ", sel);
            // a header without a needed column is refused before the first byte is written
            in.mark(64 * 1024);
            String header = in.readLine();
            Comext.columns(header, s);
            in.reset();
            Writer w = writer(resp, "max-age=3600");
            int n = Comext.writeData(w, f, s, codelists, in, upstream, levels, selection, Instant.now());
            _log.info(req.getRequestURI() + "?" + req.getQueryString() + ": " + n + " observations");
        }
    }

    /**
     * What is wrong with a data query, or null: every name a dimension, one reporter, a partner
     * or product, levels 2, 4, 6 or 8. The first two keep a document to one reporter's trade and
     * a size a browser can read; Comext answers Hungary's 2023 exports of every product to every
     * partner with millions of rows.
     */
    static String check(Structure s, DataFilter filter, String[] level) {
        List<String> names = new ArrayList<>();
        for (Dimension d : s.dimensions()) {
            names.add(d.id());
        }
        for (String n : filter.filters().keySet()) {
            if (s.dimension(n) == null) {
                return n + " is not a dimension of " + s.id() + "; its dimensions are "
                        + String.join(", ", names) + ", and " + Comext.LEVEL + " selects product codes by length";
            }
        }
        if (s.dimension(Comext.REPORTER) != null) {
            String r = filter.filters().get(Comext.REPORTER);
            if (r == null || r.contains(",")) {
                return "name one reporter (reporter=HU)";
            }
        }
        if (s.dimension(Comext.PARTNER) != null && s.dimension(Comext.PRODUCT) != null
                && !filter.filters().containsKey(Comext.PARTNER)
                && !filter.filters().containsKey(Comext.PRODUCT)) {
            return "name a partner (partner=WORLD or partner=DE,AT) or a product (product=TOTAL or product=8703)";
        }
        if (level != null) {
            if (s.dimension(Comext.PRODUCT) == null) {
                return s.id() + " has no product dimension to select a level of";
            }
            if (!String.join(",", level).matches("[2468](,[2468])*")) {
                return "level takes 2, 4, 6 or 8, comma-separated: " + String.join(",", level);
            }
        }
        return null;
    }
}
