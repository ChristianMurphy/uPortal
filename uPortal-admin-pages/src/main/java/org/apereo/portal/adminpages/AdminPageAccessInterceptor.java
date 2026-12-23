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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.util.Locale;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.rendering.webcomponent.WebComponentModuleResolver;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.url.LoginRefUrlEncoder;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.support.RequestContextUtils;

/**
 * Lets a request reach an admin page's controller only when the user may use that page ({@link
 * AdminPageAccess}). A guest is sent to sign in and comes back afterwards. Any other user gets 403.
 *
 * <p>The page is the first segment of the controller's mapping, not of the URL, so no spelling of
 * the URL gets one page's controller checked as another page. A mapping that doesn't start with a
 * page of {@code portlet.xml} is refused for everybody.
 */
@Component
public class AdminPageAccessInterceptor implements HandlerInterceptor {

    private final AdminPageAccess access;
    private final IPersonManager personManager;
    private final LoginRefUrlEncoder loginRefUrlEncoder;
    private final WebComponentModuleResolver moduleResolver;

    public AdminPageAccessInterceptor(
            AdminPageAccess access,
            IPersonManager personManager,
            @Qualifier("loginRefUrlEncoder") LoginRefUrlEncoder loginRefUrlEncoder,
            WebComponentModuleResolver moduleResolver) {
        this.access = access;
        this.personManager = personManager;
        this.loginRefUrlEncoder = loginRefUrlEncoder;
        this.moduleResolver = moduleResolver;
    }

    @Override
    @SuppressFBWarnings(
            value = "UNVALIDATED_REDIRECT",
            justification = "The target is the configured login URL, with this request as refUrl")
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        final IPerson person = personManager.getPerson(request);
        final String page = getPage(request);
        final IPortletDefinition definition =
                person != null ? access.findDefinition(page, person) : null;
        if (definition == null) {
            if (person == null || person.isGuest()) {
                response.sendRedirect(loginRefUrlEncoder.encodeLoginAndRefUrl(request));
            } else {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
            }
            return false;
        }
        final Locale locale = RequestContextUtils.getLocale(request);
        request.setAttribute(
                AdminPageFrame.ATTRIBUTE,
                new AdminPageFrame(
                        page,
                        definition.getFName(),
                        moduleResolver.resolve(request, AdminPageFrame.STYLESHEET),
                        locale));
        return true;
    }

    /** The first segment of the mapping of the controller that the request was matched with. */
    private static String getPage(HttpServletRequest request) {
        final String mapping =
                String.valueOf(
                        request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
        return mapping.startsWith("/") ? mapping.split("/", 3)[1] : "";
    }
}
