package com.ontologycentral.estatwrap.convert;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

public class ToC {
    Logger _log = Logger.getLogger(this.getClass().getName());

    InputStream _in;

    public ToC(InputStream is, String encoding) throws IOException {
        _in = is;
    }

    /** The English titles by dataset code. */
    public Map<String, String> convert() throws IOException, XMLStreamException {
        return english(titles());
    }

    /** The English ones of {@link #titles}; a dataset without one is left out. */
    public static Map<String, String> english(Map<String, Map<String, String>> titles) {
        Map<String, String> toc = new HashMap<String, String>();
        titles.forEach((code, byLanguage) -> {
            if (byLanguage.containsKey("en")) {
                toc.put(code, byLanguage.get("en"));
            }
        });
        return toc;
    }

    /** One dataset's titles by language; Eurostat takes codes in any case, the list has lower case. */
    public static Map<String, String> of(Map<String, Map<String, String>> titles, String id) {
        return titles == null ? Map.of() : titles.getOrDefault(id.toLowerCase(Locale.ROOT), Map.of());
    }

    /** By dataset code, then by language (en, fr, de, in the order of the document). */
    public Map<String, Map<String, String>> titles() throws IOException, XMLStreamException {
        Map<String, Map<String, String>> toc = new HashMap<>();

        XMLInputFactory factory = XMLInputFactory.newInstance();
        // else a title with an &amp; comes in pieces, of which only the last was kept
        factory.setProperty(XMLInputFactory.IS_COALESCING, true);
        XMLStreamReader reader = factory.createXMLStreamReader(_in);

        String currentCode = null;
        Map<String, String> currentTitles = new LinkedHashMap<>();
        boolean inCode = false;
        boolean inTitle = false;
        String language = null;
        boolean isLeaf = false;

        try {
            while (reader.hasNext()) {
                int event = reader.next();

                switch (event) {
                    case XMLStreamConstants.START_ELEMENT:
                        String localName = reader.getLocalName();

                        if ("leaf".equals(localName) || "branch".equals(localName)) {
                            isLeaf = "leaf".equals(localName);
                            currentCode = null;
                            currentTitles = new LinkedHashMap<>();
                        } else if ("children".equals(localName)) {
                            // a dataset can have others below it, whose code and title come next
                            if (isLeaf && currentCode != null && !currentTitles.isEmpty()) {
                                toc.put(currentCode, currentTitles);
                            }
                            currentCode = null;
                            currentTitles = new LinkedHashMap<>();
                        } else if ("code".equals(localName)) {
                            inCode = true;
                        } else if ("title".equals(localName)) {
                            language = reader.getAttributeValue(null, "language");
                            inTitle = language != null;
                        }
                        break;

                    case XMLStreamConstants.CHARACTERS:
                        String text = reader.getText().trim();
                        if (!text.isEmpty()) {
                            if (inCode) {
                                currentCode = text;
                            } else if (inTitle) {
                                currentTitles.put(language, text);
                            }
                        }
                        break;

                    case XMLStreamConstants.END_ELEMENT:
                        String endLocalName = reader.getLocalName();

                        if ("code".equals(endLocalName)) {
                            inCode = false;
                        } else if ("title".equals(endLocalName)) {
                            inTitle = false;
                        } else if ("leaf".equals(endLocalName)) {
                            if (currentCode != null && !currentTitles.isEmpty()) {
                                toc.put(currentCode, currentTitles);
                            }
                            currentCode = null;
                            currentTitles = new LinkedHashMap<>();
                        }
                        break;
                }
            }
        } finally {
            reader.close();
            _in.close();
        }

        return toc;
    }
}
