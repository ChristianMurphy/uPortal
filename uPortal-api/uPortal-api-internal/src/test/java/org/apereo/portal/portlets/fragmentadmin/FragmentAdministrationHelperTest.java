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
package org.apereo.portal.portlets.fragmentadmin;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Collections;
import javax.portlet.PortletRequest;
import org.apereo.portal.layout.dlm.ConfigurationLoader;
import org.apereo.portal.layout.dlm.FragmentDefinition;
import org.apereo.portal.security.IdentitySwapperManager;
import org.junit.Before;
import org.junit.Test;
import org.springframework.webflow.context.ExternalContext;
import org.springframework.webflow.execution.RequestContext;

public class FragmentAdministrationHelperTest {

    private FragmentAdministrationHelper helper;
    private IdentitySwapperManager identitySwapperManager;
    private PortletRequest portletRequest;
    private RequestContext requestContext;

    @Before
    public void setUp() {
        final FragmentDefinition fragment = mock(FragmentDefinition.class);
        when(fragment.getOwnerId()).thenReturn("staff-lo");
        final ConfigurationLoader configurationLoader = mock(ConfigurationLoader.class);
        when(configurationLoader.getFragments()).thenReturn(Collections.singletonList(fragment));
        identitySwapperManager = mock(IdentitySwapperManager.class);

        portletRequest = mock(PortletRequest.class);
        final ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getNativeRequest()).thenReturn(portletRequest);
        requestContext = mock(RequestContext.class);
        when(requestContext.getExternalContext()).thenReturn(externalContext);

        helper = new FragmentAdministrationHelper();
        helper.setConfigurationLoader(configurationLoader);
        helper.setIdentitySwapperManager(identitySwapperManager);
    }

    @Test
    public void swapsToTheOwnerOfAFragment() {
        assertEquals("yes", helper.swapToFragmentOwner("admin", "staff-lo", requestContext));
        verify(identitySwapperManager).impersonateUser(portletRequest, "admin", "staff-lo");
    }

    /** The form sends NONE when nothing was chosen. */
    @Test
    public void swapsToNobodyElse() {
        for (String owner : new String[] {"NONE", "", null, "student"}) {
            assertEquals("no", helper.swapToFragmentOwner("admin", owner, requestContext));
        }
        verifyNoInteractions(identitySwapperManager);
    }
}
