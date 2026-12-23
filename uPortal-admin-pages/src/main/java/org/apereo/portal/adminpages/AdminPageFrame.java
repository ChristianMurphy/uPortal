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

import java.util.Locale;
import org.apereo.portal.i18n.LocaleDirection;

/** What {@code layout.html} and {@link AdminPageView} need to know about the current page. */
public class AdminPageFrame {

    /** The request attribute, and so the variable in the templates. */
    static final String ATTRIBUTE = "adminPage";

    /** The stylesheet's name in the build manifest of uPortal-webcomponents. */
    static final String STYLESHEET = "up-admin-pages";

    private final String page;
    private final String fname;
    private final String stylesheet;
    private final Locale locale;

    AdminPageFrame(String page, String fname, String stylesheet, Locale locale) {
        this.page = page;
        this.fname = fname;
        this.stylesheet = stylesheet;
        this.locale = locale;
    }

    /** The page's path under {@code /admin/}. */
    public String getPage() {
        return page;
    }

    /** The portlet definition whose channel shows the page. */
    public String getFname() {
        return fname;
    }

    /** The URL of the pages' stylesheet. */
    public String getStylesheet() {
        return stylesheet;
    }

    /** The user's language, for the {@code lang} attribute. */
    public String getLanguage() {
        return locale.toLanguageTag();
    }

    /** {@code ltr} or {@code rtl}, for the {@code dir} attribute. */
    public String getDirection() {
        return LocaleDirection.of(locale);
    }
}
