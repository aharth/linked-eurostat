package com.ontologycentral.estatwrap.webapp;

import com.ontologycentral.estatwrap.DataFilter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.RDFWriterI;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFParser;

/**
 * {@code /index}, {@code /index.ttl}, {@code /index.rdf}: the wrapper ({@code #estatwrap}, which
 * every document is attributed to), its catalog and datasets, and their search templates, from
 * {@code index.ttl} on the classpath. Never calls Eurostat.
 *
 * <p>Both forms are made once, at startup: Jena labels blank nodes anew each time, so an ETag
 * over a fresh rendering would never match.
 */
@SuppressWarnings("serial")
public class IndexServlet extends HttpServlet {

    /** Stands in for the document's address while in Jena; never in the output. */
    private static final String BASE = "http://estatwrap.invalid/root/index";

    /**
     * What the RDF/XML is written relative to: a neighbour, so that {@code index#estatwrap} is
     * written out. Against {@link #BASE} Jena writes {@code rdf:ID="estatwrap"}, which read from
     * {@code /index.rdf} is {@code index.rdf#estatwrap}.
     */
    private static final String NEIGHBOUR = "http://estatwrap.invalid/root/doc";

    /** A document as sent, and its ETag. */
    record Form(byte[] body, String etag) {
    }

    private Form turtle;
    private Form rdfXml;

    @Override
    public void init() throws ServletException {
        try {
            byte[] ttl = turtle();
            turtle = form(ttl);
            rdfXml = form(rdfXml(ttl));
        } catch (IOException | RuntimeException e) {
            throw new ServletException("cannot read index.ttl: " + e.getMessage(), e);
        }
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String path = req.getServletPath();
        String suffix = suffix(path, req.getHeader("Accept"));
        resp.setHeader("Vary", "Accept");
        if (suffix == null) {
            ServletUtil.sendError(resp, HttpServletResponse.SC_NOT_ACCEPTABLE,
                    "Not acceptable. This resource has: text/turtle (.ttl), application/rdf+xml (.rdf)");
            return;
        }
        if (path.equals("/index")) {
            resp.setHeader("Content-Location", "index." + suffix);
        }
        if ("ttl".equals(suffix)) {
            send(req, resp, turtle, "text/turtle;charset=utf-8");
        } else {
            send(req, resp, rdfXml, "application/rdf+xml");
        }
    }

    /** Sends a description document: five minutes' caching, an ETag, 304 when it matches. */
    static void send(HttpServletRequest req, HttpServletResponse resp, Form f, String type) throws IOException {
        resp.setHeader("Cache-Control", "public, max-age=300");
        resp.setHeader("ETag", f.etag());
        if (matches(req.getHeader("If-None-Match"), f.etag())) {
            resp.setStatus(HttpServletResponse.SC_NOT_MODIFIED);
            return;
        }
        resp.setContentType(type);
        resp.setContentLength(f.body().length);
        resp.getOutputStream().write(f.body());
    }

    /** {@code ttl} (also on a tie or with no preference), {@code rdf}, or {@code null} for a 406. */
    static String suffix(String path, String accept) {
        if (path.endsWith(".ttl")) {
            return "ttl";
        }
        if (path.endsWith(".rdf")) {
            return "rdf";
        }
        if (accept == null || accept.isBlank()) {
            return "ttl";
        }
        double ttl = ServletUtil.q(accept, "text", "turtle");
        double rdf = ServletUtil.q(accept, "application", "rdf+xml");
        if (ttl <= 0 && rdf <= 0) {
            return null;
        }
        return rdf > ttl ? "rdf" : "ttl";
    }

    /** Whether {@code If-None-Match} names the ETag; weak ones too (a proxy that gzips weakens it). */
    static boolean matches(String ifNoneMatch, String etag) {
        if (ifNoneMatch == null) {
            return false;
        }
        for (String t : ifNoneMatch.split(",")) {
            String tag = t.trim();
            if (tag.equals("*") || tag.equals(etag) || tag.equals("W/" + etag)) {
                return true;
            }
        }
        return false;
    }

    /** {@code index.ttl} with the filter patterns {@link DataFilter} enforces. */
    static byte[] turtle() throws IOException {
        try (InputStream in = IndexServlet.class.getResourceAsStream("/index.ttl")) {
            if (in == null) {
                throw new IOException("not on the classpath");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .replace("@CODE@", escape(DataFilter.CODE_PATTERN))
                    .replace("@TIME@", escape(DataFilter.TIME_PATTERN))
                    .getBytes(StandardCharsets.UTF_8);
        }
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** The same triples as RDF/XML, the wrapper's URIs still relative, no {@code xml:base}. */
    static byte[] rdfXml(byte[] ttl) {
        Model m = ModelFactory.createDefaultModel();
        RDFParser.create().source(new ByteArrayInputStream(ttl)).lang(Lang.TURTLE).base(BASE).parse(m);
        RDFWriterI w = m.getWriter("RDF/XML");
        w.setProperty("relativeURIs", "relative,parent");
        w.setProperty("showXmlDeclaration", "true");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        w.write(m, out, NEIGHBOUR);
        return out.toByteArray();
    }

    static Form form(byte[] body) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(body);
            return new Form(body, "\"" + HexFormat.of().formatHex(hash, 0, 12) + "\"");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 missing", e);
        }
    }
}
