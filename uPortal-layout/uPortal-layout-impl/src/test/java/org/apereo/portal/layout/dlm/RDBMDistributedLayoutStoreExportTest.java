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
package org.apereo.portal.layout.dlm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.util.Collections;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.portlet.dao.IPortletEntityDao;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletPreference;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.utils.IFragmentDefinitionUtils;
import org.apereo.portal.utils.Tuple;
import org.junit.Before;
import org.junit.Test;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.test.util.ReflectionTestUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * The layout export of a user who doesn't own a fragment: the preferences of a portlet on the
 * user's own layout are exported, and the layout's node ids are not.
 */
public class RDBMDistributedLayoutStoreExportTest {
    private static final int USER_ID = 7;
    private static final String USER_NAME = "zoe";
    private static final String PROFILE_FNAME = "default";

    private final RDBMDistributedLayoutStore store = new RDBMDistributedLayoutStore();
    private final IPerson person = mock(IPerson.class);
    private final IUserProfile profile = mock(IUserProfile.class);

    @Before
    public void setUp() throws Exception {
        when(person.getID()).thenReturn(USER_ID);
        when(person.getUserName()).thenReturn(USER_NAME);
        when(person.getAttribute(IPerson.USERNAME)).thenReturn(USER_NAME);
        when(profile.getProfileFname()).thenReturn(PROFILE_FNAME);

        // The user has layout rows
        final JdbcOperations jdbcOperations = mock(JdbcOperations.class);
        when(jdbcOperations.queryForObject(anyString(), eq(Integer.class), any())).thenReturn(4);
        ReflectionTestUtils.setField(store, "jdbcOperations", jdbcOperations);
        ReflectionTestUtils.setField(store, "nodeReferenceFactory", new NodeReferenceFactory());

        // The user's own layout: a tab with a column that holds the weather portlet, node n3
        final Document document =
                DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        final Element layout = document.createElement("layout");
        layout.setAttribute(Constants.NS_DECL, Constants.NS_URI);
        document.appendChild(layout);
        final Element tab = folder(document, "s1", "Home", "regular");
        layout.appendChild(tab);
        final Element column = folder(document, "s2", "Column", "regular");
        tab.appendChild(column);
        final Element channel = document.createElement("channel");
        channel.setAttribute("ID", "n3");
        channel.setAttribute("chanID", "12");
        channel.setAttribute("fname", "weather");
        channel.setAttribute("hidden", "false");
        channel.setAttribute("immutable", "false");
        channel.setAttribute("unremovable", "false");
        column.appendChild(channel);

        // The store reads the layout from this cache before it goes to the database
        final Cache<Tuple<String, String>, Document> layoutCache =
                CacheBuilder.newBuilder().build();
        layoutCache.put(new Tuple<>(USER_NAME, PROFILE_FNAME), document);
        store.setLayoutImportExportCache(layoutCache);

        // The portlet's entity has the preference color=red
        final IPortletPreference preference = mock(IPortletPreference.class);
        when(preference.getName()).thenReturn("color");
        when(preference.getValues()).thenReturn(new String[] {"red"});
        final IPortletEntity entity = mock(IPortletEntity.class);
        when(entity.getLayoutNodeId()).thenReturn("n3");
        when(entity.getPortletPreferences()).thenReturn(Collections.singletonList(preference));
        final IPortletEntityDao portletEntityDao = mock(IPortletEntityDao.class);
        when(portletEntityDao.getPortletEntitiesForUser(USER_ID))
                .thenReturn(Collections.singleton(entity));
        store.setPortletEntityDao(portletEntityDao);

        // Zoe doesn't own a fragment and has no stylesheet preferences
        store.setFragmentDefinitionUtils(mock(IFragmentDefinitionUtils.class));
        store.setStylesheetDescriptorDao(mock(IStylesheetDescriptorDao.class));
        store.setStylesheetUserPreferencesDao(mock(IStylesheetUserPreferencesDao.class));
    }

    @Test
    public void exportHasThePreferencesOfAPortletOnTheUsersOwnLayout() {
        final org.dom4j.Element exported = store.exportLayout(person, profile);

        final org.dom4j.Element entry =
                (org.dom4j.Element) exported.selectSingleNode("preferences/entry");
        assertNotNull("an entry for the weather portlet's preference", entry);
        assertEquals("weather", entry.attributeValue("channel"));
        assertEquals("color", entry.attributeValue("name"));
        assertEquals("red", entry.elementText("value"));
        assertEquals(USER_NAME + ":/layout/folder/folder/channel", entry.attributeValue("entity"));
    }

    @Test
    public void exportLeavesOutTheNodeIds() {
        final org.dom4j.Element exported = store.exportLayout(person, profile);

        assertNull(exported.selectSingleNode("//@ID"));
    }

    private static Element folder(Document document, String id, String name, String type) {
        final Element folder = document.createElement("folder");
        folder.setAttribute("ID", id);
        folder.setAttribute("name", name);
        folder.setAttribute("type", type);
        folder.setAttribute("hidden", "false");
        folder.setAttribute("immutable", "false");
        folder.setAttribute("unremovable", "false");
        return folder;
    }
}
