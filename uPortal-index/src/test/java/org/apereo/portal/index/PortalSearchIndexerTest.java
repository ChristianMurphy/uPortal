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
package org.apereo.portal.index;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexFormatTooOldException;
import org.apache.lucene.index.StoredFields;
import org.apache.lucene.store.FSDirectory;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.springframework.test.util.ReflectionTestUtils;

public class PortalSearchIndexerTest {

    /**
     * The files of an index that Lucene 8.11.4 wrote with the settings of PortalSearchIndexer. It
     * holds one portlet, deleted-portlet, which the registry of this test doesn't have.
     */
    private static final String[] LUCENE_8_INDEX = {"_0.cfe", "_0.cfs", "_0.si", "segments_1"};

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private final IPortletDefinitionRegistry registry = mock(IPortletDefinitionRegistry.class);
    private Path index;

    @Before
    public void setUp() {
        index = folder.getRoot().toPath();
        final IPortletDefinition weather = portlet("weather");
        final IPortletDefinition calendar = portlet("calendar");
        when(registry.getAllPortletDefinitions()).thenReturn(List.of(weather, calendar));
    }

    @Test
    public void testLucene8IndexIsBuiltAgain() throws Exception {
        for (String file : LUCENE_8_INDEX) {
            try (InputStream in = getClass().getResourceAsStream("/lucene-8-index/" + file)) {
                Files.copy(in, index.resolve(file));
            }
        }
        final Path otherFile = Files.writeString(index.resolve("README.txt"), "not Lucene's");
        try (FSDirectory directory = FSDirectory.open(index)) {
            assertThrows(IndexFormatTooOldException.class, () -> DirectoryReader.open(directory));

            indexer(directory).init();

            assertEquals(List.of("calendar", "weather"), indexedFnames(directory));
            assertTrue("Lucene's files only", Files.exists(otherFile));
        }
    }

    @Test
    public void testUpdateKeepsOneDocumentPerPortlet() throws Exception {
        try (FSDirectory directory = FSDirectory.open(index)) {
            final PortalSearchIndexer indexer = indexer(directory);
            indexer.init();
            indexer.updateIndex();

            assertEquals(List.of("calendar", "weather"), indexedFnames(directory));
        }
    }

    private PortalSearchIndexer indexer(FSDirectory directory) {
        final PortalSearchIndexer indexer = new PortalSearchIndexer();
        ReflectionTestUtils.setField(indexer, "portletRegistry", registry);
        ReflectionTestUtils.setField(indexer, "directory", directory);
        return indexer;
    }

    private static IPortletDefinition portlet(String fname) {
        final IPortletDefinition portlet = mock(IPortletDefinition.class);
        when(portlet.getFName()).thenReturn(fname);
        when(portlet.getName()).thenReturn(fname);
        when(portlet.getTitle()).thenReturn(fname);
        return portlet;
    }

    private static List<String> indexedFnames(FSDirectory directory) throws IOException {
        final List<String> fnames = new ArrayList<>();
        try (DirectoryReader reader = DirectoryReader.open(directory)) {
            // Documents that an update replaced count until a merge, so check the live ones
            assertEquals(2, reader.numDocs());
            final StoredFields storedFields = reader.storedFields();
            for (int doc = 0; doc < reader.maxDoc(); doc++) {
                final String fname = storedFields.document(doc).get(SearchField.FNAME.getValue());
                if (!fnames.contains(fname)) {
                    fnames.add(fname);
                }
            }
        }
        Collections.sort(fnames);
        return fnames;
    }
}
