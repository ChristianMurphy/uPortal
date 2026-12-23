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
package org.apereo.portal.layout.dlm;

/**
 * The audience of a fragment names a group that no longer exists. Nobody can tell who was a member,
 * so the answer isn't "no": under a NOT, that would show the fragment to more people than before.
 */
public class MissingGroupException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public MissingGroupException(String groupName, String groupKey) {
        super("The group '" + groupName + "' (key " + groupKey + ") doesn't exist");
    }
}
