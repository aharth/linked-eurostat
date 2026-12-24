package com.ontologycentral.estatwrap.webapp;

import com.ontologycentral.estatwrap.BuildInfo;
import jakarta.servlet.ServletRegistration;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.apache.jena.atlas.json.JsonArray;
import org.apache.jena.atlas.json.JsonObject;

/**
 * {@code /routes}, {@code /routes.json}, {@code /routes.ttl}: the deployed routes, read from this
 * webapp's own servlet mappings, so none can be forgotten. What a mapping does not say (the path's
 * variables, media types, parameters) is in {@link #ABOUT}; {@code RoutesServletTest} fails when a
 * route in web.xml is not described there. Never calls Eurostat.
 *
 * <p>The family's shape ({@code name}, {@code formats}, {@code params}), plus {@code path},
 * {@code types} and {@code method}: most routes here have no format suffix, and {@code formats}
 * lists only suffixes that work.
 */
@SuppressWarnings("serial")
public class RoutesServlet extends HttpServlet {

    private static final Set<String> SUFFIXES = Set.of("ttl", "nt", "rdf", "jsonld", "json", "html");

    private static final String TURTLE = "text/turtle";
    private static final String RDFXML = "application/rdf+xml";
    private static final String HTML = "text/html";
    private static final String JSON = "application/json";

    /** What a mapping does not say. {@code method} is GET but for the old timeline. */
    record About(String path, String method, List<String> types, List<String> params) {
        About(String path, List<String> types, String... params) {
            this(path, "GET", types, List.of(params));
        }
    }

    /** By mapping, without {@code /*} and suffix; {@code comext} is one mapping but three routes. */
    static final Map<String, List<About>> ABOUT = Map.ofEntries(
            // the filters are the dataset's dimensions: each document has them as hydra:search
            Map.entry("da", List.of(new About("da/{id}", List.of(TURTLE)))),
            Map.entry("ds", List.of(new About("ds/{id}", List.of(RDFXML, TURTLE)))),
            Map.entry("df", List.of(new About("df/{id}", List.of(RDFXML)))),
            Map.entry("dc", List.of(new About("dc/{id}", List.of(RDFXML)))),
            Map.entry("cs", List.of(new About("cs/{id}", List.of(RDFXML)))),
            Map.entry("cl", List.of(new About("cl/{id}", List.of(RDFXML, TURTLE)))),
            Map.entry("comext", List.of(
                    new About("comext/da/{id}", List.of(TURTLE), "reporter", "partner", "product", "flow",
                            "freq", "indicators", "TIME_PERIOD", "level"),
                    new About("comext/ds/{id}", List.of(TURTLE)),
                    new About("comext/cl/{id}", List.of(TURTLE)))),
            Map.entry("id", List.of(new About("id/{id}", List.of(HTML, RDFXML)))),
            Map.entry("page", List.of(new About("page/{id}", List.of(HTML)))),
            Map.entry("toc", List.of(new About("toc", List.of(HTML, RDFXML)))),
            Map.entry("codelists", List.of(new About("codelists", List.of(HTML, RDFXML)))),
            Map.entry("feed", List.of(new About("feed", List.of(RDFXML)))),
            Map.entry("index", List.of(new About("index", List.of(TURTLE, RDFXML)))),
            Map.entry("search", List.of(new About("search", List.of(TURTLE), "q", "offset", "count"))),
            Map.entry("routes", List.of(new About("routes", List.of(JSON, TURTLE)))),
            Map.entry("status", List.of(new About("status", List.of(JSON, "text/plain")))),
            Map.entry("sparql", List.of(new About("sparql", List.of(HTML, "application/sparql-results+json",
                    "application/sparql-results+xml", "text/tab-separated-values", TURTLE), "query", "format"))),
            Map.entry("vis/timeline", List.of(
                    new About("vis/timeline", "POST", List.of(HTML), List.of("query")))));

    /** The properties the Turtle uses for what DCAT has no term for; defined in the document itself. */
    static final Map<String, String> TERMS = new TreeMap<>(Map.of(
            "path", "The route's path below the wrapper's root; {id} stands for an identifier.",
            "method", "The HTTP method the route answers.",
            "type", "A media type the route serves.",
            "format", "A suffix that can be added to the route's path to choose a form, such as ttl.",
            "param", "The name of a query parameter the route accepts."));

    /** One route as served; {@code path} is one that answers ({@code toc.html}: there is no {@code /toc}). */
    record Route(String name, String path, String method, Set<String> formats, List<String> types,
            List<String> params) {
    }

    private record Forms(IndexServlet.Form json, IndexServlet.Form turtle) {
    }

    /** Made at the first request: in {@code init} later servlets may not be registered yet. */
    private volatile Forms forms;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String path = req.getServletPath();
        String suffix = suffix(path, req.getHeader("Accept"));
        resp.setHeader("Vary", "Accept");
        if (suffix == null) {
            ServletUtil.sendError(resp, HttpServletResponse.SC_NOT_ACCEPTABLE,
                    "Not acceptable. This resource has: application/json (.json), text/turtle (.ttl)");
            return;
        }
        Forms all = forms;
        if (all == null) {
            Set<String> patterns = new TreeSet<>();
            for (ServletRegistration r : getServletContext().getServletRegistrations().values()) {
                patterns.addAll(r.getMappings());
            }
            List<Route> routes = routes(patterns);
            all = new Forms(IndexServlet.form(json(routes).getBytes(StandardCharsets.UTF_8)),
                    IndexServlet.form(turtle(routes).getBytes(StandardCharsets.UTF_8)));
            forms = all;
        }
        boolean ttl = "ttl".equals(suffix);
        if (path.equals("/routes")) {
            resp.setHeader("Content-Location", "routes." + suffix);
        }
        IndexServlet.send(req, resp, ttl ? all.turtle() : all.json(),
                ttl ? "text/turtle;charset=utf-8" : "application/json;charset=utf-8");
    }

    /** {@code json} (also on a tie or with no preference), {@code ttl}, or {@code null} for a 406. */
    static String suffix(String path, String accept) {
        if (path.endsWith(".json")) {
            return "json";
        }
        if (path.endsWith(".ttl")) {
            return "ttl";
        }
        if (accept == null || accept.isBlank()) {
            return "json";
        }
        double json = ServletUtil.q(accept, "application", "json");
        double ttl = ServletUtil.q(accept, "text", "turtle");
        if (json <= 0 && ttl <= 0) {
            return null;
        }
        return ttl > json ? "ttl" : "json";
    }

    /** The routes behind servlet mappings, by name. The container's own ({@code /}, {@code *.jsp}) are left out. */
    static List<Route> routes(Collection<String> patterns) {
        Map<String, Set<String>> formats = new TreeMap<>();
        Set<String> bare = new TreeSet<>();
        for (String p : patterns) {
            if (!p.startsWith("/") || p.equals("/") || p.equals("/*")) {
                continue;
            }
            String name = p.endsWith("/*") ? p.substring(1, p.length() - 2) : p.substring(1);
            int dot = name.lastIndexOf('.');
            if (dot > 0 && SUFFIXES.contains(name.substring(dot + 1))) {
                formats.computeIfAbsent(name.substring(0, dot), k -> new TreeSet<>()).add(name.substring(dot + 1));
            } else {
                formats.computeIfAbsent(name, k -> new TreeSet<>());
                bare.add(name);
            }
        }
        List<Route> out = new ArrayList<>();
        formats.forEach((name, fmts) -> {
            // a route nobody described is still listed, with what its mapping says
            for (About a : ABOUT.getOrDefault(name, List.of(new About(name, List.of())))) {
                String path = bare.contains(name) ? a.path() : a.path() + "." + fmts.iterator().next();
                out.add(new Route(a.path().replace("/{id}", ""), path, a.method(), fmts, a.types(), a.params()));
            }
        });
        return out;
    }

    static String json(List<Route> routes) {
        JsonArray list = new JsonArray();
        for (Route r : routes) {
            JsonObject o = new JsonObject();
            o.put("name", r.name());
            o.put("path", r.path());
            o.put("method", r.method());
            o.put("formats", array(r.formats()));
            o.put("types", array(r.types()));
            o.put("params", array(r.params()));
            list.add(o);
        }
        JsonObject top = new JsonObject();
        top.put("routes", list);
        return top + "\n";
    }

    private static JsonArray array(Collection<String> values) {
        JsonArray a = new JsonArray();
        values.forEach(a::add);
        return a;
    }

    /** One {@code dcat:DataService} per route; terms as {@code <routes#…>}, right under either name. */
    static String turtle(List<Route> routes) {
        StringBuilder sb = new StringBuilder("""
                @prefix dcat: <http://www.w3.org/ns/dcat#> .
                @prefix dcterms: <http://purl.org/dc/terms/> .
                @prefix prov: <http://www.w3.org/ns/prov#> .
                @prefix rdf: <http://www.w3.org/1999/02/22-rdf-syntax-ns#> .
                @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
                @prefix xsd: <http://www.w3.org/2001/XMLSchema#> .

                <routes>
                    rdfs:label "Linked Eurostat: routes"@en ;
                """);
        sb.append("    prov:generatedAtTime \"").append(BuildInfo.getBuildTimestamp()).append("\"^^xsd:dateTime ;\n");
        sb.append("    prov:wasAttributedTo <index#estatwrap> .\n");
        TERMS.forEach((term, comment) -> sb.append("\n<routes#").append(term).append(">\n    a rdf:Property ;\n")
                .append("    rdfs:label \"").append(term).append("\"@en ;\n")
                .append("    rdfs:comment \"").append(comment).append("\"@en ;\n")
                .append("    rdfs:domain dcat:DataService ;\n    rdfs:range xsd:string ;\n")
                .append("    rdfs:isDefinedBy <routes> .\n"));
        for (Route r : routes) {
            // a hash IRI: the service is not the document at its address
            sb.append("\n<routes#").append(r.name().replace('/', '-')).append(">\n    a dcat:DataService ;\n");
            sb.append("    dcterms:title \"").append(r.name()).append("\" ;\n");
            literals(sb, "format", r.formats());
            literals(sb, "type", r.types());
            literals(sb, "param", r.params());
            literals(sb, "method", List.of(r.method()));
            literals(sb, "path", List.of(r.path()));
            sb.append("    dcat:endpointURL <").append(r.path().replace("{id}", "")).append("> .\n");
        }
        return sb.toString();
    }

    private static void literals(StringBuilder sb, String term, Collection<String> values) {
        if (!values.isEmpty()) {
            sb.append("    <routes#").append(term).append("> ")
                    .append(values.stream().map(v -> "\"" + v + "\"").collect(Collectors.joining(", ")))
                    .append(" ;\n");
        }
    }
}
