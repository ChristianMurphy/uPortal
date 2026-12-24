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

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;

/**
 * Lets the threads of a request use a session of Spring Session at the same time.
 *
 * <p>The portal sends a page in pieces, and Spring Session saves the session when the first one is
 * sent. The portlets still render then, each in its own thread, and can set session attributes.
 * Spring Session keeps the changes to save in a plain map, and empties it after the save. So a
 * change made during the save was lost, or the save failed with a ConcurrentModificationException.
 */
class ConcurrentSessionRepository<S extends Session>
        implements SessionRepository<ConcurrentSessionRepository.ConcurrentSession<S>> {

    private final SessionRepository<S> target;

    ConcurrentSessionRepository(SessionRepository<S> target) {
        this.target = target;
    }

    @Override
    public ConcurrentSession<S> createSession() {
        return new ConcurrentSession<>(this.target.createSession());
    }

    @Override
    public ConcurrentSession<S> findById(String id) {
        final S session = this.target.findById(id);
        return session == null ? null : new ConcurrentSession<>(session);
    }

    @Override
    public void save(ConcurrentSession<S> session) {
        session.save(this.target);
    }

    @Override
    public void deleteById(String id) {
        this.target.deleteById(id);
    }

    /**
     * A session whose changes wait aside while it is saved.
     *
     * <p>The monitor of this object protects the target session and the changes that wait. No
     * thread holds it while it talks to Redis or serializes an attribute, because callers often
     * hold the session mutex or a lock of their own when they set an attribute. So setting an
     * attribute can't wait for Redis, and can't deadlock with a save.
     */
    static final class ConcurrentSession<S extends Session> implements Session {

        /** Lets one save run at a time. Only a save and a new session id wait for it. */
        private final ReentrantLock saveLock = new ReentrantLock();

        /** Nobody changes it during a save, so the save can read it without the monitor. */
        private final S target;

        private boolean saving;

        /** The attributes set during the save, with null for a removed one. */
        private final Map<String, Object> waitingAttributes = new HashMap<>();

        private Instant waitingLastAccessedTime;

        private Duration waitingMaxInactiveInterval;

        private ConcurrentSession(S target) {
            this.target = target;
        }

        private void save(SessionRepository<S> repository) {
            this.saveLock.lock();
            try {
                synchronized (this) {
                    this.saving = true;
                }
                try {
                    repository.save(this.target);
                } finally {
                    applyWaitingChanges();
                }
            } finally {
                this.saveLock.unlock();
            }
        }

        /** The next save writes them. There is always one at the end of the request. */
        private synchronized void applyWaitingChanges() {
            this.saving = false;
            this.waitingAttributes.forEach(this.target::setAttribute);
            this.waitingAttributes.clear();
            if (this.waitingLastAccessedTime != null) {
                this.target.setLastAccessedTime(this.waitingLastAccessedTime);
                this.waitingLastAccessedTime = null;
            }
            if (this.waitingMaxInactiveInterval != null) {
                this.target.setMaxInactiveInterval(this.waitingMaxInactiveInterval);
                this.waitingMaxInactiveInterval = null;
            }
        }

        @Override
        public synchronized String getId() {
            return this.target.getId();
        }

        /** Waits for a save, which would otherwise write to the old and the new id. */
        @Override
        public String changeSessionId() {
            this.saveLock.lock();
            try {
                synchronized (this) {
                    return this.target.changeSessionId();
                }
            } finally {
                this.saveLock.unlock();
            }
        }

        @Override
        @SuppressWarnings("unchecked")
        public synchronized <T> T getAttribute(String name) {
            return this.waitingAttributes.containsKey(name)
                    ? (T) this.waitingAttributes.get(name)
                    : this.target.getAttribute(name);
        }

        @Override
        public synchronized Set<String> getAttributeNames() {
            final Set<String> names = new HashSet<>(this.target.getAttributeNames());
            this.waitingAttributes.forEach(
                    (name, value) -> {
                        if (value == null) {
                            names.remove(name);
                        } else {
                            names.add(name);
                        }
                    });
            return names;
        }

        @Override
        public synchronized void setAttribute(String name, Object value) {
            if (this.saving) {
                this.waitingAttributes.put(name, value);
            } else {
                this.target.setAttribute(name, value);
            }
        }

        @Override
        public void removeAttribute(String name) {
            setAttribute(name, null);
        }

        @Override
        public synchronized Instant getCreationTime() {
            return this.target.getCreationTime();
        }

        @Override
        public synchronized void setLastAccessedTime(Instant time) {
            if (this.saving) {
                this.waitingLastAccessedTime = time;
            } else {
                this.target.setLastAccessedTime(time);
            }
        }

        @Override
        public synchronized Instant getLastAccessedTime() {
            return this.waitingLastAccessedTime != null
                    ? this.waitingLastAccessedTime
                    : this.target.getLastAccessedTime();
        }

        @Override
        public synchronized void setMaxInactiveInterval(Duration interval) {
            if (this.saving) {
                this.waitingMaxInactiveInterval = interval;
            } else {
                this.target.setMaxInactiveInterval(interval);
            }
        }

        @Override
        public synchronized Duration getMaxInactiveInterval() {
            return this.waitingMaxInactiveInterval != null
                    ? this.waitingMaxInactiveInterval
                    : this.target.getMaxInactiveInterval();
        }

        @Override
        public synchronized boolean isExpired() {
            return this.target.isExpired();
        }
    }
}
