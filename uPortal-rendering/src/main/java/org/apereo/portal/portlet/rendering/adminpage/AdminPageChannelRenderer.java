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
package org.apereo.portal.portlet.rendering.adminpage;

import java.util.Locale;
import javax.portlet.WindowState;
import javax.servlet.http.HttpServletRequest;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.portlet.rendering.channel.PortalChannelRenderer;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.util.HtmlUtils;

/**
 * Renders the channel of an admin page. When the admin servlet forwards a page's content to the
 * portal page ({@link #setContent}), the page's own channel shows that content. In every other
 * case, such as a tab that holds the channel next to other portlets, it shows a link to the page.
 */
@Component
public class AdminPageChannelRenderer implements PortalChannelRenderer {

    private static final String CONTENT_ATTRIBUTE =
            AdminPageChannelRenderer.class.getName() + ".CONTENT";

    /** The text of the link, with the definition's title as its argument. */
    static final String OPEN_MESSAGE = "admin.page.open";

    private final AdminPageRegistry adminPageRegistry;
    private final MessageSource messageSource;
    private final LocaleResolver localeResolver;

    @Autowired
    public AdminPageChannelRenderer(
            AdminPageRegistry adminPageRegistry,
            MessageSource messageSource,
            LocaleResolver localeResolver) {
        this.adminPageRegistry = adminPageRegistry;
        this.messageSource = messageSource;
        this.localeResolver = localeResolver;
    }

    /**
     * Gives the request the content that the page's channel will show.
     *
     * @param page the page's path under {@code /admin/}
     * @param html the content, already escaped
     */
    public static void setContent(HttpServletRequest request, String page, String html) {
        request.setAttribute(CONTENT_ATTRIBUTE, new Content(page, html));
    }

    /** The content that {@link #setContent} gave the request for the page, or {@code null}. */
    public static @Nullable String getContent(HttpServletRequest request, String page) {
        final Object content = request.getAttribute(CONTENT_ATTRIBUTE);
        return content instanceof Content && ((Content) content).page.equals(page)
                ? ((Content) content).html
                : null;
    }

    @Override
    public boolean supports(IPortletWindow portletWindow) {
        return adminPageRegistry.getPage(getDefinition(portletWindow)) != null;
    }

    @Override
    public String render(HttpServletRequest request, IPortletWindow portletWindow) {
        if (WindowState.MINIMIZED.equals(portletWindow.getWindowState())) {
            return "";
        }
        final IPortletDefinition definition = getDefinition(portletWindow);
        final String page = adminPageRegistry.getPage(definition);
        if (page == null) {
            throw new IllegalArgumentException(definition.getFName() + " is not an admin page");
        }
        final String content = getContent(request, page);
        if (content != null) {
            return content;
        }
        final Locale locale = localeResolver.resolveLocale(request);
        final String text =
                messageSource.getMessage(
                        OPEN_MESSAGE,
                        new Object[] {definition.getTitle(locale.toString())},
                        locale);
        return "<a href=\""
                + escape(request.getContextPath() + AdminPageRegistry.ADMIN_PATH + page)
                + "\">"
                + escape(text)
                + "</a>";
    }

    private static IPortletDefinition getDefinition(IPortletWindow portletWindow) {
        return portletWindow.getPortletEntity().getPortletDefinition();
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value, "UTF-8");
    }

    private static final class Content {
        private final String page;
        private final String html;

        private Content(String page, String html) {
            this.page = page;
            this.html = html;
        }
    }
}
