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
package org.apereo.portal.groups;

import org.apereo.portal.utils.ReadAhead;
import org.springframework.cache.Cache;

/**
 * Keeps a reader from storing parent groups that it read before a change. A reader takes the count
 * of changes before it reads, and stores what it read only if the count is still the same. A change
 * raises the count and evicts the entries in one step, after its commit.
 *
 * <p>The guard is one for all caches of parent groups on this server. A change of another member
 * costs a reader nothing but the cache entry. It doesn't cover changes on other servers.
 */
final class ParentGroupsCacheGuard {

    private static long changes = 0;

    private ParentGroupsCacheGuard() {}

    static synchronized long changes() {
        return changes;
    }

    static void putIfUnchanged(Cache cache, Object key, Object value, long since) {
        runIfUnchanged(() -> cache.put(key, value), since);
    }

    static synchronized void runIfUnchanged(Runnable put, long since) {
        if (changes == since) {
            put.run();
        }
    }

    static synchronized void changed(Runnable evictions) {
        changes++;
        ReadAhead.changed();
        evictions.run();
    }
}
