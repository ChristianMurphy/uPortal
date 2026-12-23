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
package org.apereo.portal.portlets.flow;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import javax.portlet.PortletSession;
import javax.portlet.RenderRequest;
import org.junit.Before;
import org.junit.Test;

public class LinkFlowUrlHandlerTest {

    private final RenderRequest request = mock(RenderRequest.class);
    private LinkFlowUrlHandler handler;

    @Before
    public void setUp() {
        handler = new LinkFlowUrlHandler();
        handler.setLinkParameter("editOwner");
        final PortletSession session = mock(PortletSession.class);
        when(session.getAttribute("execution")).thenReturn("e1s1");
        when(request.getPortletSession(false)).thenReturn(session);
    }

    @Test
    public void continuesTheFlowThatTheUserLeft() {
        assertEquals("e1s1", handler.getFlowExecutionKey(request));
    }

    @Test
    public void startsANewFlowForALink() {
        when(request.getParameter("editOwner")).thenReturn("UP_GROUPS");

        assertNull(handler.getFlowExecutionKey(request));
    }

    @Test
    public void continuesTheFlowOfAFormThatStillHasTheLinksParameter() {
        when(request.getParameter("editOwner")).thenReturn("UP_GROUPS");
        when(request.getParameter("execution")).thenReturn("e2s1");

        assertEquals("e2s1", handler.getFlowExecutionKey(request));
    }
}
