<?xml version='1.0' encoding='utf-8'?>

<xsl:stylesheet
   xmlns:xsl='http://www.w3.org/1999/XSL/Transform'
   xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
   xmlns:dcterms="http://purl.org/dc/terms/"
   xmlns:rdfs="http://www.w3.org/2000/01/rdf-schema#"
   xmlns:qb="http://purl.org/linked-data/cube#"
   xmlns:skos="http://www.w3.org/2004/02/skos/core#"
   xmlns:foaf="http://xmlns.com/foaf/0.1/"
   xmlns:prov="http://www.w3.org/ns/prov#"
   xmlns:hydra="http://www.w3.org/ns/hydra/core#"
   xmlns:sh="http://www.w3.org/ns/shacl#"
   xmlns:m="http://www.sdmx.org/resources/sdmxml/schemas/v3_0/message"
   xmlns:s="http://www.sdmx.org/resources/sdmxml/schemas/v3_0/structure"
   xmlns:c="http://www.sdmx.org/resources/sdmxml/schemas/v3_0/common"
   xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
   version='1.0'>

  <xsl:output method='xml' encoding='utf-8'/>

  <!-- The dataset's titles, which the structure message does not have; empty where unknown -->
  <xsl:param name="title-en" select="''"/>
  <xsl:param name="title-fr" select="''"/>
  <xsl:param name="title-de" select="''"/>
  <!-- The codes the dataset uses (UsedCodes.toXml), and which part could not be read: codes, names -->
  <xsl:param name="used" select="/.."/>
  <xsl:param name="missing" select="''"/>

  <xsl:variable name="lowercase" select="'abcdefghijklmnopqrstuvwxyz'" />
  <xsl:variable name="uppercase" select="'ABCDEFGHIJKLMNOPQRSTUVWXYZ'" />

  <!-- Template to convert URN to relative /cl URI -->
  <!-- Input: urn:sdmx:org.sdmx.infomodel.codelist.Codelist=ESTAT:FREQ(3.7) -->
  <!-- Output: ../cl/freq#cl-FREQ -->
  <xsl:template name="urn-to-cl-uri">
    <xsl:param name="urn"/>
    <xsl:if test="contains($urn, '=ESTAT:')">
      <xsl:variable name="after-estat" select="substring-after($urn, '=ESTAT:')"/>
      <xsl:variable name="codelist-id">
        <xsl:choose>
          <xsl:when test="contains($after-estat, '(')">
            <xsl:value-of select="substring-before($after-estat, '(')"/>
          </xsl:when>
          <xsl:otherwise>
            <xsl:value-of select="$after-estat"/>
          </xsl:otherwise>
        </xsl:choose>
      </xsl:variable>
      <xsl:value-of select="concat('../cl/', translate($codelist-id, $uppercase, $lowercase), '#cl-', $codelist-id)"/>
    </xsl:if>
  </xsl:template>



  <!-- Template to convert URN to relative /cs URI -->
  <!-- Input: urn:sdmx:org.sdmx.infomodel.conceptscheme.Concept=ESTAT:TAG00038(19.0).freq -->
  <!-- Output: ../cs/tag00038#concept-freq -->
  <xsl:template name="urn-to-cs-uri">
    <xsl:param name="urn"/>
    <xsl:if test="contains($urn, '=ESTAT:')">
      <xsl:variable name="after-estat" select="substring-after($urn, '=ESTAT:')"/>
      <xsl:variable name="scheme-and-concept">
        <xsl:choose>
          <xsl:when test="contains($after-estat, '(')">
            <xsl:variable name="after-version" select="substring-after($after-estat, ')')"/>
            <xsl:variable name="scheme-id" select="substring-before($after-estat, '(')"/>
            <xsl:variable name="concept-id" select="substring-after($after-version, '.')"/>
            <xsl:value-of select="concat('../cs/', translate($scheme-id, $uppercase, $lowercase), '#concept-', $concept-id)"/>
          </xsl:when>
          <xsl:otherwise>
            <xsl:value-of select="concat('../cs/', translate($after-estat, $uppercase, $lowercase))"/>
          </xsl:otherwise>
        </xsl:choose>
      </xsl:variable>
      <xsl:value-of select="$scheme-and-concept"/>
    </xsl:if>
  </xsl:template>

  <xsl:template match='m:Structure'>
    <rdf:RDF>
      <rdf:Description rdf:about="">
        <rdfs:comment>No guarantee of correctness! USE AT YOUR OWN RISK!</rdfs:comment>
        <dcterms:publisher>Eurostat (https://ec.europa.eu/eurostat) via Linked Eurostat</dcterms:publisher>
        <rdfs:seeAlso rdf:resource="../toc.rdf"/>
        <rdfs:seeAlso rdf:resource="../codelists.rdf"/>
        <rdfs:seeAlso rdf:resource="../feed.rdf"/>
        <rdfs:seeAlso rdf:resource="https://ec.europa.eu/eurostat/web/main/help/copyright-notice"/>
        <rdfs:seeAlso>
          <xsl:attribute name="rdf:resource">../cs/<xsl:value-of select="lower-case(//s:DataStructure/@id)"/></xsl:attribute>
        </rdfs:seeAlso>
        <rdfs:seeAlso>
          <xsl:attribute name="rdf:resource">../df/<xsl:value-of select="lower-case(//s:DataStructure/@id)"/></xsl:attribute>
        </rdfs:seeAlso>
        <rdfs:seeAlso>
          <xsl:attribute name="rdf:resource">../da/<xsl:value-of select="lower-case(//s:DataStructure/@id)"/></xsl:attribute>
        </rdfs:seeAlso>
        <rdfs:seeAlso>
          <xsl:attribute name="rdf:resource">../dc/<xsl:value-of select="lower-case(//s:DataStructure/@id)"/></xsl:attribute>
        </rdfs:seeAlso>
        <xsl:if test="$missing = 'codes'">
          <rdfs:comment xml:lang="en">The codes and periods this dataset uses could not be read from Eurostat just now, so they are missing here. The code lists have more codes than the dataset uses.</rdfs:comment>
        </xsl:if>
        <xsl:if test="$missing = 'names'">
          <rdfs:comment xml:lang="en">The names of the codes this dataset uses could not be read from Eurostat just now, so the codes are here without them. The code lists have the names.</rdfs:comment>
        </xsl:if>
        <foaf:topic rdf:resource="#ds"/>
        <prov:wasGeneratedBy rdf:resource="#transformation"/>
        <prov:wasAttributedTo rdf:resource="../index#estatwrap"/>
      </rdf:Description>

      <!-- PROV: Transformation activity -->
      <prov:Activity rdf:about="#transformation">
        <rdfs:label>SDMX to RDF Data Structure Transformation</rdfs:label>
        <prov:used>
          <xsl:attribute name="rdf:resource">https://ec.europa.eu/eurostat/api/dissemination/sdmx/3.0/structure/datastructure/ESTAT/<xsl:value-of select="//s:DataStructure/@id"/></xsl:attribute>
        </prov:used>
        <xsl:if test="$used//dim">
          <prov:used>
            <xsl:attribute name="rdf:resource">https://ec.europa.eu/eurostat/api/dissemination/sdmx/3.0/structure/dataconstraint/ESTAT/<xsl:value-of select="//s:DataStructure/@id"/></xsl:attribute>
          </prov:used>
        </xsl:if>
        <prov:wasAssociatedWith rdf:resource="../index#estatwrap"/>
        <dcterms:date rdf:datatype="http://www.w3.org/2001/XMLSchema#dateTime"><xsl:value-of select="current-dateTime()"/></dcterms:date>
      </prov:Activity>

      <!-- PROV: Agent (estatwrap service) -->
      <prov:SoftwareAgent rdf:about="../index#estatwrap">
        <rdfs:label>Linked Eurostat (estatwrap)</rdfs:label>
        <foaf:homepage rdf:resource="../"/>
        <dcterms:description>Service for converting Eurostat SDMX data to RDF</dcterms:description>
      </prov:SoftwareAgent>

      <!-- Process data structures -->
      <xsl:apply-templates select="m:Structures/s:DataStructures"/>
      <xsl:for-each select="m:Structures/s:DataStructures/s:DataStructure">
        <xsl:call-template name="search"/>
      </xsl:for-each>

      <!-- Process other elements -->
      <xsl:apply-templates/>
    </rdf:RDF>
  </xsl:template>

  <xsl:template match='m:Header'>
    <rdf:Description rdf:about="#header">
      <xsl:apply-templates/>
    </rdf:Description>
  </xsl:template>

  <xsl:template match='m:ID'>
    <dcterms:identifier><xsl:value-of select="."/></dcterms:identifier>
  </xsl:template>

  <xsl:template match='m:Prepared'>
    <dcterms:date rdf:datatype="http://www.w3.org/2001/XMLSchema#dateTime"><xsl:value-of select="."/></dcterms:date>
  </xsl:template>

  <!-- Template for DataStructures -->
  <xsl:template match='s:DataStructures'>
    <xsl:apply-templates/>
  </xsl:template>

  <xsl:template match='s:DataStructure'>
    <qb:DataStructureDefinition>
      <xsl:attribute name="rdf:about">#ds</xsl:attribute>

      <!-- Basic identifiers -->
      <dcterms:identifier><xsl:value-of select="@id"/></dcterms:identifier>
      <skos:notation><xsl:value-of select="@urn"/></skos:notation>
      <dcterms:creator><xsl:value-of select="@agencyID"/></dcterms:creator>
      <dcterms:hasVersion><xsl:value-of select="@version"/></dcterms:hasVersion>

      <!-- Link back to document -->
      <foaf:page rdf:resource=""/>

      <!-- Process names -->
      <xsl:apply-templates select="c:Name"/>

      <!-- PROV: Derived from original SDMX source -->
      <prov:wasDerivedFrom>
        <xsl:attribute name="rdf:resource">https://ec.europa.eu/eurostat/api/dissemination/sdmx/3.0/structure/datastructure/ESTAT/<xsl:value-of select="@id"/></xsl:attribute>
      </prov:wasDerivedFrom>
      <prov:wasGeneratedBy rdf:resource="#transformation"/>

      <!-- Process dimensions -->
      <xsl:apply-templates select="s:DataStructureComponents/s:DimensionList"/>

      <!-- Process attributes -->
      <xsl:apply-templates select="s:DataStructureComponents/s:AttributeList"/>

      <!-- Process measures -->
      <xsl:apply-templates select="s:DataStructureComponents/s:MeasureList"/>
    </qb:DataStructureDefinition>
  </xsl:template>

  <!-- The filters of the dataset, the same as at the end of /da/{id}, so that a client learns of
       them without loading the data. The patterns are DataFilter's (a test compares them). -->
  <xsl:template name="search">
    <xsl:variable name="id" select="translate(@id, $uppercase, $lowercase)"/>
    <xsl:variable name="dims" select="s:DataStructureComponents/s:DimensionList/*[self::s:Dimension or self::s:TimeDimension]"/>
    <qb:DataSet rdf:about="../da/{$id}#ds">
      <xsl:if test="$title-en != ''"><dcterms:title xml:lang="en"><xsl:value-of select="$title-en"/></dcterms:title></xsl:if>
      <xsl:if test="$title-fr != ''"><dcterms:title xml:lang="fr"><xsl:value-of select="$title-fr"/></dcterms:title></xsl:if>
      <xsl:if test="$title-de != ''"><dcterms:title xml:lang="de"><xsl:value-of select="$title-de"/></dcterms:title></xsl:if>
      <qb:structure rdf:resource="#ds"/>
      <hydra:search>
        <hydra:IriTemplate>
          <hydra:template>
            <xsl:value-of select="concat('../da/', $id, '{?')"/>
            <xsl:for-each select="$dims">
              <xsl:if test="position() &gt; 1">,</xsl:if>
              <xsl:value-of select="@id"/>
            </xsl:for-each>
            <xsl:text>}</xsl:text>
          </hydra:template>
          <hydra:variableRepresentation rdf:resource="http://www.w3.org/ns/hydra/core#BasicRepresentation"/>
          <rdfs:comment>Observations restricted by dimension codes (skos:Concept in the qb:codeList of each dimension; the code is what follows "#code-"), matched exactly by Eurostat. A comma lists alternatives (geo=DE,HU). TIME_PERIOD also takes ge:, gt:, le:, lt:, and + for a range (ge:2015+le:2020). No prefix matching and no filter on values: Eurostat supports neither.<xsl:if test="$used//dim"> Take the codes from sh:in, which has all that this dataset uses; the concepts in this document name them. A code list has more, and Eurostat answers 400 for a code the dataset does not use.</xsl:if></rdfs:comment>
          <xsl:for-each select="$dims">
            <xsl:variable name="dim" select="@id"/>
            <xsl:variable name="codes" select="$used//dim[@id = $dim]"/>
            <hydra:mapping>
              <hydra:IriTemplateMapping>
                <hydra:variable><xsl:value-of select="@id"/></hydra:variable>
                <hydra:required rdf:datatype="http://www.w3.org/2001/XMLSchema#boolean">false</hydra:required>
                <hydra:property rdf:resource="#dim-{@id}"/>
                <xsl:choose>
                  <xsl:when test="@id = 'TIME_PERIOD'">
                    <sh:pattern>^((ge|gt|le|lt):)?[0-9]{4}[0-9A-Z-]*([+,]((ge|gt|le|lt):)?[0-9]{4}[0-9A-Z-]*)*$</sh:pattern>
                    <skos:example>ge:2015</skos:example>
                    <xsl:if test="$codes">
                      <rdfs:comment xml:lang="en">The dataset has periods from <xsl:value-of select="$codes/@first"/> to <xsl:value-of select="$codes/@last"/>.</rdfs:comment>
                    </xsl:if>
                  </xsl:when>
                  <xsl:otherwise>
                    <sh:pattern>^[A-Za-z0-9_-]+(,[A-Za-z0-9_-]+)*$</sh:pattern>
                    <xsl:choose>
                      <xsl:when test="$codes/code">
                        <sh:in rdf:nodeID="in-{$dim}-1"/>
                      </xsl:when>
                      <xsl:when test="$codes">
                        <skos:example><xsl:value-of select="$codes/@example"/></skos:example>
                        <rdfs:comment xml:lang="en">The dataset uses <xsl:value-of select="$codes/@count"/> codes here, too many to list; they are among those of the dimension's qb:codeList.</rdfs:comment>
                      </xsl:when>
                    </xsl:choose>
                  </xsl:otherwise>
                </xsl:choose>
              </hydra:IriTemplateMapping>
            </hydra:mapping>
          </xsl:for-each>
          <hydra:operation>
            <hydra:Operation>
              <hydra:method>GET</hydra:method>
              <hydra:returns rdf:resource="http://purl.org/linked-data/cube#Observation"/>
            </hydra:Operation>
          </hydra:operation>
        </hydra:IriTemplate>
      </hydra:search>
    </qb:DataSet>
    <xsl:for-each select="$dims">
      <xsl:variable name="dim" select="@id"/>
      <xsl:variable name="list">
        <xsl:call-template name="urn-to-cl-uri">
          <xsl:with-param name="urn" select="s:LocalRepresentation/s:Enumeration"/>
        </xsl:call-template>
      </xsl:variable>
      <!-- the rdf:List of sh:in, and the concepts -->
      <xsl:for-each select="$used//dim[@id = $dim]/code">
        <rdf:Description rdf:nodeID="in-{$dim}-{position()}">
          <rdf:first><xsl:value-of select="@id"/></rdf:first>
          <xsl:choose>
            <xsl:when test="position() = last()">
              <rdf:rest rdf:resource="http://www.w3.org/1999/02/22-rdf-syntax-ns#nil"/>
            </xsl:when>
            <xsl:otherwise>
              <rdf:rest rdf:nodeID="in-{$dim}-{position() + 1}"/>
            </xsl:otherwise>
          </xsl:choose>
        </rdf:Description>
        <xsl:if test="@name and $list != ''">
          <rdf:Description rdf:about="{substring-before($list, '#')}#code-{@id}">
            <skos:notation><xsl:value-of select="@id"/></skos:notation>
            <skos:prefLabel xml:lang="en"><xsl:value-of select="@name"/></skos:prefLabel>
          </rdf:Description>
        </xsl:if>
      </xsl:for-each>
    </xsl:for-each>
  </xsl:template>

  <!-- Template for Names -->
  <xsl:template match='s:DataStructure/c:Name'>
    <rdfs:label>
      <xsl:attribute name="xml:lang"><xsl:value-of select="@xml:lang"/></xsl:attribute>
      <xsl:value-of select="."/>
    </rdfs:label>
  </xsl:template>

  <!-- Template for Dimensions -->
  <xsl:template match='s:DimensionList'>
    <xsl:apply-templates select="s:Dimension | s:TimeDimension"/>
  </xsl:template>

  <xsl:template match='s:Dimension | s:TimeDimension'>
    <qb:component>
      <qb:ComponentSpecification>
        <xsl:attribute name="rdf:about">#component-<xsl:value-of select="@id"/></xsl:attribute>
        <qb:dimension>
          <qb:DimensionProperty>
            <xsl:attribute name="rdf:about">#dim-<xsl:value-of select="@id"/></xsl:attribute>
            <xsl:if test="s:LocalRepresentation/s:Enumeration">
              <rdf:type rdf:resource="http://purl.org/linked-data/cube#CodedProperty"/>
            </xsl:if>
            <dcterms:identifier><xsl:value-of select="@id"/></dcterms:identifier>
            <xsl:if test="@position">
              <qb:order rdf:datatype="http://www.w3.org/2001/XMLSchema#integer"><xsl:value-of select="@position"/></qb:order>
            </xsl:if>
            <!-- The shared dimensions that /index names for area and period. Only geo: a second
                 country (partner, citizen) is not the area the figure is about. -->
            <xsl:choose>
              <xsl:when test="@id = 'geo'">
                <rdfs:subPropertyOf rdf:resource="http://purl.org/linked-data/sdmx/2009/dimension#refArea"/>
              </xsl:when>
              <xsl:when test="local-name() = 'TimeDimension' or @id = 'TIME_PERIOD'">
                <rdfs:subPropertyOf rdf:resource="http://purl.org/linked-data/sdmx/2009/dimension#refPeriod"/>
              </xsl:when>
            </xsl:choose>
            <!-- Add rdfs:range based on dimension type -->
            <xsl:choose>
              <xsl:when test="s:LocalRepresentation/s:Enumeration">
                <!-- Dimensions with code lists have range skos:Concept -->
                <rdfs:range rdf:resource="http://www.w3.org/2004/02/skos/core#Concept"/>
                <qb:codeList>
                  <xsl:attribute name="rdf:resource">
                    <xsl:call-template name="urn-to-cl-uri">
                      <xsl:with-param name="urn" select="s:LocalRepresentation/s:Enumeration"/>
                    </xsl:call-template>
                  </xsl:attribute>
                </qb:codeList>
              </xsl:when>
              <xsl:otherwise>
                <!-- Also the period: /da writes 2023, 2023-Q1 and 2023-01 as plain strings -->
                <rdfs:range rdf:resource="http://www.w3.org/2001/XMLSchema#string"/>
              </xsl:otherwise>
            </xsl:choose>
            <xsl:if test="s:ConceptIdentity">
              <qb:concept>
                <xsl:attribute name="rdf:resource">
                  <xsl:call-template name="urn-to-cs-uri">
                    <xsl:with-param name="urn" select="s:ConceptIdentity"/>
                  </xsl:call-template>
                </xsl:attribute>
              </qb:concept>
            </xsl:if>
          </qb:DimensionProperty>
        </qb:dimension>
      </qb:ComponentSpecification>
    </qb:component>
  </xsl:template>

  <!-- Template for Attributes -->
  <xsl:template match='s:AttributeList'>
    <xsl:apply-templates select="s:Attribute"/>
    <!-- Not Eurostat's: /da gives the flags that SDMX has a code for also as obsStatus -->
    <xsl:if test="s:Attribute/@id = 'OBS_FLAG'">
      <qb:component>
        <qb:ComponentSpecification rdf:about="#component-obsStatus">
          <qb:attribute rdf:resource="http://purl.org/linked-data/sdmx/2009/attribute#obsStatus"/>
          <qb:componentRequired rdf:datatype="http://www.w3.org/2001/XMLSchema#boolean">false</qb:componentRequired>
        </qb:ComponentSpecification>
      </qb:component>
    </xsl:if>
  </xsl:template>

  <xsl:template match='s:Attribute'>
    <qb:component>
      <qb:ComponentSpecification>
        <xsl:attribute name="rdf:about">#component-<xsl:value-of select="@id"/></xsl:attribute>
        <qb:attribute>
          <qb:AttributeProperty>
            <xsl:attribute name="rdf:about">#attr-<xsl:value-of select="@id"/></xsl:attribute>
            <dcterms:identifier><xsl:value-of select="@id"/></dcterms:identifier>
            <xsl:if test="s:LocalRepresentation/s:Enumeration">
              <qb:codeList>
                <xsl:attribute name="rdf:resource">
                  <xsl:call-template name="urn-to-cl-uri">
                    <xsl:with-param name="urn" select="s:LocalRepresentation/s:Enumeration"/>
                  </xsl:call-template>
                </xsl:attribute>
              </qb:codeList>
            </xsl:if>
            <xsl:if test="s:ConceptIdentity">
              <qb:concept>
                <xsl:attribute name="rdf:resource">
                  <xsl:call-template name="urn-to-cs-uri">
                    <xsl:with-param name="urn" select="s:ConceptIdentity"/>
                  </xsl:call-template>
                </xsl:attribute>
              </qb:concept>
            </xsl:if>
          </qb:AttributeProperty>
        </qb:attribute>
      </qb:ComponentSpecification>
    </qb:component>
  </xsl:template>

  <!-- Template for Measures -->
  <xsl:template match='s:MeasureList'>
    <xsl:apply-templates select="s:Measure"/>
  </xsl:template>

  <xsl:template match='s:Measure'>
    <qb:component>
      <qb:ComponentSpecification>
        <xsl:attribute name="rdf:about">#component-<xsl:value-of select="@id"/></xsl:attribute>
        <qb:measure>
          <qb:MeasureProperty>
            <xsl:attribute name="rdf:about">#measure-<xsl:value-of select="@id"/></xsl:attribute>
            <dcterms:identifier><xsl:value-of select="@id"/></dcterms:identifier>
            <xsl:if test="s:LocalRepresentation/s:TextFormat/@textType">
              <rdfs:range>
                <xsl:choose>
                  <!-- what /da writes, for every number -->
                  <xsl:when test="s:LocalRepresentation/s:TextFormat/@textType = ('Double', 'Integer')">
                    <xsl:attribute name="rdf:resource">http://www.w3.org/2001/XMLSchema#decimal</xsl:attribute>
                  </xsl:when>
                  <xsl:otherwise>
                    <xsl:attribute name="rdf:resource">http://www.w3.org/2001/XMLSchema#string</xsl:attribute>
                  </xsl:otherwise>
                </xsl:choose>
              </rdfs:range>
            </xsl:if>
            <xsl:if test="s:ConceptIdentity">
              <qb:concept>
                <xsl:attribute name="rdf:resource">
                  <xsl:call-template name="urn-to-cs-uri">
                    <xsl:with-param name="urn" select="s:ConceptIdentity"/>
                  </xsl:call-template>
                </xsl:attribute>
              </qb:concept>
            </xsl:if>
          </qb:MeasureProperty>
        </qb:measure>
      </qb:ComponentSpecification>
    </qb:component>
  </xsl:template>

  <xsl:template match="*"/>
</xsl:stylesheet>