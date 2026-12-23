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

import javax.portlet.PortletRequest;
import org.apereo.portal.spring.webflow.context.portlet.DefaultFlowUrlHandler;

/**
 * Starts a new flow for a link that opens something in particular. Without this, a user who comes
 * back to a portlet continues the flow they left there, and the link would be ignored.
 *
 * <p>A link is a request with the {@linkplain #setLinkParameter link parameter} and without the key
 * of a flow, which every form and link of the flow itself has.
 */
public class LinkFlowUrlHandler extends DefaultFlowUrlHandler {

    /** The name of the parameter in {@link DefaultFlowUrlHandler}. */
    private static final String EXECUTION_PARAMETER = "execution";

    private String linkParameter;

    /** The parameter that only a link from outside the flow has. */
    public void setLinkParameter(String linkParameter) {
        this.linkParameter = linkParameter;
    }

    @Override
    public String getFlowExecutionKey(PortletRequest request) {
        final boolean isLink =
                request.getParameter(linkParameter) != null
                        && request.getParameter(EXECUTION_PARAMETER) == null;
        return isLink ? null : super.getFlowExecutionKey(request);
    }
}
