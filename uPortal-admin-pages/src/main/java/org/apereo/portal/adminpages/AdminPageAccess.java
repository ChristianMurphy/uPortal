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
package org.apereo.portal.adminpages;

import java.util.List;
import java.util.stream.Collectors;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlet.rendering.adminpage.AdminPageRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Decides who may use an admin page: whoever may see the portlet that the page replaces. A site
 * grants and revokes access where it always did, on the portlet definition.
 */
@Component
public class AdminPageAccess {

    private final AdminPageRegistry adminPageRegistry;
    private final IPortletDefinitionRegistry portletDefinitionRegistry;
    private final IAuthorizationService authorizationService;

    public AdminPageAccess(
            AdminPageRegistry adminPageRegistry,
            IPortletDefinitionRegistry portletDefinitionRegistry,
            IAuthorizationService authorizationService) {
        this.adminPageRegistry = adminPageRegistry;
        this.portletDefinitionRegistry = portletDefinitionRegistry;
        this.authorizationService = authorizationService;
    }

    /**
     * The definition that lets the person use the page, or {@code null} when they may not. A site
     * can have published the portlet more than once. The definition whose fname is the page's path
     * comes first, then the others.
     */
    @Nullable IPortletDefinition findDefinition(String page, IPerson person) {
        final List<IPortletDefinition> definitions =
                portletDefinitionRegistry.getAllPortletDefinitions().stream()
                        .filter(definition -> page.equals(adminPageRegistry.getPage(definition)))
                        .collect(Collectors.toList());
        if (definitions.isEmpty()) {
            return null;
        }
        final EntityIdentifier identity = person.getEntityIdentifier();
        final IAuthorizationPrincipal principal =
                authorizationService.newPrincipal(identity.getKey(), identity.getType());
        IPortletDefinition result = null;
        for (final IPortletDefinition definition : definitions) {
            if ((result == null || page.equals(definition.getFName()))
                    && principal.canRender(definition.getPortletDefinitionId().getStringId())) {
                result = definition;
            }
        }
        return result;
    }
}
