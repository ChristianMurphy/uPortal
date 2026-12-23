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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import javax.xml.namespace.QName;
import javax.xml.transform.stream.StreamSource;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPerson;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.mock.web.MockServletContext;
import org.springframework.oxm.Unmarshaller;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.support.XmlWebApplicationContext;

/**
 * Starts the portal's root context, as {@code PortalWebAppInitializer} does, and checks that the
 * import and export permissions know every type of data. The context has an importer of a site that
 * takes the authorization service directly. Spring then creates the service, and the target
 * providers with it, while it still collects the importers and exporters.
 */
public class ImportPermissionTargetsTest {

    @ClassRule public static final TemporaryFolder PORTAL_HOME = new TemporaryFolder();

    private static final List<String> ACTIVITIES =
            Arrays.asList("IMPORT_ENTITY", IPermission.EXPORT_ACTIVITY);

    private static XmlWebApplicationContext context;
    private static String portalHomeBefore;

    /** Keeps the database in memory while the test runs. */
    private static Connection database;

    @BeforeClass
    public static void setUp() throws Exception {
        final String url = "jdbc:hsqldb:mem:ImportPermissionTargetsTest";
        database = DriverManager.getConnection(url, "sa", "");
        createTables();
        Files.write(
                PORTAL_HOME.newFile("uPortal.properties").toPath(),
                Arrays.asList(
                        "hibernate.connection.driver_class=org.hsqldb.jdbc.JDBCDriver",
                        "hibernate.connection.url=" + url,
                        "hibernate.connection.username=sa",
                        "hibernate.connection.password=",
                        "hibernate.connection.validationQuery=select 1 from"
                                + " INFORMATION_SCHEMA.SYSTEM_USERS",
                        "hibernate.dialect=org.hibernate.dialect.HSQLDialect",
                        "org.apereo.portal.ehcache.filename=ehcache-no-jgroups.xml"),
                StandardCharsets.ISO_8859_1);
        portalHomeBefore = System.setProperty("portal.home", PORTAL_HOME.getRoot().getPath());
        context = new XmlWebApplicationContext();
        context.setServletContext(
                new MockServletContext("file:src/main/webapp") {
                    @Override
                    public String getRealPath(String path) {
                        // The search index is written there
                        return new File(PORTAL_HOME.getRoot(), path).getPath();
                    }
                });
        context.setConfigLocation("classpath:/properties/contexts/*.xml");
        context.addBeanFactoryPostProcessor(
                beans ->
                        ((BeanDefinitionRegistry) beans)
                                .registerBeanDefinition(
                                        "siteImporter",
                                        BeanDefinitionBuilder.genericBeanDefinition(
                                                        SiteImporter.class)
                                                .addPropertyReference(
                                                        "authorizationService",
                                                        "authorizationService")
                                                .getBeanDefinition()));
        context.refresh();
    }

    public static class SiteImporter implements IDataImporter<Object> {
        private IAuthorizationService authorizationService;

        public void setAuthorizationService(IAuthorizationService authorizationService) {
            this.authorizationService = authorizationService;
        }

        @Override
        public Set<PortalDataKey> getImportDataKeys() {
            return Collections.singleton(new PortalDataKey(new QName("site-data"), null, null));
        }

        @Override
        public void importData(Object data) {
            authorizationService.forgetPermissionDecisions();
        }

        @Override
        public Unmarshaller getUnmarshaller() {
            return null;
        }
    }

    /** The tables and sequences of uPortal's schema export, without indexes and constraints. */
    private static void createTables() throws Exception {
        try (BufferedReader schema =
                        new BufferedReader(
                                new InputStreamReader(
                                        ImportPermissionTargetsTest.class.getResourceAsStream(
                                                "/org/apereo/portal/hibernate/ddl/hsqldb.sql"),
                                        StandardCharsets.UTF_8));
                Statement statement = database.createStatement()) {
            for (String line = schema.readLine(); line != null; line = schema.readLine()) {
                if (line.matches("create (table|sequence) .*")) {
                    statement.execute(line);
                }
            }
            // The kinds of principals and of members of groups
            statement.execute(
                    "INSERT INTO UP_ENTITY_TYPE VALUES (2, 'org.apereo.portal.security.IPerson',"
                            + " 'IPerson')");
            statement.execute(
                    "INSERT INTO UP_ENTITY_TYPE VALUES (3, 'org.apereo.portal.groups.IEntityGroup',"
                            + " 'IEntityGroup')");
            statement.execute(
                    "INSERT INTO UP_ENTITY_TYPE VALUES (4,"
                            + " 'org.apereo.portal.portlet.om.IPortletDefinition',"
                            + " 'IPortletDefinition')");
            // VersionVerifier compares these with the productVersions of applicationContext.xml
            int id = 0;
            for (String unit : Arrays.asList("PortalDb", "RawEventsDb", "AggrEventsDb")) {
                statement.execute(
                        "INSERT INTO UP_VERSION (VERSION_ID, ENTITY_VERSION, PRODUCT, MAJOR_VER,"
                                + " MINOR_VER, PATCH_VER) VALUES ("
                                + id++
                                + ", 0, '"
                                + unit
                                + "', 4, 1, 0)");
            }
        }
    }

    @AfterClass
    public static void tearDown() throws SQLException {
        if (context != null) {
            context.close();
        }
        database.close();
        if (portalHomeBefore == null) {
            System.clearProperty("portal.home");
        } else {
            System.setProperty("portal.home", portalHomeBefore);
        }
    }

    @Test
    public void everyTypeOfDataIsATargetOfTheImportPermission() {
        final Set<String> types = new TreeSet<>();
        for (IPortalDataType type :
                context.getBean(IPortalDataHandlerService.class).getExportPortalDataTypes()) {
            types.add(type.getTypeId());
        }
        assertFalse(types.isEmpty());

        final Set<String> targets = new TreeSet<>();
        context.getBean(IPermissionTargetProviderRegistry.class)
                .getTargetProvider("portalDataTypeTargetProvider")
                .searchTargets("")
                .forEach(target -> targets.add(target.getKey()));

        assertEquals(types, targets);
    }

    @Test
    public void anAdministratorMayImportAndExportEveryType() {
        final IPermissionOwnerDao owners = context.getBean(IPermissionOwnerDao.class);
        new TransactionTemplate(
                        context.getBean("transactionManager", PlatformTransactionManager.class))
                .executeWithoutResult(
                        status -> {
                            final IPermissionOwner owner =
                                    owners.getOrCreatePermissionOwner(
                                            "uPortal System", IPermission.PORTAL_SYSTEM);
                            owners.getOrCreatePermissionActivity(
                                    owner,
                                    "Superuser",
                                    IPermission.ALL_PERMISSIONS_ACTIVITY,
                                    "portalSystemTargetProvider");
                            for (String activity : ACTIVITIES) {
                                owners.getOrCreatePermissionActivity(
                                        owner, activity, activity, "portalDataTypeTargetProvider");
                            }
                        });
        final IAuthorizationService service = context.getBean(IAuthorizationService.class);
        final IAuthorizationPrincipal admin = service.newPrincipal("admin", IPerson.class);
        final IPermission permission = service.newPermission(IPermission.PORTAL_SYSTEM, admin);
        permission.setActivity(IPermission.ALL_PERMISSIONS_ACTIVITY);
        permission.setTarget(IPermission.ALL_TARGET);
        permission.setType(IPermission.PERMISSION_TYPE_GRANT);
        service.addPermissions(new IPermission[] {permission});

        for (IPortalDataType type :
                context.getBean(IPortalDataHandlerService.class).getExportPortalDataTypes()) {
            for (String activity : ACTIVITIES) {
                assertTrue(
                        activity + " " + type.getTypeId(),
                        admin.hasPermission(IPermission.PORTAL_SYSTEM, activity, type.getTypeId()));
            }
        }
    }

    /** The search for the missing group is cached, also when the import that needs it fails. */
    @Test
    public void aPermissionCanBeImportedAfterItsMissingGroup() throws SQLException {
        final String permission =
                "<permission-set script=\"classpath://org/apereo/portal/io/import-permission_set_v5-0.crn\">"
                        + "<owner>UP_SYSTEM</owner>"
                        + "<principal-type>org.apereo.portal.groups.IEntityGroup</principal-type>"
                        + "<principal><group>Late</group></principal><activity>VIEW</activity>"
                        + "<target permission-type=\"GRANT\"><literal>late</literal></target>"
                        + "</permission-set>";
        final Throwable refused =
                assertThrows(RuntimeException.class, () -> importData(permission));
        assertEquals(
                "No group with the specified name was found:  Late",
                NestedExceptionUtils.getMostSpecificCause(refused).getMessage());

        importData(
                "<group script=\"classpath://org/apereo/portal/io/import-group_membership_v5-0.crn\">"
                        + "<name>Late</name><entity-type>org.apereo.portal.security.IPerson</entity-type>"
                        + "<creator>system</creator><description>Late</description></group>");
        importData(permission);

        try (Statement statement = database.createStatement();
                ResultSet rows =
                        statement.executeQuery(
                                "SELECT PRINCIPAL_KEY, GROUP_ID FROM UP_PERMISSION, UP_GROUP"
                                        + " WHERE TARGET = 'late' AND GROUP_NAME = 'Late'")) {
            assertTrue(rows.next());
            assertEquals("local." + rows.getString("GROUP_ID"), rows.getString("PRINCIPAL_KEY"));
        }
    }

    private static void importData(String xml) {
        context.getBean(IPortalDataHandlerService.class)
                .importData(new StreamSource(new StringReader(xml), "test.xml"));
    }
}
