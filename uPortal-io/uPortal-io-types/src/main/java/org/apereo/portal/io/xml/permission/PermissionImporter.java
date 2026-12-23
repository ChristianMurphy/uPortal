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
package org.apereo.portal.io.xml.permission;

import org.apereo.portal.io.xml.crn.CernunnosDataImporter;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.utils.Tuple;
import org.dom4j.Element;
import org.springframework.beans.factory.ObjectFactory;

/**
 * Runs an import script that writes to UP_PERMISSION in its own transaction. After the script, also
 * when it failed, the authorization service forgets its cached permission sets and answers.
 */
public class PermissionImporter extends CernunnosDataImporter {
    private ObjectFactory<IAuthorizationService> authorizationServiceFactory;

    /**
     * Takes a factory, because the importers must not create the authorization service. It reads
     * the targets of the import permission from the service that collects the importers and
     * exporters, and that service has an empty list until it has them all.
     */
    public void setAuthorizationServiceFactory(
            ObjectFactory<IAuthorizationService> authorizationServiceFactory) {
        this.authorizationServiceFactory = authorizationServiceFactory;
    }

    @Override
    protected void importDataElement(Tuple<String, Element> data) {
        try {
            super.importDataElement(data);
        } finally {
            this.authorizationServiceFactory.getObject().forgetPermissionDecisions();
        }
    }
}
