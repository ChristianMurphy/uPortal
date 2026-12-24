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
package org.apereo.portal.persondir.support;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.utils.SourceFailures;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributeDaoFilter;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.MergingPersonAttributeDaoImpl;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Merges the attributes of all sources and leaves out a source that fails, as its superclass does,
 * and also notes the failure in {@link SourceFailures}. The superclass would log it with a stack
 * trace for each person.
 *
 * @since 6.0
 */
@NullMarked
public class FailureNotingMergingPersonAttributeDao extends MergingPersonAttributeDaoImpl {

    private Map<IPersonAttributeDao, String> sourceNames = Collections.emptyMap();

    /** The bean names of the sources, for the log. */
    public void setSourceNames(Map<IPersonAttributeDao, String> sourceNames) {
        this.sourceNames = sourceNames;
    }

    @Override
    protected @Nullable Set<IPersonAttributes> getAttributesFromDao(
            Map<String, List<Object>> seed,
            boolean isFirstQuery,
            IPersonAttributeDao currentlyConsidering,
            Set<IPersonAttributes> resultPeople,
            IPersonAttributeDaoFilter filter) {
        try {
            return super.getAttributesFromDao(
                    seed, isFirstQuery, currentlyConsidering, resultPeople, filter);
        } catch (RuntimeException e) {
            SourceFailures.add(nameOf(currentlyConsidering), e);
            if (!recoverExceptions || stopOnSuccess) {
                throw e;
            }
            return null;
        }
    }

    private String nameOf(IPersonAttributeDao source) {
        final String name = sourceNames.get(source);
        return name != null ? name : String.join(", ", source.getId());
    }
}
