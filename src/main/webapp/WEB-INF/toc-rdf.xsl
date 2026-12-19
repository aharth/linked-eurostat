<?xml version="1.0" encoding="utf-8"?>
<xsl:stylesheet
   xmlns="http://www.w3.org/1999/xhtml"
   xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
   xmlns:rdfs="http://www.w3.org/2000/01/rdf-schema#"
   xmlns:foaf="http://xmlns.com/foaf/0.1/"
   xmlns:dc="http://purl.org/dc/elements/1.1/"
   xmlns:dcterms="http://purl.org/dc/terms/"
   xmlns:dcat="http://www.w3.org/ns/dcat#"
   xmlns:prov="http://www.w3.org/ns/prov#"
   xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
   xmlns:nt="urn:eu.europa.ec.eurostat.navtree"
   version="1.0">

  <xsl:output method="xml"
	      encoding="utf-8"/>

  <!-- Template to convert DD.MM.YYYY to YYYY-MM-DD -->
  <xsl:template name="convert-date">
    <xsl:param name="date"/>
    <xsl:choose>
      <xsl:when test="contains($date, '.')">
        <xsl:variable name="day" select="substring-before($date, '.')"/>
        <xsl:variable name="rest" select="substring-after($date, '.')"/>
        <xsl:variable name="month" select="substring-before($rest, '.')"/>
        <xsl:variable name="year" select="substring-after($rest, '.')"/>
        <xsl:value-of select="concat($year, '-', format-number($month, '00'), '-', format-number($day, '00'))"/>
      </xsl:when>
      <xsl:otherwise>
        <xsl:value-of select="$date"/>
      </xsl:otherwise>
    </xsl:choose>
  </xsl:template>

  <xsl:template match="nt:tree">
    <rdf:RDF>
      <rdf:Description rdf:about="">
        <rdfs:comment>No guarantee of correctness! USE AT YOUR OWN RISK!</rdfs:comment>
        <dcterms:publisher>Eurostat (https://ec.europa.eu/eurostat) via Linked Eurostat</dcterms:publisher>
        <dcterms:title>Eurostat Table of Contents</dcterms:title>
        <rdfs:seeAlso rdf:resource="https://ec.europa.eu/eurostat/web/main/data/database"/>
        <prov:wasGeneratedBy rdf:resource="#transformation"/>
        <prov:wasAttributedTo rdf:resource="index#estatwrap"/>
      </rdf:Description>

      <!-- PROV: Transformation activity -->
      <prov:Activity rdf:about="#transformation">
        <rdfs:label>Eurostat TOC XML to RDF Transformation</rdfs:label>
        <prov:used rdf:resource="https://ec.europa.eu/eurostat/api/dissemination/catalogue/toc/xml"/>
        <prov:wasAssociatedWith rdf:resource="index#estatwrap"/>
        <dcterms:date rdf:datatype="http://www.w3.org/2001/XMLSchema#dateTime"><xsl:value-of select="current-dateTime()"/></dcterms:date>
      </prov:Activity>

      <!-- PROV: Agent (estatwrap service) -->
      <prov:SoftwareAgent rdf:about="index#estatwrap">
        <rdfs:label>Linked Eurostat (estatwrap)</rdfs:label>
        <foaf:homepage rdf:resource="./"/>
        <dcterms:description>Service for converting Eurostat data to RDF</dcterms:description>
      </prov:SoftwareAgent>
      <xsl:apply-templates/>
    </rdf:RDF>
  </xsl:template>

  <xsl:template match="nt:branch">
    <xsl:apply-templates/>
  </xsl:template>

  <xsl:template match="nt:children">
    <xsl:apply-templates/>
  </xsl:template>

  <xsl:template match="nt:leaf">
    <rdf:Description>
      <xsl:attribute name="rdf:about">./id/<xsl:value-of select="nt:code"/></xsl:attribute>

      <!-- Multi-language titles -->
      <xsl:for-each select="nt:title">
        <dcterms:title>
          <xsl:attribute name="xml:lang"><xsl:value-of select="@language"/></xsl:attribute>
          <xsl:value-of select="."/>
        </dcterms:title>
      </xsl:for-each>

      <!-- Legacy dc:title for compatibility -->
      <dc:title><xsl:value-of select="nt:title[@language='en']"/></dc:title>

      <!-- Dataset identifier -->
      <dcterms:identifier><xsl:value-of select="nt:code"/></dcterms:identifier>

      <!-- Update dates -->
      <dcterms:modified rdf:datatype="http://www.w3.org/2001/XMLSchema#date">
        <xsl:call-template name="convert-date">
          <xsl:with-param name="date" select="nt:lastUpdate"/>
        </xsl:call-template>
      </dcterms:modified>
      <xsl:if test="nt:lastModified and nt:lastModified != nt:lastUpdate">
        <dcterms:date rdf:datatype="http://www.w3.org/2001/XMLSchema#date">
          <xsl:call-template name="convert-date">
            <xsl:with-param name="date" select="nt:lastModified"/>
          </xsl:call-template>
        </dcterms:date>
      </xsl:if>

      <!-- Legacy dc:date for compatibility -->
      <dc:date rdf:datatype="http://www.w3.org/2001/XMLSchema#date">
        <xsl:call-template name="convert-date">
          <xsl:with-param name="date" select="nt:lastUpdate"/>
        </xsl:call-template>
      </dc:date>

      <!-- Temporal coverage -->
      <xsl:if test="nt:dataStart">
        <dcterms:temporal>
          <dcterms:PeriodOfTime>
            <dcat:startDate>
              <xsl:call-template name="period"><xsl:with-param name="value" select="string(nt:dataStart)"/></xsl:call-template>
            </dcat:startDate>
            <xsl:if test="nt:dataEnd">
              <dcat:endDate>
                <xsl:call-template name="period"><xsl:with-param name="value" select="string(nt:dataEnd)"/></xsl:call-template>
              </dcat:endDate>
            </xsl:if>
          </dcterms:PeriodOfTime>
        </dcterms:temporal>
      </xsl:if>

      <!-- Data volume -->
      <xsl:if test="nt:values">
        <dcterms:extent><xsl:value-of select="nt:values"/> data points</dcterms:extent>
      </xsl:if>

      <!-- Source -->
      <xsl:if test="nt:source[@language='en']">
        <dcterms:source><xsl:value-of select="nt:source[@language='en']"/></dcterms:source>
      </xsl:if>

      <!-- Metadata links -->
      <xsl:for-each select="nt:metadata">
        <dcterms:conformsTo>
          <xsl:attribute name="rdf:resource"><xsl:value-of select="."/></xsl:attribute>
        </dcterms:conformsTo>
      </xsl:for-each>

      <!-- Download links -->
      <xsl:for-each select="nt:downloadLink">
        <foaf:page>
          <xsl:attribute name="rdf:resource"><xsl:value-of select="."/></xsl:attribute>
        </foaf:page>
      </xsl:for-each>

    </rdf:Description>

    <!-- a dataset can have others below it -->
    <xsl:apply-templates select="nt:children"/>
  </xsl:template>

  <!-- A period as Eurostat writes it, typed when XSD has a type for it: 2023, 2023-01,
       2023-01-31. A quarter, half-year or week (2023-Q1, 2023-S1, 2023-W05) stays a string. -->
  <xsl:template name="period">
    <xsl:param name="value"/>
    <xsl:choose>
      <xsl:when test="matches($value, '^[0-9]{4}$')">
        <xsl:attribute name="rdf:datatype">http://www.w3.org/2001/XMLSchema#gYear</xsl:attribute>
      </xsl:when>
      <xsl:when test="matches($value, '^[0-9]{4}-[0-9]{2}$')">
        <xsl:attribute name="rdf:datatype">http://www.w3.org/2001/XMLSchema#gYearMonth</xsl:attribute>
      </xsl:when>
      <xsl:when test="matches($value, '^[0-9]{4}-[0-9]{2}-[0-9]{2}$')">
        <xsl:attribute name="rdf:datatype">http://www.w3.org/2001/XMLSchema#date</xsl:attribute>
      </xsl:when>
    </xsl:choose>
    <xsl:value-of select="$value"/>
  </xsl:template>

  <xsl:template match="*"/>
</xsl:stylesheet>
