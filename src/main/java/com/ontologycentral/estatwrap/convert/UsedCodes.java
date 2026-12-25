package com.ontologycentral.estatwrap.convert;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * The codes a dataset really uses, for {@code /ds/{id}}: a code list has many more (4,292 areas,
 * where a dataset has 29), and Eurostat refuses a filter with one the dataset does not use.
 *
 * @param codes the codes per dimension as in the data constraint, {@code TIME_PERIOD}'s periods
 *     included
 * @param names the English names per code list (id in lower case) and code; empty where unknown
 */
public record UsedCodes(Map<String, List<String>> codes, Map<String, Map<String, String>> names) {

    static final String TIME = "TIME_PERIOD";

    /**
     * What the listed codes may add to the document, in characters of Turtle, so that it stays
     * below the 60,000 a language model gets to see of it. Of 74 datasets (2026-12-24) the median
     * uses 59 codes; only a few, by region or city, use hundreds in one dimension.
     */
    static final int BUDGET = 40_000;

    /** The codes per dimension, from a data constraint message. */
    public static Map<String, List<String>> constraint(InputStream in) throws IOException {
        Map<String, List<String>> codes = new LinkedHashMap<>();
        XMLStreamReader r = Sdmx.reader(in);
        try {
            List<String> current = null;
            while (r.hasNext()) {
                if (r.next() != XMLStreamConstants.START_ELEMENT) {
                    continue;
                }
                if (r.getLocalName().equals("KeyValue")) {
                    current = codes.computeIfAbsent(r.getAttributeValue(null, "id"), k -> new ArrayList<>());
                } else if (r.getLocalName().equals("Value") && current != null) {
                    current.add(r.getElementText().strip());
                }
            }
        } catch (XMLStreamException e) {
            throw new IOException("unreadable data constraint: " + e.getMessage(), e);
        }
        if (codes.isEmpty()) {
            throw new IOException("no KeyValue in the data constraint");
        }
        return codes;
    }

    /** The English names per code list and code, from a message with any number of code lists. */
    public static Map<String, Map<String, String>> names(InputStream in) throws IOException {
        Map<String, Map<String, String>> names = new LinkedHashMap<>();
        XMLStreamReader r = Sdmx.reader(in);
        try {
            Map<String, String> list = null;
            String code = null;
            while (r.hasNext()) {
                int ev = r.next();
                if (ev == XMLStreamConstants.START_ELEMENT) {
                    switch (r.getLocalName()) {
                        case "Codelist" -> {
                            list = new LinkedHashMap<>();
                            names.put(r.getAttributeValue(null, "id").toLowerCase(Locale.ROOT), list);
                        }
                        case "Code" -> code = r.getAttributeValue(null, "id");
                        case "Name" -> {
                            if (list != null && code != null && Sdmx.lang(r).equals("en")) {
                                list.put(code, r.getElementText().strip());
                            }
                        }
                        default -> {
                        }
                    }
                } else if (ev == XMLStreamConstants.END_ELEMENT) {
                    if (r.getLocalName().equals("Code")) {
                        code = null;
                    } else if (r.getLocalName().equals("Codelist")) {
                        list = null;
                    }
                }
            }
        } catch (XMLStreamException e) {
            throw new IOException("unreadable code lists: " + e.getMessage(), e);
        }
        if (names.isEmpty()) {
            throw new IOException("no Codelist in the structure message");
        }
        return names;
    }

    private Map<String, String> namesOf(String dimension) {
        // Eurostat names a dimension's code list as the dimension, in upper case
        return names.getOrDefault(dimension.toLowerCase(Locale.ROOT), Collections.emptyMap());
    }

    private int cost(String dimension) {
        Map<String, String> n = namesOf(dimension);
        int chars = 0;
        for (String c : codes.get(dimension)) {
            chars += 100 + dimension.length() + 3 * c.length() + n.getOrDefault(c, "").length();
        }
        return chars;
    }

    /** The dimensions whose codes are all listed: the cheapest first, as long as the budget lasts. */
    Set<String> listed() {
        List<String> dimensions = new ArrayList<>(codes.keySet());
        dimensions.remove(TIME);
        dimensions.sort(Comparator.comparingInt(this::cost));
        Set<String> listed = new HashSet<>();
        int left = BUDGET;
        for (String d : dimensions) {
            left -= cost(d);
            if (left < 0) {
                break;
            }
            listed.add(d);
        }
        return listed;
    }

    /**
     * For the stylesheet: {@code used/dim[@id, @count]} with a {@code code[@id, @name]} for each
     * code where all are listed, else {@code @example}; the period with {@code @first, @last}.
     */
    public Document toXml() {
        Document doc;
        try {
            doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
        Element used = doc.createElement("used");
        doc.appendChild(used);
        Set<String> listed = listed();
        codes.forEach((d, values) -> {
            if (values.isEmpty()) {
                return;
            }
            Element dim = doc.createElement("dim");
            used.appendChild(dim);
            dim.setAttribute("id", d);
            dim.setAttribute("count", String.valueOf(values.size()));
            if (d.equals(TIME)) {
                dim.setAttribute("first", Collections.min(values));
                dim.setAttribute("last", Collections.max(values));
            } else if (listed.contains(d)) {
                Map<String, String> n = namesOf(d);
                for (String c : values) {
                    Element code = doc.createElement("code");
                    dim.appendChild(code);
                    code.setAttribute("id", c);
                    if (n.containsKey(c)) {
                        code.setAttribute("name", n.get(c));
                    }
                }
            } else {
                dim.setAttribute("example", values.get(0));
            }
        });
        return doc;
    }
}
