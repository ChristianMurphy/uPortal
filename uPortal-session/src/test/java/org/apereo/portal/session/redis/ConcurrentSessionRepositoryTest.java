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
package org.apereo.portal.session.redis;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.session.data.redis.RedisSessionRepository;

/** Uses the session repository of Spring Session with a map in place of the Redis server. */
public class ConcurrentSessionRepositoryTest {

    private static final String KEY = "spring:session:sessions:";

    private final Map<String, Map<String, Object>> redis = new ConcurrentHashMap<>();
    private final ExecutorService portletWorker = Executors.newSingleThreadExecutor();

    /** Runs once, while the next save writes to Redis. */
    private Callable<?> duringSave;

    private ConcurrentSessionRepository<?> repository;

    @Before
    @SuppressWarnings("unchecked")
    public void setUp() {
        final HashOperations<String, Object, Object> hash = mock(HashOperations.class);
        doAnswer(
                        call -> {
                            final Callable<?> action = this.duringSave;
                            this.duringSave = null;
                            if (action != null) {
                                action.call();
                            }
                            this.redis
                                    .computeIfAbsent(call.getArgument(0), k -> new HashMap<>())
                                    .putAll(call.getArgument(1));
                            return null;
                        })
                .when(hash)
                .putAll(anyString(), anyMap());
        when(hash.entries(anyString()))
                .thenAnswer(
                        call ->
                                new HashMap<>(
                                        this.redis.getOrDefault(call.getArgument(0), Map.of())));

        final RedisOperations<String, Object> operations = mock(RedisOperations.class);
        when(operations.opsForHash()).thenReturn((HashOperations) hash);
        when(operations.hasKey(anyString()))
                .thenAnswer(call -> this.redis.containsKey(call.<String>getArgument(0)));
        when(operations.delete(anyString()))
                .thenAnswer(call -> this.redis.remove(call.<String>getArgument(0)) != null);
        doAnswer(
                        call ->
                                this.redis.put(
                                        call.getArgument(1),
                                        this.redis.remove(call.<String>getArgument(0))))
                .when(operations)
                .rename(any(), any());
        this.repository = concurrent(new RedisSessionRepository(operations));
    }

    @After
    public void tearDown() {
        this.portletWorker.shutdownNow();
    }

    private static <S extends Session> ConcurrentSessionRepository<S> concurrent(
            SessionRepository<S> target) {
        return new ConcurrentSessionRepository<>(target);
    }

    @SuppressWarnings("unchecked")
    private <S extends Session> void save(Session session) {
        ((SessionRepository<S>) this.repository).save((S) session);
    }

    /** Runs the change in another thread and waits for it, so it fails if it waits for the save. */
    private void duringNextSave(Runnable change) {
        this.duringSave = () -> this.portletWorker.submit(change).get(10, TimeUnit.SECONDS);
    }

    private Session savedSession() {
        final Session session = this.repository.createSession();
        session.setAttribute("a", "old");
        save(session);
        return session;
    }

    private Session load(Session session) {
        return this.repository.findById(session.getId());
    }

    @Test
    public void attributeSetDuringASaveIsReadAtOnceAndSavedByTheNext() {
        final Session session = savedSession();
        session.setAttribute("b", "early");
        duringNextSave(
                () -> {
                    session.setAttribute("a", "new");
                    session.setAttribute("c", "late");
                    assertEquals("new", session.getAttribute("a"));
                    assertEquals(Set.of("a", "b", "c"), session.getAttributeNames());
                });

        save(session);
        assertEquals("early", load(session).getAttribute("b"));
        assertEquals("new", session.getAttribute("a"));

        save(session);
        assertEquals("new", load(session).getAttribute("a"));
        assertEquals("late", load(session).getAttribute("c"));
    }

    @Test
    public void attributeRemovedDuringASaveIsGoneAfterTheNext() {
        final Session session = savedSession();
        session.setAttribute("b", "early");
        duringNextSave(
                () -> {
                    session.removeAttribute("a");
                    assertNull(session.getAttribute("a"));
                    assertFalse(session.getAttributeNames().contains("a"));
                });

        save(session);
        save(session);

        assertNull(load(session).getAttribute("a"));
        assertEquals("early", load(session).getAttribute("b"));
    }

    @Test
    public void timesSetDuringASaveAreSavedByTheNext() {
        final Session session = savedSession();
        final var time = session.getLastAccessedTime().plusSeconds(5);
        session.setAttribute("b", "early");
        duringNextSave(
                () -> {
                    session.setMaxInactiveInterval(Duration.ofMinutes(5));
                    session.setLastAccessedTime(time);
                    assertEquals(Duration.ofMinutes(5), session.getMaxInactiveInterval());
                    assertEquals(time, session.getLastAccessedTime());
                });

        save(session);
        save(session);

        assertEquals(Duration.ofMinutes(5), load(session).getMaxInactiveInterval());
        assertEquals(time.toEpochMilli(), load(session).getLastAccessedTime().toEpochMilli());
    }

    /**
     * Without the wrapper, this fails with a ConcurrentModificationException or lost attributes.
     */
    @Test
    public void noAttributeIsLostWhenSavesCopyTheChanges() throws Exception {
        final Session session = savedSession();
        final int count = 20_000;
        final Future<?> writes =
                this.portletWorker.submit(
                        () -> {
                            for (int i = 0; i < count; i++) {
                                session.setAttribute("n" + i, i);
                            }
                        });
        while (!writes.isDone()) {
            save(session);
        }
        writes.get();
        save(session);

        final Session loaded = load(session);
        for (int i = 0; i < count; i++) {
            assertEquals(Integer.valueOf(i), loaded.getAttribute("n" + i));
        }
    }

    @Test
    public void changesOfAFailedSaveAreSavedByTheNext() {
        final Session session = savedSession();
        session.setAttribute("b", "early");
        this.duringSave =
                () -> {
                    session.setAttribute("c", "late");
                    throw new IllegalStateException("Redis is gone");
                };

        assertThrows(IllegalStateException.class, () -> save(session));
        save(session);

        assertEquals("early", load(session).getAttribute("b"));
        assertEquals("late", load(session).getAttribute("c"));
    }

    @Test
    public void newSessionIdAtSignInKeepsTheAttributes() {
        final Session session = savedSession();
        final String guestId = session.getId();

        final String newId = session.changeSessionId();
        session.setAttribute("person", "student");
        save(session);

        assertNotEquals(guestId, newId);
        assertEquals(newId, session.getId());
        assertNull(this.repository.findById(guestId));
        assertEquals("old", load(session).getAttribute("a"));
        assertEquals("student", load(session).getAttribute("person"));
    }

    @Test
    public void newSessionIdWaitsForTheSave() throws Exception {
        final Session session = savedSession();
        final String guestId = session.getId();
        session.setAttribute("b", "early");
        final Future<?>[] change = new Future<?>[1];
        this.duringSave =
                () -> {
                    change[0] = this.portletWorker.submit(session::changeSessionId);
                    assertThrows(
                            TimeoutException.class,
                            () -> change[0].get(200, TimeUnit.MILLISECONDS));
                    return null;
                };

        save(session);
        change[0].get(10, TimeUnit.SECONDS);
        save(session);

        assertFalse(this.redis.containsKey(KEY + guestId));
        assertEquals("early", load(session).getAttribute("b"));
    }

    @Test
    public void invalidationDoesNotWaitForASaveAndLaterSavesAreRefused() {
        final Session session = savedSession();
        session.setAttribute("b", "early");
        duringNextSave(() -> this.repository.deleteById(session.getId()));

        save(session);
        this.repository.deleteById(session.getId());

        session.setAttribute("c", "late");
        assertThrows(IllegalStateException.class, () -> save(session));
        assertTrue(this.redis.isEmpty());
    }

    @Test
    public void unknownSessionIsNotFound() {
        assertNull(this.repository.findById("unknown"));
    }
}
