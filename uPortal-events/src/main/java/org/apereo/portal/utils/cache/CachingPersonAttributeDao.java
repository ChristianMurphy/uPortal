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
package org.apereo.portal.utils.cache;

import java.io.Serializable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.commons.lang3.Validate;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.IAuthenticationListener;
import org.apereo.portal.utils.ReadAhead;
import org.apereo.portal.utils.SourceFailures;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributeDaoFilter;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.AbstractDefaultAttributePersonAttributeDao;
import org.apereo.services.persondir.support.BasePersonImpl;
import org.apereo.services.persondir.support.MultivaluedPersonAttributeUtils;
import org.springframework.cache.Cache;
import org.springframework.cache.interceptor.KeyGenerator;
import org.springframework.core.annotation.Order;

/**
 * Caches the results of a wrapped {@link IPersonAttributeDao} in a Spring {@link Cache}.
 *
 * <p>Replaces Person Directory's {@code CachingPersonAttributeDaoImpl}, which needs the
 * spring-modules-cache {@code CacheKeyGenerator}. It behaves the same: every query is answered by
 * {@link #getPeopleWithMultivaluedAttributes(Map, IPersonAttributeDaoFilter)}, keys come from the
 * {@link KeyGenerator} for that method with the seed as the only argument, a {@code null} key skips
 * the cache, and {@code null} results are cached as a marker when {@code cacheNullResults} is set.
 *
 * <p>A result that lacks a source, because the source didn't answer, is cached for a shorter time.
 *
 * <p>If several threads ask for the same person at once, one of them asks the sources, and the
 * others wait for its answer or failure.
 *
 * @since 6.0
 */
@Order(-1)
public class CachingPersonAttributeDao extends AbstractDefaultAttributePersonAttributeDao
        implements IAuthenticationListener {

    /** Stored in the cache in place of a {@code null} result. */
    static final Set<IPersonAttributes> NULL_RESULTS_OBJECT =
            Collections.singleton(new NullResultsPerson());

    private static final Method GET_PEOPLE_WITH_MULTIVALUED_ATTRIBUTES;

    static {
        try {
            GET_PEOPLE_WITH_MULTIVALUED_ATTRIBUTES =
                    IPersonAttributeDao.class.getMethod(
                            "getPeopleWithMultivaluedAttributes",
                            Map.class,
                            IPersonAttributeDaoFilter.class);
        } catch (NoSuchMethodException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private IPersonAttributeDao cachedPersonAttributesDao;
    private KeyGenerator cacheKeyGenerator;
    private SourceAwareCache userInfoCache;
    private boolean cacheNullResults = false;

    /** The questions that a thread is reading the answer to, by cache key. */
    private final ConcurrentMap<Object, Reading> readings = new ConcurrentHashMap<>();

    private long maxWaitMillis = 10_000;

    public void setCachedPersonAttributesDao(IPersonAttributeDao cachedPersonAttributesDao) {
        Validate.notNull(cachedPersonAttributesDao, "cachedPersonAttributesDao may not be null");
        this.cachedPersonAttributesDao = cachedPersonAttributesDao;
    }

    public void setCacheKeyGenerator(KeyGenerator cacheKeyGenerator) {
        Validate.notNull(cacheKeyGenerator, "cacheKeyGenerator may not be null");
        this.cacheKeyGenerator = cacheKeyGenerator;
    }

    public void setUserInfoCache(SourceAwareCache userInfoCache) {
        Validate.notNull(userInfoCache, "userInfoCache may not be null");
        this.userInfoCache = userInfoCache;
    }

    /** If null results should be cached to avoid repeating failed lookups. Defaults to false. */
    public void setCacheNullResults(boolean cacheNullResults) {
        this.cacheNullResults = cacheNullResults;
    }

    /** How long a caller waits for another one's answer before it asks the sources by itself. */
    void setMaxWaitMillis(long maxWaitMillis) {
        this.maxWaitMillis = maxWaitMillis;
    }

    @Override
    public Set<IPersonAttributes> getPeopleWithMultivaluedAttributes(
            Map<String, List<Object>> seed, IPersonAttributeDaoFilter filter) {
        Validate.notNull(seed, "The query seed Map cannot be null.");
        Validate.validState(
                this.cachedPersonAttributesDao != null,
                "No 'cachedPersonAttributesDao' has been specified.");
        Validate.validState(this.userInfoCache != null, "No 'userInfoCache' has been specified.");

        final Object cacheKey = this.generateKey(seed).orElse(null);
        if (cacheKey == null) {
            return this.read(null, null, seed, filter).get();
        }
        final Optional<Answer> cached = this.fromCache(cacheKey);
        if (cached.isPresent()) {
            return cached.get().get();
        }

        // The portlets of a page ask for the same user at the same time
        final Reading own = new Reading();
        final Reading other = this.readings.putIfAbsent(cacheKey, own);
        if (other != null) {
            final Optional<Answer> answer = other.await(this.maxWaitMillis);
            if (answer.isPresent()) {
                SourceFailures.repeat(answer.get().failedSources);
                return answer.get().get();
            }
            return this.read(cacheKey, other, seed, filter).get();
        }
        Answer answer = null;
        try {
            // Another thread can have stored it since the look into the cache
            answer = this.fromCache(cacheKey).orElse(null);
            if (answer == null) {
                answer = this.read(cacheKey, own, seed, filter);
            }
            return answer.get();
        } finally {
            // First, so that nobody who comes later gets this failure
            this.readings.remove(cacheKey, own);
            own.finish(answer);
        }
    }

    @SuppressWarnings("unchecked")
    private Optional<Answer> fromCache(Object cacheKey) {
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            final Cache.ValueWrapper cached = this.userInfoCache.get(cacheKey);
            if (cached == null || cached.get() == null) {
                return Optional.empty();
            }
            final Set<IPersonAttributes> people = (Set<IPersonAttributes>) cached.get();
            logger.debug("Retrieved query from cache. key='{}'", cacheKey);
            return Optional.of(
                    new Answer(
                            NULL_RESULTS_OBJECT.equals(people) ? null : people,
                            failures.getSources(),
                            null));
        }
    }

    /**
     * @param reading the answer is stored only as long as this one is current. Null if there is no
     *     key to store it with
     */
    private Answer read(
            Object cacheKey,
            Reading reading,
            Map<String, List<Object>> seed,
            IPersonAttributeDaoFilter filter) {
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            try {
                final Set<IPersonAttributes> queryResults =
                        this.cachedPersonAttributesDao.getPeopleWithMultivaluedAttributes(
                                seed, filter);
                if (reading != null && (queryResults != null || this.cacheNullResults)) {
                    final Object value = queryResults != null ? queryResults : NULL_RESULTS_OBJECT;
                    this.readings.computeIfPresent(
                            cacheKey,
                            (key, current) -> {
                                if (current == reading) {
                                    this.userInfoCache.put(key, value, failures);
                                    logger.debug("Stored query results in cache. key='{}'", key);
                                }
                                return current;
                            });
                }
                return new Answer(queryResults, failures.getSources(), null);
            } catch (RuntimeException e) {
                return new Answer(null, failures.getSources(), e);
            }
        }
    }

    /** The people, or the exception, and the sources that failed meanwhile. */
    private static final class Answer {
        private final Set<IPersonAttributes> people;
        private final Set<String> failedSources;
        private final RuntimeException failure;

        private Answer(
                Set<IPersonAttributes> people,
                Set<String> failedSources,
                RuntimeException failure) {
            this.people = people;
            this.failedSources = failedSources;
            this.failure = failure;
        }

        private Set<IPersonAttributes> get() {
            if (failure != null) {
                throw failure;
            }
            return people;
        }
    }

    /** One thread reads, and the others with the same question wait for its answer. */
    private static final class Reading {
        private final Thread reader = Thread.currentThread();
        private final CompletableFuture<Answer> answer = new CompletableFuture<>();

        private void finish(Answer result) {
            if (result != null) {
                answer.complete(result);
            } else {
                answer.cancel(false); // The reader got an Error, or the cache failed
            }
        }

        /**
         * @return empty if the caller has to read by itself: the reader needs too long, or it is
         *     this thread, because a source asked for the same person again
         */
        private Optional<Answer> await(long millis) {
            if (reader == Thread.currentThread()) {
                return Optional.empty();
            }
            try {
                return Optional.of(answer.get(millis, TimeUnit.MILLISECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Optional.empty();
            } catch (TimeoutException | ExecutionException | CancellationException e) {
                return Optional.empty();
            }
        }
    }

    /** Before the listeners for groups, which are made of the attributes. */
    @Override
    public void userAuthenticated(IPerson user) {
        this.removeUserAttributes(user.getUserName());
    }

    /** Evicts the cached attributes of the user with the given uid. */
    public void removeUserAttributes(String uid) {
        Validate.notNull(uid, "uid may not be null.");
        this.removeUserAttributesMultivaluedSeed(this.toSeedMap(uid));
    }

    /** Evicts the cached result for the given seed. */
    public void removeUserAttributes(Map<String, Object> seed) {
        this.removeUserAttributesMultivaluedSeed(
                MultivaluedPersonAttributeUtils.toMultivaluedMap(seed));
    }

    /** Evicts the cached result for the given multivalued seed. */
    public void removeUserAttributesMultivaluedSeed(Map<String, List<Object>> seed) {
        this.generateKey(seed)
                .ifPresent(
                        key -> {
                            // First, so that a reader with the old answer doesn't store it
                            this.readings.remove(key);
                            ReadAhead.changed();
                            this.userInfoCache.evict(key);
                        });
    }

    /**
     * @return empty if the seed has nothing that a key can be made of
     */
    private Optional<Object> generateKey(Map<String, List<Object>> seed) {
        return Optional.ofNullable(
                this.cacheKeyGenerator.generate(
                        this, GET_PEOPLE_WITH_MULTIVALUED_ATTRIBUTES, seed));
    }

    @Override
    public String[] getId() {
        final List<String> ids = new ArrayList<>();
        ids.add(this.getClass().getSimpleName());
        ids.addAll(Arrays.asList(this.cachedPersonAttributesDao.getId()));
        return ids.toArray(new String[0]);
    }

    @Override
    public Set<String> getPossibleUserAttributeNames(IPersonAttributeDaoFilter filter) {
        return this.cachedPersonAttributesDao.getPossibleUserAttributeNames(filter);
    }

    @Override
    public Set<String> getAvailableQueryAttributes(IPersonAttributeDaoFilter filter) {
        return this.cachedPersonAttributesDao.getAvailableQueryAttributes(filter);
    }

    private static final class NullResultsPerson extends BasePersonImpl implements Serializable {
        private static final long serialVersionUID = 1L;

        NullResultsPerson() {
            super(new HashMap<>());
        }

        @Override
        public String getName() {
            return CachingPersonAttributeDao.class.getName() + "UNIQUE_NULL_RESULTS";
        }
    }
}
