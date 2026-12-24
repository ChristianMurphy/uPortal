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
package org.apereo.portal.spring.tx;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import org.apereo.portal.hibernate.DelegatingHibernateIntegrator.HibernateConfiguration;
import org.hibernate.dialect.Dialect;
import org.hibernate.dialect.HSQLDialect;
import org.junit.Before;
import org.junit.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.support.AutowireCandidateQualifier;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Calls transactional methods through the interceptor and checks which transaction manager began
 * the transaction. The managers are bean definitions with a qualifier, as in
 * persistenceContext.xml.
 */
public class DialectAwareTransactionInterceptorTest {

    public interface Dao {
        void portal();

        void rawEvents();

        void aggrEvents();

        void withoutQualifier();

        void rawEventsUnlessHsql();
    }

    public static class DaoImpl implements Dao {
        @Override
        @Transactional("PortalDb")
        public void portal() {}

        @Override
        @Transactional("RawEventsDb")
        public void rawEvents() {}

        @Override
        @Transactional("AggrEventsDb")
        public void aggrEvents() {}

        @Override
        @Transactional
        public void withoutQualifier() {}

        @Override
        @Transactional("RawEventsDb")
        @DialectAwareTransactional(HSQLDialect.class)
        public void rawEventsUnlessHsql() {}
    }

    private final PlatformTransactionManager portalManager = mock(PlatformTransactionManager.class);
    private final PlatformTransactionManager rawEventsManager =
            mock(PlatformTransactionManager.class);
    private final PlatformTransactionManager aggrEventsManager =
            mock(PlatformTransactionManager.class);

    /** How often the bean factory was asked for the beans of a type. */
    private int searches;

    private DefaultListableBeanFactory beanFactory;
    private Dao dao;

    @Before
    public void setUp() {
        beanFactory =
                new DefaultListableBeanFactory() {
                    @Override
                    public String[] getBeanNamesForType(Class<?> type) {
                        searches++;
                        return super.getBeanNamesForType(type);
                    }
                };
        register("transactionManager", "PortalDb", portalManager);
        register("rawEventsTransactionManager", "RawEventsDb", rawEventsManager);
        register("aggrEventsTransactionManager", "AggrEventsDb", aggrEventsManager);

        final DialectAwareTransactionInterceptor interceptor =
                new DialectAwareTransactionInterceptor();
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        interceptor.setTransactionManagerBeanName("transactionManager");
        interceptor.setBeanFactory(beanFactory);
        interceptor.afterPropertiesSet();
        final Dialect dialect = new HSQLDialect();
        final HibernateConfiguration configuration = mock(HibernateConfiguration.class);
        when(configuration.getDialect()).thenReturn(dialect);
        interceptor.setConfiguration("RawEventsDb", configuration);

        final ProxyFactory proxyFactory = new ProxyFactory(new DaoImpl());
        proxyFactory.addAdvice(interceptor);
        dao = (Dao) proxyFactory.getProxy();
    }

    private void register(String name, String qualifier, PlatformTransactionManager manager) {
        final RootBeanDefinition definition =
                new RootBeanDefinition(PlatformTransactionManager.class, () -> manager);
        definition.addQualifier(new AutowireCandidateQualifier(Qualifier.class, qualifier));
        beanFactory.registerBeanDefinition(name, definition);
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    }

    @Test
    public void portalDbUsesItsOwnManager() {
        dao.portal();

        verifyOnlyUsed(portalManager, 1);
    }

    @Test
    public void rawEventsDbUsesItsOwnManager() {
        dao.rawEvents();

        verifyOnlyUsed(rawEventsManager, 1);
    }

    @Test
    public void aggrEventsDbUsesItsOwnManager() {
        dao.aggrEvents();

        verifyOnlyUsed(aggrEventsManager, 1);
    }

    @Test
    public void withoutQualifierUsesTheDefaultManager() {
        dao.withoutQualifier();

        verifyOnlyUsed(portalManager, 1);
    }

    @Test
    public void excludedDialectUsesNoManager() {
        dao.rawEventsUnlessHsql();

        verifyNoInteractions(portalManager, rawEventsManager, aggrEventsManager);
    }

    /** The search for a qualified bean is slow, so it may happen only once for each unit */
    @Test
    public void searchesTheBeanFactoryOnceForEachQualifier() {
        dao.rawEvents();
        assertEquals(1, searches);

        dao.rawEvents();
        dao.rawEvents();

        assertEquals(1, searches);
        verifyOnlyUsed(rawEventsManager, 3);
    }

    private void verifyOnlyUsed(PlatformTransactionManager expected, int calls) {
        verify(expected, times(calls)).getTransaction(any());
        verify(expected, times(calls)).commit(any());
        verifyNoMoreInteractions(portalManager, rawEventsManager, aggrEventsManager);
    }
}
