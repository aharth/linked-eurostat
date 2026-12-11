package com.ontologycentral.estatwrap.webapp;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.ontologycentral.estatwrap.DataFilter;
import com.ontologycentral.estatwrap.convert.Sdmx;
import com.ontologycentral.estatwrap.convert.Sdmx.Structure;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;

/** The rules of a /comext/da query, over DS-045409's recorded structure. No network. */
public class ComextServletTest {

    static Structure s() throws Exception {
        return Sdmx.structure(ComextServletTest.class.getResourceAsStream("/comext/datastructure-DS-045409.xml"));
    }

    static String check(String level, String... kv) throws Exception {
        Map<String, String[]> p = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            p.put(kv[i], new String[] {kv[i + 1]});
        }
        return ComextServlet.check(s(), DataFilter.parse(p), level == null ? null : new String[] {level});
    }

    @Test
    public void aReporterAndAPartnerOrProduct() throws Exception {
        assertNull(check(null, "reporter", "HU", "partner", "WORLD"));
        assertNull(check("4", "reporter", "HU", "partner", "WORLD", "flow", "1,2", "TIME_PERIOD", "2023"));
        assertNull(check(null, "reporter", "HU", "product", "TOTAL", "freq", "A"));
        assertTrue(check(null, "partner", "WORLD").contains("one reporter"));
        assertTrue(check(null, "reporter", "HU,AT", "partner", "WORLD").contains("one reporter"));
        assertTrue(check(null, "reporter", "HU", "flow", "2").contains("partner"));
    }

    @Test
    public void anUnknownNameSaysWhichAreKnown() throws Exception {
        String m = check(null, "reporter", "HU", "partner", "WORLD", "period", "2023");
        assertTrue(m, m.startsWith("period is not a dimension of DS-045409"));
        assertTrue(m, m.contains("TIME_PERIOD"));
    }

    @Test
    public void levelIsTwoFourSixOrEight() throws Exception {
        assertNull(check("2,4", "reporter", "HU", "partner", "WORLD"));
        assertTrue(check("3", "reporter", "HU", "partner", "WORLD").startsWith("level takes"));
    }
}
