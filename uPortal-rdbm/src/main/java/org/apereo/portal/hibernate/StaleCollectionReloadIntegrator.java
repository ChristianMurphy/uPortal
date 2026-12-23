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
package org.apereo.portal.hibernate;

import jakarta.persistence.EntityNotFoundException;
import java.io.Serializable;
import java.util.Collection;
import org.hibernate.ObjectNotFoundException;
import org.hibernate.boot.Metadata;
import org.hibernate.cache.spi.CacheImplementor;
import org.hibernate.engine.spi.CollectionEntry;
import org.hibernate.engine.spi.CollectionKey;
import org.hibernate.engine.spi.PersistenceContext;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.internal.DefaultInitializeCollectionEventListener;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.InitializeCollectionEvent;
import org.hibernate.integrator.spi.Integrator;
import org.hibernate.persister.collection.CollectionPersister;
import org.hibernate.service.spi.SessionFactoryServiceRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads the lifecycle of a portlet definition from the database when its second-level cache entry
 * has the id of a row that is gone (MOD-I568).
 *
 * <p>The cache keeps only the ids of a collection of entities. A server that missed the removal of
 * such an entry, such as during a network split, can't load the entity with the old id. Hibernate
 * then doesn't find the definition either, and <code>EntityManager.find</code> returns null without
 * a log message, until the cache entry expires. This listener evicts that one lifecycle, logs a
 * warning and reads it again, once. Every other collection fails as Hibernate's own listener does.
 *
 * <p>Configured via the {@link java.util.ServiceLoader} mechanism.
 */
public class StaleCollectionReloadIntegrator implements Integrator {

    @Override
    public void integrate(
            Metadata metadata,
            SessionFactoryImplementor sessionFactory,
            SessionFactoryServiceRegistry serviceRegistry) {
        serviceRegistry
                .getService(EventListenerRegistry.class)
                .setListeners(EventType.INIT_COLLECTION, new StaleCollectionReloader());
    }

    @Override
    public void disintegrate(
            SessionFactoryImplementor sessionFactory,
            SessionFactoryServiceRegistry serviceRegistry) {
        // nothing to release
    }

    static final class StaleCollectionReloader extends DefaultInitializeCollectionEventListener {
        private static final long serialVersionUID = 1L;

        /**
         * The only collection this applies to. Its class is in a module that depends on this one.
         */
        private static final String LIFECYCLE_ROLE =
                "org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl.lifecycleEntries";

        private static final Logger LOGGER =
                LoggerFactory.getLogger(StaleCollectionReloadIntegrator.class);

        @Override
        public void onInitializeCollection(InitializeCollectionEvent event) {
            try {
                super.onInitializeCollection(event);
            } catch (ObjectNotFoundException | EntityNotFoundException e) {
                // The first comes from a plain SessionFactory, the second from JPA's
                if (!evict(event, e)) {
                    throw e;
                }
                super.onInitializeCollection(event);
                if (((Collection<?>) event.getCollection()).isEmpty()) {
                    evictOwner(event);
                    throw e;
                }
            }
        }

        /**
         * Without any rows, the definition itself is probably gone, and only this node's cache
         * still has it. The next request then asks the database for both.
         */
        private static void evictOwner(InitializeCollectionEvent event) {
            final CollectionEntry entry =
                    event.getSession()
                            .getPersistenceContextInternal()
                            .getCollectionEntry(event.getCollection());
            final CollectionPersister persister = entry.getLoadedPersister();
            final Serializable ownerId = entry.getLoadedKey();
            final CacheImplementor cache = event.getSession().getFactory().getCache();
            cache.evictCollectionData(persister.getRole(), ownerId);
            cache.evictEntityData(persister.getOwnerEntityPersister().getEntityName(), ownerId);
        }

        /**
         * Evicts the lifecycle if the failed read used its cache entry, and says whether it did. It
         * doesn't ask the cache for the entry: another thread or a replicated removal can take it
         * out after this thread read it.
         */
        private static boolean evict(InitializeCollectionEvent event, RuntimeException cause) {
            final PersistenceContext context = event.getSession().getPersistenceContextInternal();
            final CollectionEntry entry = context.getCollectionEntry(event.getCollection());
            final CollectionPersister persister = entry.getLoadedPersister();
            final String role = persister.getRole();
            if (!LIFECYCLE_ROLE.equals(role) || !persister.hasCache()) {
                return false;
            }
            final Serializable ownerId = entry.getLoadedKey();
            // Hibernate registers a collection here when it reads it from the database. A second
            // read in the same session would skip it, and hide the failure.
            if (context.getLoadContexts()
                            .locateLoadingCollection(
                                    persister, new CollectionKey(persister, ownerId))
                    != null) {
                LOGGER.warn(
                        "Could not read the collection {} of {} from the database ({}).",
                        role,
                        ownerId,
                        cause.getMessage());
                return false;
            }
            event.getSession().getFactory().getCache().evictCollectionData(role, ownerId);
            LOGGER.warn(
                    "The cached collection {} of {} has an id without a row ({})."
                            + " Evicted it, and reading it from the database.",
                    role,
                    ownerId,
                    cause.getMessage());
            return true;
        }
    }
}
