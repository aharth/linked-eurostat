package com.ontologycentral.estatwrap.webapp;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.ontologycentral.estatwrap.HttpClientUtil;
import com.ontologycentral.estatwrap.UrlBuilder;
import com.ontologycentral.estatwrap.convert.Ds;
import com.ontologycentral.estatwrap.convert.RelativeTurtle;
import com.ontologycentral.estatwrap.convert.ToC;
import com.ontologycentral.estatwrap.convert.UsedCodes;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Logger;
import javax.xml.transform.Templates;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.dom.DOMSource;

@SuppressWarnings("serial")
public class DsServlet extends HttpServlet {
    Logger _log = Logger.getLogger(this.getClass().getName());

    /** How long the structure waits for the codes the dataset uses before it is served without. */
    private static final long CODES_SECONDS = 10;

    private static final Cache<String, UsedCodes> USED = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofHours(1)).maximumSize(200).build();

    private ExecutorService pool;

    @Override
    public void init() {
        pool = Executors.newFixedThreadPool(8, r -> {
            Thread t = new Thread(r, "ds-codes");
            t.setDaemon(true);
            return t;
        });
    }

    @Override
    public void destroy() {
        pool.shutdownNow();
    }

    private interface Parser<T> {
        T parse(InputStream in) throws IOException;
    }

    private static <T> T fetch(String url, Parser<T> parser) throws IOException {
        try (InputStream in = HttpClientUtil.getInputStream(HttpClientUtil.connectOk(url))) {
            return parser.parse(in);
        }
    }

    /** The result, or null after logging why there is none by {@code deadline}. */
    private <T> T await(Future<T> f, long deadline, String what) {
        try {
            return f.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            _log.warning(what + ": interrupted");
        } catch (ExecutionException e) {
            _log.warning(what + ": " + e.getCause());
        } catch (TimeoutException e) {
            f.cancel(true);
            _log.warning(what + ": not there within " + CODES_SECONDS + " s");
        }
        return null;
    }

    public void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        OutputStream os = resp.getOutputStream();

        String id = req.getRequestURI();
        int dsIndex = id.indexOf("/ds/");
        if (dsIndex == -1) {
            ServletUtil.sendError(resp, HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        id = id.substring(dsIndex + "/ds/".length());

        String urlString = UrlBuilder.buildDataStructureUrl(id);
        URL url = new URL(urlString);

        ServletContext ctx = getServletContext();
        Templates templates = (Templates) ctx.getAttribute(Listener.DS_T);

        boolean turtle = ServletUtil.prefersTurtle(req.getHeader("Accept"));
        resp.setContentType(turtle ? "text/turtle;charset=utf-8" : "application/rdf+xml");
        resp.addHeader("Vary", "Accept");
        // 1 day
        resp.setHeader("Cache-Control", "max-age=86400");

        try {
            Ds ds = new Ds();
            Transformer transformer = templates.newTransformer();
            @SuppressWarnings("unchecked")
            Map<String, Map<String, String>> titles =
                    (Map<String, Map<String, String>>) ctx.getAttribute(Listener.TITLES);
            ToC.of(titles, id).forEach((language, title) -> transformer.setParameter("title-" + language, title));

            // the codes the dataset uses, fetched while the structure is
            String dataset = id;
            String key = id.toLowerCase(Locale.ROOT);
            UsedCodes used = USED.getIfPresent(key);
            Future<Map<String, List<String>>> codes = null;
            Future<Map<String, Map<String, String>>> names = null;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(CODES_SECONDS);
            if (used == null) {
                codes = pool.submit(() -> fetch(UrlBuilder.buildDataConstraintUrl(dataset), UsedCodes::constraint));
                names = pool.submit(() -> fetch(UrlBuilder.buildUsedCodeListsUrl(dataset), UsedCodes::names));
            }

            HttpURLConnection conn = HttpClientUtil.connect(urlString);

            int responseCode = conn.getResponseCode();
            if (responseCode != 200) {
                ServletUtil.sendError(resp, responseCode);
                return;
            }

            String missing = "";
            if (used == null) {
                Map<String, List<String>> c = await(codes, deadline, id + ": codes in use");
                Map<String, Map<String, String>> n = await(names, deadline, id + ": names of the codes in use");
                if (c == null) {
                    missing = "codes";
                } else {
                    used = new UsedCodes(c, n == null ? Map.of() : n);
                    if (n == null) {
                        missing = "names";
                    } else {
                        USED.put(key, used);
                    }
                }
            }
            if (!missing.isEmpty()) {
                // 10 minutes: the next try may have them
                resp.setHeader("Cache-Control", "max-age=600");
            }
            transformer.setParameter("missing", missing);
            if (used != null) {
                transformer.setParameter("used", new DOMSource(used.toXml()));
            }

            InputStream is = HttpClientUtil.getInputStream(conn);
            String encoding = HttpClientUtil.getEncoding(conn, "UTF-8");

            BufferedReader in = new BufferedReader(new InputStreamReader(is, encoding));

            if (turtle) {
                // rewritten only once the conversion is complete, so a failure is still a 500
                ByteArrayOutputStream rdfXml = new ByteArrayOutputStream();
                ds.convert(in, rdfXml, transformer);
                RelativeTurtle.write(rdfXml.toByteArray(), os);
            } else {
                ds.convert(in, os, transformer);
            }
        } catch (TransformerException e) {
            e.printStackTrace();
            ServletUtil.sendError(resp, 500, e.getMessage());
            return;
        } catch (IOException e) {
            ServletUtil.sendError(resp, 500, "Error processing data structure for " + id + ": " + e.getMessage());
            e.printStackTrace();
            return;
        } catch (RuntimeException e) {
            ServletUtil.sendError(resp, 500, "Error processing data structure for " + id + ": " + e.getMessage());
            e.printStackTrace();
            return;
        }

        os.close();
    }
}