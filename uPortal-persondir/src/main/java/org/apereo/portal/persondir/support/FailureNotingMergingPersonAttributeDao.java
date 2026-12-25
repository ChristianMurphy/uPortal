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

import java.time.Duration;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.utils.SourceFailures;
import org.apereo.portal.utils.SourceGate;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributeDaoFilter;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.MergingPersonAttributeDaoImpl;
import org.apereo.services.persondir.support.NamedPersonImpl;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Merges the attributes of all sources and leaves out a source that fails, as its superclass does,
 * and also notes the failure in {@link SourceFailures}. The superclass would log it with a stack
 * trace for each person. A source that can't be reached is left out for everybody for a while (see
 * {@link SourceGate}).
 *
 * <p>If two sources write the name of one person in different case, it stays one person.
 *
 * @since 6.0
 */
@NullMarked
public class FailureNotingMergingPersonAttributeDao extends MergingPersonAttributeDaoImpl {

    private Map<IPersonAttributeDao, String> sourceNames = Collections.emptyMap();
    private Duration pauseAfterFailure = Duration.ofSeconds(10);

    // By identity: a source can have an equals() of its own
    private final Map<IPersonAttributeDao, SourceGate> gates =
            Collections.synchronizedMap(new IdentityHashMap<>());

    /** The bean names of the sources, for the log. */
    public void setSourceNames(Map<IPersonAttributeDao, String> sourceNames) {
        this.sourceNames = sourceNames;
    }

    /** How long nobody asks a source that couldn't be reached. Zero turns this off. */
    public void setPauseAfterFailure(Duration pauseAfterFailure) {
        this.pauseAfterFailure = pauseAfterFailure;
    }

    @Override
    protected @Nullable Set<IPersonAttributes> getAttributesFromDao(
            Map<String, List<Object>> seed,
            boolean isFirstQuery,
            IPersonAttributeDao currentlyConsidering,
            Set<IPersonAttributes> resultPeople,
            IPersonAttributeDaoFilter filter) {
        final String name = nameOf(currentlyConsidering);
        final SourceGate gate =
                gates.computeIfAbsent(
                        currentlyConsidering,
                        source ->
                                new SourceGate(name, pauseAfterFailure, System::nanoTime, logger));
        try (SourceGate.Question question = gate.ask()) {
            if (question == null) {
                SourceFailures.repeat(Collections.singleton(name));
                return null;
            }
            try {
                final Set<IPersonAttributes> people =
                        super.getAttributesFromDao(
                                seed, isFirstQuery, currentlyConsidering, resultPeople, filter);
                question.answered();
                return namedAsBefore(people, seed, resultPeople);
            } catch (RuntimeException e) {
                // A search for people can be slow without the source being away
                final boolean onePerson =
                        getUsernameAttributeProvider().getUsernameFromQuery(seed) != null;
                if (onePerson && question.failed(e)) {
                    SourceFailures.repeat(Collections.singleton(name)); // The gate has logged it
                } else {
                    SourceFailures.add(name, e);
                }
                if (!recoverExceptions || stopOnSuccess) {
                    throw e;
                }
                return null;
            }
        }
    }

    /**
     * Some databases find the account "Sam" for "sam". The account then has its stored name, and
     * the other sources name the person as asked. The merge would keep two people, and a lookup of
     * one person fails with that.
     */
    private @Nullable Set<IPersonAttributes> namedAsBefore(
            @Nullable Set<IPersonAttributes> people,
            Map<String, List<Object>> seed,
            @Nullable Set<IPersonAttributes> resultPeople) {
        if (people == null
                || people.size() != 1
                || resultPeople == null
                || resultPeople.size() != 1
                || getUsernameAttributeProvider().getUsernameFromQuery(seed) == null) {
            return people;
        }
        final IPersonAttributes person = people.iterator().next();
        final String name = resultPeople.iterator().next().getName();
        return name != null
                        && !name.equals(person.getName())
                        && name.equalsIgnoreCase(person.getName())
                ? Collections.singleton(new NamedPersonImpl(name, person.getAttributes()))
                : people;
    }

    private String nameOf(IPersonAttributeDao source) {
        final String name = sourceNames.get(source);
        if (name != null) {
            return name;
        }
        final String[] ids = source.getId();
        return ids != null ? String.join(", ", ids) : source.getClass().getSimpleName();
    }
}
