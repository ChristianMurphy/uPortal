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

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.stream.XMLEventReader;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.transform.Source;
import javax.xml.transform.stax.StAXSource;
import org.apache.commons.lang3.StringUtils;
import org.apereo.portal.io.xml.IDataImporter;
import org.apereo.portal.io.xml.PortalDataKey;
import org.apereo.portal.utils.Tuple;
import org.apereo.portal.utils.threading.NoopLock;
import org.dom4j.Element;
import org.dom4j.io.DOMReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.oxm.Unmarshaller;
import org.springframework.oxm.XmlMappingException;
import org.springframework.util.xml.StaxUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

/** Generic dom4j import impl */
public abstract class AbstractDom4jImporter
        implements IDataImporter<Tuple<String, Element>>, Unmarshaller {
    protected final Logger logger = LoggerFactory.getLogger(getClass());

    private Set<PortalDataKey> dataKeys;
    private Lock lock = NoopLock.INSTANCE;

    public void setDataKeys(Set<PortalDataKey> dataKeys) {
        this.dataKeys = dataKeys;
    }

    /** Set if the import operation is thread-safe, defaults to true */
    public void setThreadSafe(boolean threadSafe) {
        if (threadSafe) {
            this.lock = NoopLock.INSTANCE;
        } else {
            this.lock = new ReentrantLock();
        }
    }

    @Override
    public Set<PortalDataKey> getImportDataKeys() {
        return this.dataKeys;
    }

    @Override
    public void importData(Tuple<String, Element> data) {
        // Have to make local reference since importLock is NOT immutable
        final Lock lock = this.lock;
        lock.lock();
        try {
            this.importDataElement(data);
        } finally {
            lock.unlock();
        }
    }

    protected abstract void importDataElement(Tuple<String, Element> data);

    @Override
    public Unmarshaller getUnmarshaller() {
        return this;
    }

    // ** Unmarshaller APIs **/

    @Override
    public boolean supports(Class<?> clazz) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Tuple<String, Element> unmarshal(Source source) throws IOException, XmlMappingException {
        // Convert the StAX XMLEventReader to a dom4j Element
        final Element node = convertToElement(source);
        return new Tuple<String, Element>(source.getSystemId(), node);
    }

    protected Element convertToElement(Source source) {
        if (source instanceof StAXSource) {
            final StAXSource staxSource = (StAXSource) source;

            final Document document;
            try {
                XMLStreamReader xmlStreamReader = staxSource.getXMLStreamReader();
                if (xmlStreamReader == null) {
                    final XMLEventReader xmlEventReader = staxSource.getXMLEventReader();
                    xmlStreamReader = StaxUtils.createEventStreamReader(xmlEventReader);
                }

                document = readDom(xmlStreamReader);
            } catch (XMLStreamException e) {
                throw new RuntimeException("Failed to parse StAX Reader into Dom4J Element", e);
            }
            final DOMReader domReader = new DOMReader();
            final org.dom4j.Document dom4JDocument = domReader.read(document);
            dom4JDocument.setName(source.getSystemId());
            return dom4JDocument.getRootElement();
        }

        throw new IllegalArgumentException(
                "Source of type " + source.getClass() + " is not supported");
    }

    /**
     * Reads the whole document, or only the element that the reader stands at. An identity
     * transformation of the JDK would leave out the comments.
     */
    private static Document readDom(XMLStreamReader reader) throws XMLStreamException {
        final Document document;
        try {
            final DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultNSInstance();
            document = factory.newDocumentBuilder().newDocument();
        } catch (ParserConfigurationException e) {
            throw new XMLStreamException(e);
        }

        final boolean whole = reader.getEventType() == XMLStreamConstants.START_DOCUMENT;
        Node parent = document;
        for (int event = reader.getEventType(); ; event = reader.next()) {
            switch (event) {
                case XMLStreamConstants.START_ELEMENT:
                    parent = parent.appendChild(readStartElement(reader, document));
                    break;
                case XMLStreamConstants.END_ELEMENT:
                    parent = parent.getParentNode();
                    if (parent == document && !whole) {
                        return document;
                    }
                    break;
                case XMLStreamConstants.CHARACTERS:
                case XMLStreamConstants.SPACE:
                    if (parent != document) {
                        parent.appendChild(document.createTextNode(reader.getText()));
                    }
                    break;
                case XMLStreamConstants.CDATA:
                    parent.appendChild(document.createCDATASection(reader.getText()));
                    break;
                case XMLStreamConstants.COMMENT:
                    parent.appendChild(document.createComment(reader.getText()));
                    break;
                case XMLStreamConstants.PROCESSING_INSTRUCTION:
                    parent.appendChild(
                            document.createProcessingInstruction(
                                    reader.getPITarget(), reader.getPIData()));
                    break;
                case XMLStreamConstants.ENTITY_REFERENCE:
                    parent.appendChild(document.createEntityReference(reader.getLocalName()));
                    break;
                case XMLStreamConstants.END_DOCUMENT:
                    return document;
                default:
                    // the start of the document and its DTD
                    break;
            }
        }
    }

    private static Node readStartElement(XMLStreamReader reader, Document document) {
        final org.w3c.dom.Element element =
                document.createElementNS(
                        reader.getNamespaceURI(),
                        qualifiedName(reader.getPrefix(), reader.getLocalName()));
        for (int i = 0; i < reader.getNamespaceCount(); i++) {
            final String prefix = reader.getNamespacePrefix(i);
            element.setAttributeNS(
                    XMLConstants.XMLNS_ATTRIBUTE_NS_URI,
                    StringUtils.isEmpty(prefix)
                            ? XMLConstants.XMLNS_ATTRIBUTE
                            : qualifiedName(XMLConstants.XMLNS_ATTRIBUTE, prefix),
                    reader.getNamespaceURI(i));
        }
        for (int i = 0; i < reader.getAttributeCount(); i++) {
            element.setAttributeNS(
                    reader.getAttributeNamespace(i),
                    qualifiedName(reader.getAttributePrefix(i), reader.getAttributeLocalName(i)),
                    reader.getAttributeValue(i));
        }
        return element;
    }

    private static String qualifiedName(String prefix, String localName) {
        return StringUtils.isEmpty(prefix) ? localName : prefix + ':' + localName;
    }
}
