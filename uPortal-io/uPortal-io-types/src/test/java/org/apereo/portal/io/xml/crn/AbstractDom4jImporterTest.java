/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.io.xml.crn;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.StringReader;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamReader;
import javax.xml.transform.stax.StAXSource;
import org.apereo.portal.utils.Tuple;
import org.dom4j.Element;
import org.junit.jupiter.api.Test;

/** What an importer gets from a data file */
public class AbstractDom4jImporterTest {
    private static final String LAYOUT =
            """
            <!-- before --><layout xmlns:dlm="http://example.org/dlm" username="ada" dlm:owner="x">
                <!-- a tab -->
                <folder ID="s2" name="A &amp; B" title='"q"'><![CDATA[<b>]]> text &lt;</folder>
                <?note keep this?><plain xmlns="http://example.org/other"><in xmlns=""/></plain>
            </layout><!-- after -->""";

    private final XMLInputFactory factory = XMLInputFactory.newFactory();
    private final AbstractDom4jImporter importer =
            new AbstractDom4jImporter() {
                @Override
                protected void importDataElement(Tuple<String, Element> data) {}
            };

    private Element read(String xml) throws Exception {
        return importer.unmarshal(
                        new StAXSource(factory.createXMLEventReader(new StringReader(xml))))
                .getSecond();
    }

    @Test
    public void keepsAllThatIsInTheElement() throws Exception {
        assertEquals(
                """
                <layout xmlns:dlm="http://example.org/dlm" dlm:owner="x" username="ada">
                    <!-- a tab -->
                    <folder ID="s2" name="A &amp; B" title="&quot;q&quot;"><![CDATA[<b>]]> text &lt;</folder>
                    <?note keep this?><plain xmlns="http://example.org/other"><in xmlns=""></in></plain>
                </layout>""",
                read(LAYOUT).asXML());
    }

    @Test
    public void readsOnlyTheElementThatTheReaderStandsAt() throws Exception {
        final XMLStreamReader reader =
                factory.createXMLStreamReader(new StringReader("<a><b><c/>1</b><d/></a>"));
        reader.nextTag();
        reader.nextTag();

        assertEquals(
                "<b><c/>1</b>", importer.unmarshal(new StAXSource(reader)).getSecond().asXML());

        reader.nextTag();
        assertEquals("d", reader.getLocalName());
    }

    @Test
    public void refusesAFileWithMoreAfterTheElement() {
        assertThrows(RuntimeException.class, () -> read("<layout/><layout/>"));
    }
}
