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
package org.apereo.portal.io.xml;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import com.google.common.util.concurrent.MoreExecutors;
import java.io.File;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.xml.transform.stream.StreamSource;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.ICounterStore;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupConstants.SearchMethod;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.io.xml.crn.CernunnosDataExporter;
import org.apereo.portal.io.xml.group.GroupMembershipPortalDataType;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.spring.locator.CounterStoreLocator;
import org.apereo.portal.xml.XmlUtilitiesImpl;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;

/**
 * Imports and exports local groups with the importers and the exporter that {@code
 * importExportContext.xml} defines. The groups service is a mock that searches in the database.
 */
public class GroupMembershipExportImportTest {

    @Rule public TemporaryFolder folder = new TemporaryFolder();

    /** The members that an import gave each group, by the group's ID */
    private final Map<String, List<String>> members = new HashMap<>();

    private EmbeddedDatabase database;
    private JdbcTemplate jdbc;
    private MockedStatic<GroupService> groups;
    private MockedStatic<CounterStoreLocator> counters;
    private JaxbPortalDataHandlerService service;

    @Before
    public void setUp() throws Exception {
        database = new EmbeddedDatabaseBuilder().generateUniqueName(true).build();
        jdbc = new JdbcTemplate(database);
        jdbc.execute(
                "CREATE TABLE UP_ENTITY_TYPE (ENTITY_TYPE_ID INTEGER, ENTITY_TYPE_NAME VARCHAR(255))");
        jdbc.update("INSERT INTO UP_ENTITY_TYPE VALUES (2, ?)", IPerson.class.getName());
        jdbc.execute(
                "CREATE TABLE UP_GROUP_MEMBERSHIP (GROUP_ID INTEGER, MEMBER_SERVICE VARCHAR(80),"
                        + " MEMBER_KEY VARCHAR(255), MEMBER_IS_GROUP VARCHAR(1))");
        groups = mockStatic(GroupService.class, withSettings().mockMaker(MockMakers.INLINE));
        groups.when(() -> GroupService.searchForGroups(anyString(), any(SearchMethod.class), any()))
                .thenReturn(new EntityIdentifier[0]);
        groups.when(
                        () ->
                                GroupService.searchForGroups(
                                        anyString(), eq(SearchMethod.DISCRETE), eq(IPerson.class)))
                .thenAnswer(
                        call ->
                                jdbc
                                        .queryForList(
                                                "SELECT GROUP_ID FROM UP_GROUP WHERE GROUP_NAME = ?"
                                                        + " ORDER BY GROUP_ID",
                                                String.class,
                                                (String) call.getArgument(0))
                                        .stream()
                                        .map(
                                                id ->
                                                        new EntityIdentifier(
                                                                "local." + id, IEntityGroup.class))
                                        .toArray(EntityIdentifier[]::new));
        groups.when(() -> GroupService.findGroup(anyString()))
                .thenAnswer(call -> group(((String) call.getArgument(0)).substring(6)));
        groups.when(() -> GroupService.getGroupMember(anyString(), any()))
                .thenAnswer(call -> member(call.getArgument(0)));
        final ICounterStore ids = mock(ICounterStore.class);
        when(ids.getNextId("UP_GROUP")).thenReturn(20, 21, 22, 23);
        counters =
                mockStatic(CounterStoreLocator.class, withSettings().mockMaker(MockMakers.INLINE));
        counters.when(CounterStoreLocator::getCounterStore).thenReturn(ids);
        service = service();
    }

    @After
    public void tearDown() {
        counters.close();
        groups.close();
        database.shutdown();
    }

    /** MariaDB, MySQL and SQL Server find "Ring" when asked for "ring". */
    @Test
    public void aFileChangesOnlyTheGroupWithExactlyItsName() throws Exception {
        groupTable("VARCHAR_IGNORECASE(255)");
        importGroup("Ring", "first", "<literal>amy</literal>");

        for (String name : Arrays.asList("ring", "RING")) {
            final Throwable refused =
                    assertThrows(
                            RuntimeException.class,
                            () -> importGroup(name, "other", "<literal>bob</literal>"));
            final String message = NestedExceptionUtils.getMostSpecificCause(refused).getMessage();
            assertTrue(message, message.contains("'" + name + "'"));
            assertTrue(message, message.contains("'Ring'"));
        }
        assertEquals(Collections.singletonList("Ring first [amy]"), groups());

        importGroup("Ring", "second", "<literal>bob</literal>");
        assertEquals(Collections.singletonList("Ring second [bob]"), groups());

        // UP_GROUP can have both, for example from the group manager
        jdbc.update("INSERT INTO UP_GROUP VALUES (99, 'system', 2, 'ring', 'low')");
        importGroup("ring", "low 2", "<literal>eve</literal>");
        importGroup("Ring", "third", "<literal>amy</literal>");
        importGroup("Outer", "outer", "<group>ring</group>");
        assertEquals(
                Arrays.asList("Outer outer [99]", "Ring third [amy]", "ring low 2 [eve]"),
                groups());
        assertThrows(
                RuntimeException.class, () -> importGroup("Outer", "outer", "<group>RING</group>"));

        assertEquals("third", exportedDescription("Ring"));
        assertEquals("low 2", exportedDescription("ring"));
    }

    @Test
    public void namesThatDifferInCaseAreTwoGroupsWhereTheDatabaseSaysSo() {
        groupTable("VARCHAR(255)");
        importGroup("Hall", "first", "<literal>amy</literal>");
        importGroup("hall", "second", "<literal>bob</literal>");

        assertEquals(Arrays.asList("Hall first [amy]", "hall second [bob]"), groups());
    }

    private void groupTable(String nameType) {
        jdbc.execute(
                "CREATE TABLE UP_GROUP (GROUP_ID INTEGER, CREATOR_ID VARCHAR(255),"
                        + " ENTITY_TYPE_ID INTEGER, GROUP_NAME "
                        + nameType
                        + ", DESCRIPTION VARCHAR(255))");
    }

    private void importGroup(String name, String description, String children) {
        final String xml =
                "<group script=\"classpath://org/apereo/portal/io/import-group_membership_v5-0.crn\">"
                        + "<name>"
                        + name
                        + "</name><entity-type>org.apereo.portal.security.IPerson</entity-type>"
                        + "<creator>system</creator><description>"
                        + description
                        + "</description><children>"
                        + children
                        + "</children></group>";
        service.importData(new StreamSource(new StringReader(xml), "test.xml"));
    }

    private List<String> groups() {
        final List<String> rows = new ArrayList<>();
        jdbc.queryForList("SELECT * FROM UP_GROUP")
                .forEach(
                        row ->
                                rows.add(
                                        row.get("GROUP_NAME")
                                                + " "
                                                + row.get("DESCRIPTION")
                                                + " "
                                                + members.get(row.get("GROUP_ID").toString())));
        Collections.sort(rows);
        return rows;
    }

    private String exportedDescription(String name) throws Exception {
        final File directory = folder.newFolder();
        service.exportData("group-membership", name, directory);
        try (Stream<Path> files = Files.walk(directory.toPath())) {
            final Path file = files.filter(Files::isRegularFile).findFirst().get();
            return new String(Files.readAllBytes(file), StandardCharsets.UTF_8)
                    .replaceAll("(?s).*<description>(.*)</description>.*", "$1");
        }
    }

    private IEntityGroup group(String id) {
        final IEntityGroup group = mock(IEntityGroup.class);
        final String name =
                jdbc.queryForObject(
                        "SELECT GROUP_NAME FROM UP_GROUP WHERE GROUP_ID = ?", String.class, id);
        when(group.getName()).thenReturn(name);
        when(group.getKey()).thenReturn("local." + id);
        when(group.getLocalKey()).thenReturn(id);
        when(group.getServiceName()).thenReturn(serviceName());
        final List<String> added = new ArrayList<>();
        doAnswer(
                        call -> {
                            final IGroupMember child = call.getArgument(0);
                            added.add(
                                    child instanceof IEntityGroup
                                            ? ((IEntityGroup) child).getLocalKey()
                                            : child.getKey());
                            return null;
                        })
                .when(group)
                .addChild(any());
        doAnswer(call -> members.put(id, added)).when(group).updateMembers();
        return group;
    }

    private static javax.naming.Name serviceName() {
        try {
            return new javax.naming.CompositeName("local");
        } catch (javax.naming.InvalidNameException e) {
            throw new IllegalStateException(e);
        }
    }

    private static IGroupMember member(String key) {
        final IGroupMember member = mock(IGroupMember.class);
        when(member.getKey()).thenReturn(key);
        return member;
    }

    private JaxbPortalDataHandlerService service() {
        final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("PortalDb", database);
        beans.registerSingleton("transactionManager", new DataSourceTransactionManager(database));
        final GroupMembershipPortalDataType type = new GroupMembershipPortalDataType();
        beans.registerSingleton("groupMembershipPortalDataType", type);
        new XmlBeanDefinitionReader(beans)
                .loadBeanDefinitions("classpath:/properties/contexts/importExportContext.xml");
        final XmlUtilitiesImpl xmlUtilities = new XmlUtilitiesImpl();
        final CernunnosDataExporter exporter =
                beans.getBean("groupMembershipExporter", CernunnosDataExporter.class);
        exporter.setXmlUtilities(xmlUtilities);
        final List<IDataImporter<?>> importers = new ArrayList<>();
        for (String name : beans.getBeanNamesForType(IDataImporter.class, false, false)) {
            if (name.startsWith("groupMembership")) {
                importers.add(beans.getBean(name, IDataImporter.class));
            }
        }

        final JaxbPortalDataHandlerService service = new JaxbPortalDataHandlerService();
        service.setXmlUtilities(xmlUtilities);
        // One thread, because the mock of GroupService applies to one
        service.setImportExportThreadPool(MoreExecutors.newDirectExecutorService());
        service.setDataTypeImportOrder(Collections.singletonList(type));
        service.setDataImporters(importers);
        service.setDataExporters(Collections.singletonList(exporter));
        service.init();
        return service;
    }
}
