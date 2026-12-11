package com.ontologycentral.estatwrap.convert;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Reads the parts of SDMX 3.0 structure messages that {@link Comext} needs: a dataflow (its
 * names, its last update, the data structure it uses), a data structure definition (its
 * dimensions and measure, each coded dimension's code list) and a code list (each code's names
 * by language).
 *
 * <p>Streaming (StAX), because Comext's product code list {@code CXT_NC} is 24 MB of XML
 * (40,409 codes, 2026-12-11). An element this reader expects and does not find is an
 * {@link IOException} naming it, so a changed message is refused rather than read as empty
 * (statistics checklist, "Read the source's shape, refuse a changed one").
 */
public final class Sdmx {

    private Sdmx() {
    }

    /** A dataflow: id, version, names by language, the update annotations, its structure's id and version. */
    public record Dataflow(String id, String version, Map<String, String> names, String updated, String structureId,
            String structureVersion) {
    }

    /** A dimension: id, position (0 for the time dimension), code list id and version, or null. */
    public record Dimension(String id, int position, String codelistId, String codelistVersion,
            boolean time) {

        public boolean coded() {
            return codelistId != null;
        }
    }

    /** A data structure: id, version, dimensions in key order (time last), measure ids. */
    public record Structure(String id, String version, List<Dimension> dimensions, List<String> measures) {

        public Dimension dimension(String id) {
            for (Dimension d : dimensions) {
                if (d.id().equals(id)) {
                    return d;
                }
            }
            return null;
        }
    }

    /** A code list: id, version, its names, and its codes (id → names by language), in order. */
    public record Codelist(String id, String version, Map<String, String> names,
            Map<String, Map<String, String>> codes) {
    }

    private static final Pattern CODELIST_URN = Pattern.compile("Codelist=[^:]+:([^()]+)\\(([^)]*)\\)");
    private static final Pattern STRUCTURE_URN = Pattern.compile("DataStructure=[^:]+:([^()]+)\\(([^)]*)\\)");

    private static XMLStreamReader reader(InputStream in) throws IOException {
        XMLInputFactory f = XMLInputFactory.newFactory();
        f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        f.setProperty(XMLInputFactory.IS_COALESCING, true);
        try {
            return f.createXMLStreamReader(in, "UTF-8");
        } catch (XMLStreamException e) {
            throw new IOException("not XML: " + e.getMessage(), e);
        }
    }

    private static String lang(XMLStreamReader r) {
        String l = r.getAttributeValue(XMLConstants.XML_NS_URI, "lang");
        return l == null ? "" : l;
    }

    /** The first dataflow in a structure message. */
    public static Dataflow dataflow(InputStream in) throws IOException {
        XMLStreamReader r = reader(in);
        try {
            String id = null;
            String version = null;
            String sid = null;
            String sver = null;
            String updated = null;
            Map<String, String> names = new LinkedHashMap<>();
            String annotationTitle = null;
            int depth = 0;
            int flowDepth = -1;
            String text = null;
            while (r.hasNext()) {
                int ev = r.next();
                if (ev == XMLStreamConstants.START_ELEMENT) {
                    depth++;
                    String n = r.getLocalName();
                    if (n.equals("Dataflow") && flowDepth < 0) {
                        flowDepth = depth;
                        id = r.getAttributeValue(null, "id");
                        version = r.getAttributeValue(null, "version");
                    } else if (flowDepth > 0 && n.equals("Name") && depth == flowDepth + 1) {
                        names.put(lang(r), r.getElementText());
                        depth--;
                    } else if (flowDepth > 0 && n.equals("AnnotationTitle")) {
                        annotationTitle = r.getElementText();
                        depth--;
                    } else if (flowDepth > 0 && n.equals("AnnotationType")) {
                        if ("UPDATE_DATA".equals(r.getElementText())) {
                            updated = annotationTitle;
                        }
                        depth--;
                    } else if (flowDepth > 0 && n.equals("Structure") && depth == flowDepth + 1) {
                        text = r.getElementText();
                        depth--;
                        Matcher m = STRUCTURE_URN.matcher(text);
                        if (m.find()) {
                            sid = m.group(1);
                            sver = m.group(2);
                        }
                    }
                } else if (ev == XMLStreamConstants.END_ELEMENT) {
                    if (depth == flowDepth) {
                        break;
                    }
                    depth--;
                }
            }
            if (id == null) {
                throw new IOException("no Dataflow in the structure message");
            }
            if (sid == null) {
                throw new IOException("Dataflow " + id + " names no DataStructure URN: " + text);
            }
            return new Dataflow(id, version, Collections.unmodifiableMap(names), updated, sid, sver);
        } catch (XMLStreamException e) {
            throw new IOException("unreadable dataflow: " + e.getMessage(), e);
        }
    }

    /** The first data structure in a structure message. */
    public static Structure structure(InputStream in) throws IOException {
        XMLStreamReader r = reader(in);
        try {
            String id = null;
            String version = null;
            List<Dimension> dims = new ArrayList<>();
            List<String> measures = new ArrayList<>();
            String dimId = null;
            int dimPos = 0;
            boolean dimTime = false;
            String clId = null;
            String clVer = null;
            while (r.hasNext()) {
                int ev = r.next();
                if (ev == XMLStreamConstants.START_ELEMENT) {
                    String n = r.getLocalName();
                    switch (n) {
                        case "DataStructure" -> {
                            if (id == null) {
                                id = r.getAttributeValue(null, "id");
                                version = r.getAttributeValue(null, "version");
                            }
                        }
                        case "Dimension", "TimeDimension" -> {
                            dimId = r.getAttributeValue(null, "id");
                            String p = r.getAttributeValue(null, "position");
                            dimPos = p == null ? 0 : Integer.parseInt(p);
                            dimTime = n.equals("TimeDimension");
                            clId = null;
                            clVer = null;
                        }
                        case "Enumeration" -> {
                            Matcher m = CODELIST_URN.matcher(r.getElementText());
                            if (dimId != null && m.find()) {
                                clId = m.group(1);
                                clVer = m.group(2);
                            }
                        }
                        case "Measure" -> measures.add(r.getAttributeValue(null, "id"));
                        default -> {
                        }
                    }
                } else if (ev == XMLStreamConstants.END_ELEMENT) {
                    String n = r.getLocalName();
                    if ((n.equals("Dimension") || n.equals("TimeDimension")) && dimId != null) {
                        dims.add(new Dimension(dimId, dimPos, clId, clVer, dimTime));
                        dimId = null;
                    } else if (n.equals("DataStructure")) {
                        break;
                    }
                }
            }
            if (id == null) {
                throw new IOException("no DataStructure in the structure message");
            }
            if (dims.isEmpty() || measures.isEmpty()) {
                throw new IOException("DataStructure " + id + " has " + dims.size() + " dimensions and "
                        + measures.size() + " measures");
            }
            // key order: by position, the time dimension (no position) last
            dims.sort((a, b) -> Integer.compare(a.time() ? Integer.MAX_VALUE : a.position(),
                    b.time() ? Integer.MAX_VALUE : b.position()));
            return new Structure(id, version, List.copyOf(dims), List.copyOf(measures));
        } catch (XMLStreamException | NumberFormatException e) {
            throw new IOException("unreadable data structure: " + e.getMessage(), e);
        }
    }

    /** The first code list in a structure message. */
    public static Codelist codelist(InputStream in) throws IOException {
        XMLStreamReader r = reader(in);
        try {
            String id = null;
            String version = null;
            Map<String, String> names = new LinkedHashMap<>();
            Map<String, Map<String, String>> codes = new LinkedHashMap<>();
            Map<String, String> current = null;
            while (r.hasNext()) {
                int ev = r.next();
                if (ev == XMLStreamConstants.START_ELEMENT) {
                    String n = r.getLocalName();
                    if (n.equals("Codelist") && id == null) {
                        id = r.getAttributeValue(null, "id");
                        version = r.getAttributeValue(null, "version");
                    } else if (n.equals("Code") && id != null) {
                        current = new LinkedHashMap<>(4);
                        codes.put(r.getAttributeValue(null, "id"), current);
                    } else if (n.equals("Name") && id != null) {
                        String l = lang(r);
                        String t = r.getElementText();
                        (current == null ? names : current).put(l, t);
                    }
                } else if (ev == XMLStreamConstants.END_ELEMENT) {
                    String n = r.getLocalName();
                    if (n.equals("Code")) {
                        current = null;
                    } else if (n.equals("Codelist")) {
                        break;
                    }
                }
            }
            if (id == null) {
                throw new IOException("no Codelist in the structure message");
            }
            return new Codelist(id, version, Collections.unmodifiableMap(names),
                    Collections.unmodifiableMap(codes));
        } catch (XMLStreamException e) {
            throw new IOException("unreadable code list: " + e.getMessage(), e);
        }
    }
}
