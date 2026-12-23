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
package org.apereo.portal.rest.search;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.store.Directory;
import org.apereo.portal.index.PortalSearchIndexer;
import org.apereo.portal.index.SearchField;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlets.search.PortletRegistryUtil;
import org.junit.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

public class PortletsSearchStrategyTest {

    @Test
    public void testFindsAPortletByTheStartOfAWordInItsTitle() throws Exception {
        final IPortletDefinition weather = mock(IPortletDefinition.class);
        when(weather.getFName()).thenReturn("weather");
        when(weather.getTitle()).thenReturn("Weather Forecast");
        final IPortletDefinitionRegistry registry = mock(IPortletDefinitionRegistry.class);
        when(registry.getPortletDefinitionByFname("weather")).thenReturn(weather);
        final PortletRegistryUtil registryUtil = mock(PortletRegistryUtil.class);
        when(registryUtil.buildPortletUrl(any(), any())).thenReturn("/uPortal/p/weather");

        try (Directory directory = new ByteBuffersDirectory()) {
            try (IndexWriter writer =
                    new IndexWriter(directory, new IndexWriterConfig(new StandardAnalyzer()))) {
                writer.addDocument(document("weather", "Weather Forecast"));
                writer.addDocument(document("calendar", "Calendar"));
            }
            final PortletsSearchStrategy strategy = new PortletsSearchStrategy();
            strategy.setDisplayFavoriteFlag(false);
            strategy.setDisplayScore(false);
            ReflectionTestUtils.setField(strategy, "directory", directory);
            ReflectionTestUtils.setField(strategy, "portletDefinitionRegistry", registry);
            ReflectionTestUtils.setField(strategy, "portletRegistryUtil", registryUtil);
            strategy.init();

            final List<?> results = strategy.search("forec", new MockHttpServletRequest());

            assertEquals(1, results.size());
            final Map<?, ?> result = (Map<?, ?>) results.get(0);
            assertEquals("weather", result.get("fname"));
            assertEquals("/uPortal/p/weather", result.get("url"));
        }
    }

    private static Document document(String fname, String title) {
        final Document document = new Document();
        document.add(
                new TextField(PortalSearchIndexer.LUCENE_DOC_ID_FIELD, fname, Field.Store.YES));
        document.add(new TextField(SearchField.FNAME.getValue(), fname, Field.Store.YES));
        document.add(new TextField(SearchField.TITLE.getValue(), title, Field.Store.YES));
        return document;
    }
}
