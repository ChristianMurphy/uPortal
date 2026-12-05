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
import static org.junit.Assert.assertFalse;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.PreparedStatement;
import java.util.HashMap;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.junit.Before;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * Saving a layout whose folder holds a portlet that no longer exists: the portlet's node is
 * dropped, and the nodes after it in the folder are saved.
 */
public class RDBMDistributedLayoutStoreSaveStructureTest {
    private static final String DELETED = "1";
    private static final String EXISTING = "2";

    private final RDBMDistributedLayoutStore store = new RDBMDistributedLayoutStore();
    private final PreparedStatement structStmt = mock(PreparedStatement.class);
    private final PreparedStatement parmStmt = mock(PreparedStatement.class);

    /** Each saved row's NEXT_STRUCT_ID and CHLD_STRUCT_ID, by STRUCT_ID */
    private final Map<Integer, Integer> nextIds = new HashMap<>();

    private final Map<Integer, Integer> childIds = new HashMap<>();

    private Document document;

    @Before
    public void setUp() throws Exception {
        final IPortletDefinitionRegistry registry = mock(IPortletDefinitionRegistry.class);
        when(registry.getPortletDefinition(EXISTING)).thenReturn(mock(IPortletDefinition.class));
        store.setPortletDefinitionRegistry(registry);

        // saveStructure sets STRUCT_ID, NEXT_STRUCT_ID and CHLD_STRUCT_ID as parameters 1 to 3
        final int[] row = new int[3];
        doAnswer(
                        invocation -> {
                            final int index = invocation.getArgument(0);
                            if (index <= 3) {
                                row[index - 1] = invocation.getArgument(1);
                            }
                            return null;
                        })
                .when(structStmt)
                .setInt(anyInt(), anyInt());
        when(structStmt.executeUpdate())
                .thenAnswer(
                        invocation -> {
                            nextIds.put(row[0], row[1]);
                            childIds.put(row[0], row[2]);
                            return 1;
                        });

        document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        document.appendChild(document.createElement("layout"));
    }

    @Test
    public void deletedPortletKeepsTheNodesAfterIt() throws Exception {
        final Element column = folder("s1");
        column.appendChild(channel("n2", DELETED));
        column.appendChild(channel("n3", EXISTING));

        assertEquals(1, store.saveStructure(column, structStmt, parmStmt));

        assertEquals("the column's first child", Integer.valueOf(3), childIds.get(1));
        assertFalse("a row for the deleted portlet", nextIds.containsKey(2));
        assertEquals(Integer.valueOf(0), nextIds.get(3));
    }

    @Test
    public void twoDeletedPortletsInARowKeepTheNodesAfterThem() throws Exception {
        final Element column = folder("s1");
        column.appendChild(channel("n2", DELETED));
        column.appendChild(channel("n3", DELETED));
        column.appendChild(channel("n4", EXISTING));

        store.saveStructure(column, structStmt, parmStmt);

        assertEquals("the column's first child", Integer.valueOf(4), childIds.get(1));
        assertFalse(nextIds.containsKey(2));
        assertFalse(nextIds.containsKey(3));
    }

    @Test
    public void deletedPortletBetweenTwoOthersIsSkipped() throws Exception {
        final Element column = folder("s1");
        column.appendChild(channel("n2", EXISTING));
        column.appendChild(channel("n3", DELETED));
        column.appendChild(channel("n4", EXISTING));

        store.saveStructure(column, structStmt, parmStmt);

        assertEquals(Integer.valueOf(2), childIds.get(1));
        assertEquals("the node after the deleted portlet", Integer.valueOf(4), nextIds.get(2));
        assertFalse(nextIds.containsKey(3));
    }

    private Element folder(String id) {
        final Element folder = document.createElement("folder");
        folder.setAttribute("ID", id);
        folder.setAttribute("name", "Column");
        folder.setAttribute("type", "regular");
        folder.setAttribute("hidden", "false");
        folder.setAttribute("immutable", "false");
        folder.setAttribute("unremovable", "false");
        document.getDocumentElement().appendChild(folder);
        return folder;
    }

    private Element channel(String id, String chanId) {
        final Element channel = document.createElement("channel");
        channel.setAttribute("ID", id);
        channel.setAttribute("chanID", chanId);
        channel.setAttribute("hidden", "false");
        channel.setAttribute("immutable", "false");
        channel.setAttribute("unremovable", "false");
        return channel;
    }
}
