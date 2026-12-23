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
package org.apereo.portal.adminpages.groupsmanager;

import java.util.function.BiPredicate;
import javax.servlet.http.HttpServletRequest;
import org.apereo.portal.portlets.groupadmin.GroupAdministrationHelper;
import org.apereo.portal.portlets.groupadmin.GroupForm;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Finds the group of a request, and answers 404 or 403 when it doesn't exist or isn't allowed. */
@Component
class GroupAccess {

    private final GroupAdministrationHelper helper;
    private final IPersonManager personManager;

    GroupAccess(GroupAdministrationHelper helper, IPersonManager personManager) {
        this.helper = helper;
        this.personManager = personManager;
    }

    IPerson getPerson(HttpServletRequest request) {
        final IPerson person = personManager.getPerson(request);
        if (person == null) {
            // AdminPageAccessInterceptor lets only a known person in
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return person;
    }

    GroupForm getViewableGroup(HttpServletRequest request, String key) {
        return getGroup(request, key, helper::canViewGroup);
    }

    GroupForm getEditableGroup(HttpServletRequest request, String key) {
        return getGroup(request, key, helper::canEditGroup);
    }

    GroupForm getDeletableGroup(HttpServletRequest request, String key) {
        return getGroup(request, key, helper::canDeleteGroup);
    }

    /** A group in which the user may create another. */
    GroupForm getParentGroup(HttpServletRequest request, String key) {
        return getGroup(request, key, helper::canCreateMemberGroup);
    }

    private GroupForm getGroup(
            HttpServletRequest request, String key, BiPredicate<IPerson, String> permission) {
        if (!permission.test(getPerson(request), key)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        try {
            return helper.getGroupForm(key);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, null, e);
        }
    }
}
