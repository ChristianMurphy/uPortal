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
package org.apereo.portal.adminpages.portaladministration;

import java.util.Objects;
import javax.servlet.http.HttpServletRequest;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPersonManager;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Lists links to the administration tools. */
@AdminPage("portal-administration")
public class PortalAdministrationController {

    static final String SKIN_FNAME = "dynamic-respondr-skin";

    private final IPortletDefinitionRegistry portletDefinitionRegistry;
    private final IPersonManager personManager;
    private final IAuthorizationService authorizationService;

    public PortalAdministrationController(
            IPortletDefinitionRegistry portletDefinitionRegistry,
            IPersonManager personManager,
            IAuthorizationService authorizationService) {
        this.portletDefinitionRegistry = portletDefinitionRegistry;
        this.personManager = personManager;
        this.authorizationService = authorizationService;
    }

    @GetMapping
    public String show(HttpServletRequest request, Model model) {
        model.addAttribute("skinSettings", canConfigureSkin(request));
        return "portal-administration/show";
    }

    private boolean canConfigureSkin(HttpServletRequest request) {
        final IPortletDefinition skin =
                portletDefinitionRegistry.getPortletDefinitionByFname(SKIN_FNAME);
        if (skin == null) {
            return false;
        }
        final EntityIdentifier identity =
                Objects.requireNonNull(personManager.getPerson(request)).getEntityIdentifier();
        return authorizationService
                .newPrincipal(identity.getKey(), identity.getType())
                .canConfigure(skin.getPortletDefinitionId().getStringId());
    }
}
