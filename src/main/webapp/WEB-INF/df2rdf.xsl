<?xml version='1.0' encoding='utf-8'?>

<xsl:stylesheet
   xmlns:xsl='http://www.w3.org/1999/XSL/Transform'
   xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
   xmlns:dcterms="http://purl.org/dc/terms/"
   xmlns:ical="http://www.w3.org/2002/12/cal/ical#"
   xmlns:rdfs="http://www.w3.org/2000/01/rdf-schema#"
   xmlns:sdmx-measure="http://purl.org/linked-data/sdmx/2009/measure#"
   xmlns:qb="http://purl.org/linked-data/cube#"
   xmlns:skos="http://www.w3.org/2004/02/skos/core#"
   xmlns:foaf="http://xmlns.com/foaf/0.1/"
   xmlns:dcat="http://www.w3.org/ns/dcat#"
   xmlns:adms="http://www.w3.org/ns/adms#"
   xmlns:owl="http://www.w3.org/2002/07/owl#"
   xmlns:prov="http://www.w3.org/ns/prov#"
   xmlns:m="http://www.sdmx.org/resources/sdmxml/schemas/v3_0/message"
   xmlns:s="http://www.sdmx.org/resources/sdmxml/schemas/v3_0/structure"
   xmlns:c="http://www.sdmx.org/resources/sdmxml/schemas/v3_0/common"
   xmlns:sdmx="http://www.sdmx.org/resources/sdmxml/schemas/v3_0/message"
   xmlns:common="http://www.sdmx.org/resources/sdmxml/schemas/v3_0/common"
   xmlns:structure="http://www.sdmx.org/resources/sdmxml/schemas/v3_0/structure"
   xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
   xsi:schemaLocation="http://www.sdmx.org/resources/sdmxml/schemas/v3_0/message SDMXMessage.xsd"
   version='1.0'>

  <xsl:output method='xml' encoding='utf-8'/>

  <xsl:variable name="lowercase" select="'abcdefghijklmnopqrstuvwxyz'" />
  <xsl:variable name="uppercase" select="'ABCDEFGHIJKLMNOPQRSTUVWXYZ'" />

  <xsl:template match='m:Structure | sdmx:Structure'>
    <rdf:RDF>
      <rdf:Description rdf:about="">
	<rdfs:comment>No guarantee of correctness! USE AT YOUR OWN RISK!</rdfs:comment>
	<dcterms:publisher>Eurostat (https://ec.europa.eu/eurostat) via Linked Eurostat</dcterms:publisher>
	<rdfs:seeAlso rdf:resource="../toc.rdf"/>
	<rdfs:seeAlso rdf:resource="../codelists.rdf"/>
	<rdfs:seeAlso rdf:resource="../feed.rdf"/>
	<rdfs:seeAlso rdf:resource="https://ec.europa.eu/eurostat/web/main/help/copyright-notice"/>
	<rdfs:seeAlso>
	  <xsl:attribute name="rdf:resource">../cs/<xsl:value-of select="lower-case(//s:Dataflow/@id)"/></xsl:attribute>
	</rdfs:seeAlso>
	<rdfs:seeAlso>
	  <xsl:attribute name="rdf:resource">../ds/<xsl:value-of select="lower-case(//s:Dataflow/@id)"/></xsl:attribute>
	</rdfs:seeAlso>
	<rdfs:seeAlso>
	  <xsl:attribute name="rdf:resource">../da/<xsl:value-of select="lower-case(//s:Dataflow/@id)"/></xsl:attribute>
	</rdfs:seeAlso>
	<rdfs:seeAlso>
	  <xsl:attribute name="rdf:resource">../dc/<xsl:value-of select="lower-case(//s:Dataflow/@id)"/></xsl:attribute>
	</rdfs:seeAlso>
	<dcterms:license rdf:resource="https://creativecommons.org/licenses/by/4.0/"/>
	<foaf:topic rdf:resource="#df"/>
	<prov:wasGeneratedBy rdf:resource="#transformation"/>
	<prov:wasAttributedTo rdf:resource="../index#estatwrap"/>
      </rdf:Description>

      <!-- PROV: Transformation activity -->
      <prov:Activity rdf:about="#transformation">
        <rdfs:label>SDMX to RDF Dataflow Transformation</rdfs:label>
        <prov:used>
          <xsl:attribute name="rdf:resource">https://ec.europa.eu/eurostat/api/dissemination/sdmx/3.0/structure/dataflow/ESTAT/<xsl:value-of select="//s:Dataflow/@id"/></xsl:attribute>
        </prov:used>
        <prov:wasAssociatedWith rdf:resource="../index#estatwrap"/>
        <dcterms:date rdf:datatype="http://www.w3.org/2001/XMLSchema#dateTime"><xsl:value-of select="current-dateTime()"/></dcterms:date>
      </prov:Activity>

      <!-- PROV: Agent (estatwrap service) -->
      <prov:SoftwareAgent rdf:about="../index#estatwrap">
        <rdfs:label>Linked Eurostat (estatwrap)</rdfs:label>
        <foaf:homepage rdf:resource="../"/>
        <dcterms:description>Service for converting Eurostat SDMX data to RDF</dcterms:description>
      </prov:SoftwareAgent>

      <!-- Note: qb:DataStructureDefinition removed - belongs in /ds/{id}, not /df/{id} -->

      <!-- Process dataflows -->
      <xsl:apply-templates select="m:Structures/s:Dataflows"/>

      <!-- Process other structures -->
      <xsl:apply-templates/>
    </rdf:RDF>
  </xsl:template>

  <xsl:template match='sdmx:Header | m:Header'>
    <rdf:Description rdf:about="#header">
      <xsl:apply-templates/>
    </rdf:Description>
  </xsl:template>

  <xsl:template match='sdmx:ID | m:ID'>
    <dcterms:identifier><xsl:value-of select="."/></dcterms:identifier>
  </xsl:template>

  <xsl:template match='sdmx:Prepared | m:Prepared'>
    <dcterms:date rdf:datatype="http://www.w3.org/2001/XMLSchema#dateTime"><xsl:value-of select="."/></dcterms:date>
  </xsl:template>

  <xsl:template match='sdmx:CodeLists | s:Codelists'>
    <xsl:apply-templates/>
  </xsl:template>

  <xsl:template match='structure:CodeList | s:Codelist'>
<!--    <xsl:if test="@id != 'CL_GEO'"> -->
      <skos:ConceptScheme>
	<xsl:attribute name="rdf:about">#cl-<xsl:value-of select="@id"/></xsl:attribute>
	<skos:notation><xsl:value-of select="@urn"/></skos:notation>
	<dcterms:identifier><xsl:value-of select="@id"/></dcterms:identifier>
	<xsl:apply-templates/>
      </skos:ConceptScheme>
<!--    </xsl:if> -->
  </xsl:template>

  <xsl:template match='structure:Name|structure:Description|c:Name|c:Description'>
    <rdfs:label>
      <xsl:attribute name="xml:lang"><xsl:value-of select="@xml:lang"/></xsl:attribute>
      <xsl:value-of select="."/>
    </rdfs:label>
  </xsl:template>

  <xsl:template match='structure:Code | s:Code'>
    <skos:hasTopConcept>
      <skos:Concept>
	<!--
	    <xsl:choose>
	    <xsl:when test="../@id='CL_geo'">
	    <xsl:attribute name="rdf:about">/cl/geo<xsl:value-of select="@value"/></xsl:attribute>
	    </xsl:when>
	    <xsl:otherwise>
	-->
	<xsl:attribute name="rdf:about">../cl/<xsl:value-of select="substring(../@id, 4)"/>#code-<xsl:value-of select="@value"/></xsl:attribute>
	<skos:inScheme><xsl:attribute name="rdf:resource">#cl-<xsl:value-of select="../@id"/></xsl:attribute></skos:inScheme>

	<xsl:apply-templates/>
      </skos:Concept>
    </skos:hasTopConcept>
  </xsl:template>

<!--
<http://example.org/EuroStat/CodeList/geo>	a skos:ConceptScheme;
		rdfs:label "Geopolitical entity (declaring)"@en;
		skos:notation "CL_geo";
		skos:hasTopConcept <http://example.org/EuroStat/CodeList/geo#EU27>;
		skos:hasTopConcept <http://example.org/EuroStat/CodeList/geo#EU25>;
		skos:hasTopConcept <http://example.org/EuroStat/CodeList/geo#EU15>;
<http://example.org/EuroStat/CodeList/geo#EU27>	a skos:Concept;
		skos:prefLabel "European Union (27 countries)"@en;
		skos:inScheme <http://example.org/EuroStat/CodeList/geo>;
		skos:notation "EU27"
-->

  <!-- Template for Dataflows -->
  <xsl:template match='s:Dataflows'>
    <xsl:apply-templates/>
  </xsl:template>

  <xsl:template match='s:Dataflow'>
    <dcat:Dataset>
      <xsl:attribute name="rdf:about">#df</xsl:attribute>

      <!-- Basic identifiers -->
      <dcterms:identifier><xsl:value-of select="@id"/></dcterms:identifier>
      <adms:identifier>
        <adms:Identifier>
          <skos:notation><xsl:value-of select="@urn"/></skos:notation>
          <adms:schemeAgency><xsl:value-of select="@agencyID"/></adms:schemeAgency>
        </adms:Identifier>
      </adms:identifier>

      <!-- Link back to document -->
      <foaf:page rdf:resource=""/>

      <!-- Process names and descriptions -->
      <xsl:apply-templates select="c:Name"/>
      <xsl:apply-templates select="c:Description"/>

      <!-- PROV: Derived from original SDMX source -->
      <prov:wasDerivedFrom>
        <xsl:attribute name="rdf:resource">https://ec.europa.eu/eurostat/api/dissemination/sdmx/3.0/structure/dataflow/ESTAT/<xsl:value-of select="@id"/></xsl:attribute>
      </prov:wasDerivedFrom>
      <prov:wasGeneratedBy rdf:resource="#transformation"/>

      <!-- Note: qb:structure removed - dataflows are catalog metadata, not data cubes -->

      <!-- Link to data structure definition -->
      <xsl:apply-templates select="s:Structure"/>

      <!-- Link to actual data observations -->
      <dcat:distribution>
        <dcat:Distribution>
          <xsl:attribute name="rdf:about">../da/<xsl:value-of select="lower-case(@id)"/>#ds</xsl:attribute>
          <dcterms:title>Data observations for <xsl:value-of select="@id"/></dcterms:title>
          <dcterms:format>RDF/XML</dcterms:format>
          <dcat:mediaType>application/rdf+xml</dcat:mediaType>
        </dcat:Distribution>
      </dcat:distribution>

      <!-- Process annotations -->
      <xsl:apply-templates select="c:Annotations"/>
    </dcat:Dataset>
  </xsl:template>

  <!-- Template for Names in dataflows -->
  <xsl:template match='s:Dataflow/c:Name'>
    <dcterms:title>
      <xsl:attribute name="xml:lang"><xsl:value-of select="@xml:lang"/></xsl:attribute>
      <xsl:value-of select="."/>
    </dcterms:title>
  </xsl:template>

  <!-- Template for Descriptions in dataflows -->
  <xsl:template match='s:Dataflow/c:Description'>
    <dcterms:description>
      <xsl:attribute name="xml:lang"><xsl:value-of select="@xml:lang"/></xsl:attribute>
      <xsl:value-of select="."/>
    </dcterms:description>
  </xsl:template>

  <!-- Template for Annotations -->
  <xsl:template match='c:Annotations'>
    <xsl:apply-templates select="c:Annotation"/>
  </xsl:template>

  <xsl:template match='c:Annotation'>
    <xsl:choose>
      <!-- DOI -->
      <xsl:when test="c:AnnotationType = 'DISSEMINATION_DOI_XML'">
        <xsl:value-of select="c:AnnotationTitle" disable-output-escaping="yes"/>
      </xsl:when>

      <!-- Creation date -->
      <xsl:when test="c:AnnotationType = 'CREATED'">
        <dcterms:created rdf:datatype="http://www.w3.org/2001/XMLSchema#dateTime"><xsl:call-template name="timestamp"/></dcterms:created>
      </xsl:when>

      <!-- Data timestamps -->
      <xsl:when test="c:AnnotationType = 'DISSEMINATION_TIMESTAMP_DATA'">
        <dcterms:modified rdf:datatype="http://www.w3.org/2001/XMLSchema#dateTime"><xsl:call-template name="timestamp"/></dcterms:modified>
      </xsl:when>

      <!-- Data update -->
      <xsl:when test="c:AnnotationType = 'UPDATE_DATA'">
        <!-- dcterms:modified is the data's timestamp when Eurostat gives one (above) -->
        <xsl:if test="not(../c:Annotation[c:AnnotationType = 'DISSEMINATION_TIMESTAMP_DATA'])">
          <dcterms:modified rdf:datatype="http://www.w3.org/2001/XMLSchema#dateTime"><xsl:call-template name="timestamp"/></dcterms:modified>
        </xsl:if>
        <prov:wasGeneratedBy>
          <prov:Activity rdf:about="#{generate-id(.)}-data-update">
            <rdfs:label>Data update</rdfs:label>
            <dcterms:type>data update</dcterms:type>
            <prov:endedAtTime rdf:datatype="http://www.w3.org/2001/XMLSchema#dateTime"><xsl:call-template name="timestamp"/></prov:endedAtTime>
          </prov:Activity>
        </prov:wasGeneratedBy>
      </xsl:when>

      <!-- Structure update -->
      <xsl:when test="c:AnnotationType = 'UPDATE_STRUCTURE'">
        <prov:wasGeneratedBy>
          <prov:Activity rdf:about="#{generate-id(.)}-structure-update">
            <rdfs:label>Structure update</rdfs:label>
            <dcterms:type>structure update</dcterms:type>
            <prov:endedAtTime rdf:datatype="http://www.w3.org/2001/XMLSchema#dateTime"><xsl:call-template name="timestamp"/></prov:endedAtTime>
          </prov:Activity>
        </prov:wasGeneratedBy>
      </xsl:when>

      <!-- Time coverage -->
      <!-- one period from both annotations, written at the first of the two -->
      <xsl:when test="c:AnnotationType = ('OBS_PERIOD_OVERALL_OLDEST', 'OBS_PERIOD_OVERALL_LATEST')">
        <xsl:if test="not(preceding-sibling::c:Annotation[c:AnnotationType = ('OBS_PERIOD_OVERALL_OLDEST', 'OBS_PERIOD_OVERALL_LATEST')])">
          <xsl:variable name="oldest" select="../c:Annotation[c:AnnotationType = 'OBS_PERIOD_OVERALL_OLDEST'][1]/c:AnnotationTitle"/>
          <xsl:variable name="latest" select="../c:Annotation[c:AnnotationType = 'OBS_PERIOD_OVERALL_LATEST'][1]/c:AnnotationTitle"/>
          <dcterms:temporal>
            <dcterms:PeriodOfTime>
              <xsl:if test="$oldest">
                <dcat:startDate>
                  <xsl:call-template name="period"><xsl:with-param name="value" select="string($oldest)"/></xsl:call-template>
                </dcat:startDate>
              </xsl:if>
              <xsl:if test="$latest">
                <dcat:endDate>
                  <xsl:call-template name="period"><xsl:with-param name="value" select="string($latest)"/></xsl:call-template>
                </dcat:endDate>
              </xsl:if>
            </dcterms:PeriodOfTime>
          </dcterms:temporal>
        </xsl:if>
      </xsl:when>

      <!-- Observation count -->
      <xsl:when test="c:AnnotationType = 'OBS_COUNT'">
        <dcterms:extent><xsl:value-of select="c:AnnotationTitle"/> observations</dcterms:extent>
      </xsl:when>

      <!-- Source dataset -->
      <xsl:when test="c:AnnotationType = 'DISSEMINATION_SOURCE_DATASET'">
        <xsl:call-template name="split-source-datasets">
          <xsl:with-param name="datasets" select="c:AnnotationTitle"/>
        </xsl:call-template>
      </xsl:when>

      <!-- Metadata links -->
      <xsl:when test="c:AnnotationType = 'ESMS_HTML' and c:AnnotationURL">
        <dcat:landingPage>
          <xsl:attribute name="rdf:resource"><xsl:value-of select="c:AnnotationURL"/></xsl:attribute>
        </dcat:landingPage>
      </xsl:when>

      <xsl:when test="c:AnnotationType = 'ESMS_SDMX' and c:AnnotationURL">
        <dcat:distribution>
          <dcat:Distribution>
            <dcterms:format>application/zip</dcterms:format>
            <dcat:downloadURL>
              <xsl:attribute name="rdf:resource"><xsl:value-of select="c:AnnotationURL"/></xsl:attribute>
            </dcat:downloadURL>
          </dcat:Distribution>
        </dcat:distribution>
      </xsl:when>

      <!-- Source institutions -->
      <xsl:when test="c:AnnotationType = 'SOURCE_INSTITUTIONS'">
        <xsl:for-each select="c:AnnotationText">
          <dcterms:publisher>
            <xsl:attribute name="xml:lang"><xsl:value-of select="@xml:lang"/></xsl:attribute>
            <xsl:value-of select="."/>
          </dcterms:publisher>
        </xsl:for-each>
      </xsl:when>
    </xsl:choose>
  </xsl:template>

  <!-- Template to split comma-separated source datasets -->
  <xsl:template name="split-source-datasets">
    <xsl:param name="datasets"/>
    <xsl:choose>
      <xsl:when test="contains($datasets, ',')">
        <!-- Process first dataset -->
        <xsl:variable name="first" select="normalize-space(substring-before($datasets, ','))"/>
        <dcterms:source>
          <xsl:attribute name="rdf:resource">../df/<xsl:value-of select="translate($first, 'ABCDEFGHIJKLMNOPQRSTUVWXYZ', 'abcdefghijklmnopqrstuvwxyz')"/>#df</xsl:attribute>
        </dcterms:source>
        <!-- Recursively process remaining datasets -->
        <xsl:call-template name="split-source-datasets">
          <xsl:with-param name="datasets" select="substring-after($datasets, ',')"/>
        </xsl:call-template>
      </xsl:when>
      <xsl:otherwise>
        <!-- Process single/last dataset -->
        <xsl:variable name="dataset" select="normalize-space($datasets)"/>
        <xsl:if test="$dataset != ''">
          <dcterms:source>
            <xsl:attribute name="rdf:resource">../df/<xsl:value-of select="translate($dataset, 'ABCDEFGHIJKLMNOPQRSTUVWXYZ', 'abcdefghijklmnopqrstuvwxyz')"/>#df</xsl:attribute>
          </dcterms:source>
        </xsl:if>
      </xsl:otherwise>
    </xsl:choose>
  </xsl:template>

  <!-- Template to handle structure references -->
  <xsl:template match="s:Structure">
    <!-- Extract dataset ID from URN like urn:sdmx:org.sdmx.infomodel.datastructure.DataStructure=ESTAT:TAG00038(27.0) -->
    <xsl:variable name="datasetId">
      <xsl:choose>
        <xsl:when test="contains(., '=ESTAT:')">
          <xsl:variable name="after-estat" select="substring-after(., '=ESTAT:')"/>
          <xsl:choose>
            <xsl:when test="contains($after-estat, '(')">
              <xsl:value-of select="translate(substring-before($after-estat, '('), 'ABCDEFGHIJKLMNOPQRSTUVWXYZ', 'abcdefghijklmnopqrstuvwxyz')"/>
            </xsl:when>
            <xsl:otherwise>
              <xsl:value-of select="translate($after-estat, 'ABCDEFGHIJKLMNOPQRSTUVWXYZ', 'abcdefghijklmnopqrstuvwxyz')"/>
            </xsl:otherwise>
          </xsl:choose>
        </xsl:when>
        <xsl:otherwise>
          <xsl:value-of select="."/>
        </xsl:otherwise>
      </xsl:choose>
    </xsl:variable>

    <xsl:if test="$datasetId != ''">
      <dcterms:conformsTo>
        <xsl:attribute name="rdf:resource">../ds/<xsl:value-of select="$datasetId"/>#ds</xsl:attribute>
      </dcterms:conformsTo>
    </xsl:if>
  </xsl:template>

  <!-- An annotation's timestamp as xsd:dateTime: Eurostat writes the zone as +0100, XSD has +01:00. -->
  <xsl:template name="timestamp">
    <xsl:value-of select="replace(c:AnnotationTitle, '([+-][0-9]{2})([0-9]{2})$', '$1:$2')"/>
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
