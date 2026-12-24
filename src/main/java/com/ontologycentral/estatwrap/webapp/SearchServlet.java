package com.ontologycentral.estatwrap.webapp;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * {@code /search?q=...}: the datasets whose title has all the words, as Turtle, by the family's
 * rules for the catalog's free-text search: the answer itself is an {@code as:OrderedCollection},
 * its {@code as:orderedItems} an {@code rdf:List} of the hits, best first, each with an
 * {@code rdfs:label} (app-wunderfacts reads this). A hit is the dataset's structure
 * ({@code ds/{id}#ds}), short and with the filters, not the data, which can be many megabytes; it
 * names its dataset. Beside it the paged collection of the datasets at {@code #members}. Parameters {@code q}, {@code offset}, {@code count}; 400 with a code. Answers from the titles loaded at startup
 * ({@link Listener#TITLES}); never calls Eurostat.
 */
@SuppressWarnings("serial")
public class SearchServlet extends HttpServlet {

    static final int COUNT = 20;
    static final int MAX_COUNT = 100;
    static final int MAX_QUERY = 200;

    private static final Set<String> PARAMS = Set.of("q", "offset", "count");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");

    /** An answer other than 200; {@code getMessage} starts with the family's error code. */
    static class Refusal extends Exception {
        final int status;

        Refusal(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    record Query(String q, int offset, int count) {
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.setHeader("Vary", "Accept");
        String accept = req.getHeader("Accept");
        if (accept != null && !accept.isBlank() && ServletUtil.q(accept, "text", "turtle") <= 0) {
            ServletUtil.sendError(resp, HttpServletResponse.SC_NOT_ACCEPTABLE,
                    "Not acceptable. This resource has: text/turtle");
            return;
        }
        @SuppressWarnings("unchecked")
        Map<String, Map<String, String>> titles =
                (Map<String, Map<String, String>>) getServletContext().getAttribute(Listener.TITLES);
        Long loaded = (Long) getServletContext().getAttribute(Listener.TOC_TIME);
        try {
            Query query = parse(req.getParameterMap());
            if (titles == null || titles.isEmpty() || loaded == null) {
                // an empty answer would claim that there is no such dataset
                throw new Refusal(HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                        "the table of contents is not loaded, see status");
            }
            String ttl = turtle(query, find(query.q(), titles), titles, Instant.ofEpochMilli(loaded));
            IndexServlet.send(req, resp, IndexServlet.form(ttl.getBytes(StandardCharsets.UTF_8)),
                    "text/turtle;charset=utf-8");
        } catch (Refusal e) {
            ServletUtil.sendError(resp, e.status, e.getMessage());
        }
    }

    static Query parse(Map<String, String[]> params) throws Refusal {
        for (Map.Entry<String, String[]> e : params.entrySet()) {
            if (!PARAMS.contains(e.getKey())) {
                throw new Refusal(400, "UNKNOWN_PARAMETER: " + e.getKey() + "; valid are q, offset, count");
            }
            if (e.getValue().length > 1) {
                throw new Refusal(400, "REPEATED_PARAMETER: " + e.getKey());
            }
        }
        String q = params.containsKey("q") ? params.get("q")[0].strip() : "";
        if (words(q).isEmpty()) {
            throw new Refusal(400, "FILTER_REQUIRED: give words of a title as q; toc.rdf lists all datasets");
        }
        if (q.length() > MAX_QUERY) {
            throw new Refusal(400, "BAD_PARAMETER: q is longer than " + MAX_QUERY + " characters");
        }
        return new Query(q, number(params, "offset", 0, 0, Integer.MAX_VALUE),
                number(params, "count", COUNT, 1, MAX_COUNT));
    }

    private static int number(Map<String, String[]> params, String name, int otherwise, int min, int max)
            throws Refusal {
        if (!params.containsKey(name)) {
            return otherwise;
        }
        String s = params.get(name)[0];
        if (s.matches("[0-9]{1,9}")) {
            int n = Integer.parseInt(s);
            if (n >= min && n <= max) {
                return n;
            }
        }
        throw new Refusal(400, "BAD_PARAMETER: " + name + " is a whole number from " + min
                + (max == Integer.MAX_VALUE ? "" : " to " + max));
    }

    /** Lower case, without accents: {@code Chômage} and {@code chomage} are the same word. */
    static String fold(String s) {
        return MARKS.matcher(Normalizer.normalize(s, Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
    }

    private static List<String> words(String q) {
        List<String> words = new ArrayList<>();
        for (String w : fold(q).split("[^\\p{L}\\p{N}_]+")) {
            if (!w.isEmpty()) {
                words.add(w);
            }
        }
        return words;
    }

    /**
     * The codes of the datasets that have every word in the title of one language or in the code.
     * The shortest matching title first: "Unemployment rate" before its many breakdowns.
     */
    static List<String> find(String q, Map<String, Map<String, String>> titles) {
        List<String> words = words(q);
        Map<String, Integer> length = new TreeMap<>();
        titles.forEach((code, byLanguage) -> {
            for (String title : byLanguage.values()) {
                String text = fold(code + " " + title);
                if (words.stream().allMatch(text::contains)) {
                    length.merge(code, title.length(), Math::min);
                }
            }
        });
        List<String> found = new ArrayList<>(length.keySet());
        found.sort(Comparator.comparing(length::get)); // stable: by code where equally long
        return found;
    }

    static String turtle(Query query, List<String> found, Map<String, Map<String, String>> titles, Instant loaded)
            throws Refusal {
        int total = found.size();
        if (query.offset() > 0 && query.offset() >= total) {
            throw new Refusal(404, "PAGE_PAST_THE_END: there are " + total + " datasets");
        }
        int end = Math.min(total, query.offset() + query.count());
        List<String> page = found.subList(query.offset(), end);

        String label = lit("Datasets with \"" + query.q() + "\" in the title") + "@en";
        StringBuilder sb = new StringBuilder("""
                @prefix as: <https://www.w3.org/ns/activitystreams#> .
                @prefix dcterms: <http://purl.org/dc/terms/> .
                @prefix foaf: <http://xmlns.com/foaf/0.1/> .
                @prefix hydra: <http://www.w3.org/ns/hydra/core#> .
                @prefix ldp: <http://www.w3.org/ns/ldp#> .
                @prefix prov: <http://www.w3.org/ns/prov#> .
                @prefix qb: <http://purl.org/linked-data/cube#> .
                @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
                @prefix void: <http://rdfs.org/ns/void#> .

                <>
                    a as:OrderedCollection ;
                    foaf:primaryTopic <#members> ;
                    prov:wasAttributedTo <index#estatwrap> ;
                    prov:wasDerivedFrom <https://ec.europa.eu/eurostat/api/dissemination/catalogue/toc/xml> ;
                """);
        sb.append("    rdfs:label ").append(label).append(" ;\n");
        sb.append("    hydra:totalItems ").append(total).append(" ;\n");
        sb.append("    as:orderedItems (");
        for (String code : page) {
            sb.append(" <ds/").append(code).append("#ds>");
        }
        sb.append(" ) .\n\n<#members>\n    a hydra:Collection, ldp:BasicContainer ;\n");
        sb.append("    rdfs:label ").append(label).append(" ;\n");
        sb.append("    rdfs:comment ").append(lit("Every word occurs in the title, in one of the languages English,"
                + " French and German, or in the dataset code; parts of words count, case and accents do not."
                + " The shortest titles come first. Titles from Eurostat's table of contents, read "
                + loaded.truncatedTo(java.time.temporal.ChronoUnit.SECONDS) + ".")).append("@en ;\n");
        for (String code : page) {
            sb.append("    hydra:member <da/").append(code).append("#ds> ; ldp:contains <da/").append(code)
                    .append("#ds> ;\n");
        }
        if (total > page.size()) {
            sb.append("    hydra:view ").append(link(query, query.offset())).append(" ;\n");
        }
        sb.append("    hydra:totalItems ").append(total).append(" .\n");
        if (total > page.size()) {
            sb.append('\n').append(link(query, query.offset())).append("\n    a hydra:PartialCollectionView ;\n");
            sb.append("    hydra:first ").append(link(query, 0)).append(" ;\n");
            if (query.offset() > 0) {
                sb.append("    hydra:previous ").append(link(query, Math.max(0, query.offset() - query.count())))
                        .append(" ;\n");
            }
            if (end < total) {
                sb.append("    hydra:next ").append(link(query, end)).append(" ;\n");
            }
            sb.append("    hydra:last ").append(link(query, (total - 1) / query.count() * query.count()))
                    .append(" .\n");
        }
        for (String code : page) {
            sb.append("\n<ds/").append(code).append("#ds>\n    a qb:DataStructureDefinition ;\n");
            titles.get(code).forEach((language, title) ->
                    sb.append("    rdfs:label ").append(lit(title)).append('@').append(language).append(" ;\n"));
            sb.append("    void:inDataset <da/").append(code).append("#ds> .\n");
            sb.append("\n<da/").append(code).append("#ds>\n    a qb:DataSet ;\n");
            titles.get(code).forEach((language, title) ->
                    sb.append("    dcterms:title ").append(lit(title)).append('@').append(language).append(" ;\n"));
            sb.append("    dcterms:identifier ").append(lit(code)).append(" ;\n");
            sb.append("    qb:structure <ds/").append(code).append("#ds> .\n");
        }
        return sb.toString();
    }

    private static String link(Query query, int offset) {
        return "<search?q=" + URLEncoder.encode(query.q(), StandardCharsets.UTF_8)
                + (offset > 0 ? "&offset=" + offset : "")
                + (query.count() != COUNT ? "&count=" + query.count() : "") + ">";
    }

    private static String lit(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r") + "\"";
    }
}
