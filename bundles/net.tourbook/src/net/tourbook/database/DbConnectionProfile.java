/*******************************************************************************
 * Copyright (C) 2026 Wolfgang Schramm and Contributors
 *
 * This program is free software; you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation version 2 of the License.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110, USA
 *******************************************************************************/
package net.tourbook.database;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.tourbook.application.TourbookPlugin;
import net.tourbook.common.UI;
import net.tourbook.common.util.StatusUtil;
import net.tourbook.database.dialect.ISqlDialect;
import net.tourbook.database.dialect.SqlDialectFactory;
import net.tourbook.database.dialect.SqlDialectType;
import net.tourbook.preferences.ITourbookPreferences;

import org.eclipse.equinox.security.storage.ISecurePreferences;
import org.eclipse.equinox.security.storage.SecurePreferencesFactory;
import org.eclipse.equinox.security.storage.StorageException;
import org.eclipse.jface.preference.IPreferenceStore;

public record DbConnectionProfile(SqlDialectType dialectType,
                                  String host,
                                  int port,
                                  String databaseName,
                                  String schema,
                                  String user,
                                  String password,
                                  String jdbcOptions,
                                  String driverJarPath) {

// SET_FORMATTING_OFF

   private static final String PREF_KEY_SQL_DATABASE_NAME   = "NAME";                     //$NON-NLS-1$
   private static final String PREF_KEY_SQL_DRIVER_JAR      = "DRIVER_JAR";               //$NON-NLS-1$
   private static final String PREF_KEY_SQL_HOST            = "HOST";                     //$NON-NLS-1$
   private static final String PREF_KEY_SQL_OPTIONS         = "OPTIONS";                  //$NON-NLS-1$
   private static final String PREF_KEY_SQL_PORT            = "PORT";                     //$NON-NLS-1$
   private static final String PREF_KEY_SQL_SCHEMA          = "SCHEMA";                   //$NON-NLS-1$
   private static final String PREF_KEY_SQL_USER            = "USER";                     //$NON-NLS-1$

   private static final String SECURE_KEY_PASSWORD          = "externalDbPassword";       //$NON-NLS-1$
   private static final String SECURE_NODE_PATH             = "/net/tourbook/database";   //$NON-NLS-1$

// SET_FORMATTING_ON

   private static final IPreferenceStore _prefStore = TourbookPlugin.getPrefStore();

   private static final Set<String> REGISTERED_DRIVERS = ConcurrentHashMap.newKeySet();

   /**
    * @param dialectType
    * @param host
    * @param port
    * @param databaseName
    * @param schema
    * @param user
    * @param password
    * @param jdbcOptions
    * @param driverJarPath
    */
   public DbConnectionProfile {

// SET_FORMATTING_OFF

      // fix null values

      host          = Objects.requireNonNullElse(host,          UI.EMPTY_STRING);
      databaseName  = Objects.requireNonNullElse(databaseName,  UI.EMPTY_STRING);
      schema        = Objects.requireNonNullElse(schema,        UI.EMPTY_STRING);
      user          = Objects.requireNonNullElse(user,          UI.EMPTY_STRING);
      password      = Objects.requireNonNullElse(password,      UI.EMPTY_STRING);
      jdbcOptions   = Objects.requireNonNullElse(jdbcOptions,   UI.EMPTY_STRING);
      driverJarPath = Objects.requireNonNullElse(driverJarPath, UI.EMPTY_STRING);

// SET_FORMATTING_ON
   }

   /**
    * Creates a "dummy" profile to the static internal db
    *
    * @return
    */
   public static DbConnectionProfile forInternalH2() {

      return new DbConnectionProfile(

            SqlDialectType.H2,

            UI.EMPTY_STRING, //        host
            0, //                      port

            TourDatabase.getInternalDatabasePath(),
            "PUBLIC", //               schema            //$NON-NLS-1$

            UI.EMPTY_STRING, //        user
            UI.EMPTY_STRING, //        password

            UI.EMPTY_STRING, //        jdbc options
            UI.EMPTY_STRING //         driver jar path
      );
   }

   /**
    * Loads either the Internal H2 or External SQL Server profile based on active preferences.
    */
   public static DbConnectionProfile loadActive() {

      return _prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL)
            ? loadExternalFromPreferences()
            : forInternalH2();
   }

   public static DbConnectionProfile loadExternalFromPreferences() {

      SqlDialectType dialectType = SqlDialectType.MARIADB_MYSQL;

      final String savedType = _prefStore.getString(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_TYPE);

      if (!savedType.isEmpty()) {
         try {
            dialectType = SqlDialectType.valueOf(savedType);
         } catch (final IllegalArgumentException ignored) {
            // Fall back to MariaDB/MySQL default
         }
      }

      return loadForDialect(dialectType);
   }

   public static DbConnectionProfile loadForDialect(final SqlDialectType dialectType) {

      final ISqlDialect dialect = SqlDialectFactory.getDialect(dialectType);

// SET_FORMATTING_OFF

      final String host       = _prefStore.getString(prefKey(dialectType, PREF_KEY_SQL_HOST));
      final int    port       = _prefStore.getInt   (prefKey(dialectType, PREF_KEY_SQL_PORT));
      final String dbName     = _prefStore.getString(prefKey(dialectType, PREF_KEY_SQL_DATABASE_NAME));
      final String schema     = _prefStore.getString(prefKey(dialectType, PREF_KEY_SQL_SCHEMA));
      final String user       = _prefStore.getString(prefKey(dialectType, PREF_KEY_SQL_USER));
      final String options    = _prefStore.getString(prefKey(dialectType, PREF_KEY_SQL_OPTIONS));
      final String driverJar  = _prefStore.getString(prefKey(dialectType, PREF_KEY_SQL_DRIVER_JAR));

      return new DbConnectionProfile(

            dialectType,

            host.isEmpty()    ? "localhost" : host, //$NON-NLS-1$
            port > 0          ? port : dialect.defaultPort(),

            dbName.isEmpty()  ? "mytourbook" : dbName, //$NON-NLS-1$
            schema.isEmpty()  ? dialect.defaultSchema() : schema,

            user,
            loadPasswordSecurely(dialectType),

            options.isEmpty() ? dialect.defaultJdbcOptions() : options,
            driverJar);

// SET_FORMATTING_ON
   }

   public static String loadPasswordSecurely(final SqlDialectType dialectType) {

      try {

         final ISecurePreferences root = SecurePreferencesFactory.getDefault();
         final String nodePath = secureNodePath(dialectType);

         if (root.nodeExists(nodePath)) {
            return root.node(nodePath).get(SECURE_KEY_PASSWORD, UI.EMPTY_STRING);
         }

      } catch (final StorageException ex) {
         StatusUtil.log(ex);
      }

      return UI.EMPTY_STRING;
   }

   private static String prefKey(final SqlDialectType type, final String field) {

      return ITourbookPreferences.TOUR_DATABASE_EXTERNAL_PREFIX + type.name() + "__" + field; //$NON-NLS-1$
   }

   private static void savePasswordSecurely(final SqlDialectType dialectType, final String password) {

      try {

         final ISecurePreferences node = SecurePreferencesFactory.getDefault().node(secureNodePath(dialectType));

         node.put(SECURE_KEY_PASSWORD, password, true);
         node.flush();

      } catch (final Exception ex) {
         StatusUtil.log(ex);
      }
   }

   private static String secureNodePath(final SqlDialectType dialectType) {

      return SECURE_NODE_PATH + "/" + dialectType.name(); //$NON-NLS-1$
   }

   public String buildJdbcUrl(final ISqlDialect dialect) {
      return dialect.buildJdbcUrl(this);
   }

   public ClassLoader createDriverClassLoader() throws Exception {

      if (!driverJarPath.isBlank()) {
         final URL jarUrl = Path.of(driverJarPath.trim()).toUri().toURL();
         return new URLClassLoader(new URL[] { jarUrl }, DbConnectionProfile.class.getClassLoader());
      }

      return DbConnectionProfile.class.getClassLoader();
   }

   public String getSummary() {

      if (isInternal()) {
         return "Internal H2 (" + databaseName + ")"; //$NON-NLS-1$ //$NON-NLS-2$
      }

      return dialectType.getDisplayName() + " @ " + host + ":" + port + "/" + databaseName; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
   }

   public boolean isInternal() {

      return dialectType == SqlDialectType.H2;
   }

   /**
    * Opens a JDBC connection using either the user-specified external JAR or the bundled OSGi
    * driver, bypassing OSGi DriverManager caller-classloader restrictions.
    */
   public Connection openJdbcConnection(final ISqlDialect dialect) throws Exception {

      return openJdbcConnection(dialect, 0);
   }

   public Connection openJdbcConnection(final ISqlDialect dialect,
                                        final int loginTimeoutSeconds) throws Exception {

      registerJdbcDriver(dialect);

      final Properties props = new Properties();
      props.setProperty("user", user); //$NON-NLS-1$
      props.setProperty("password", password); //$NON-NLS-1$

      if (loginTimeoutSeconds <= 0) {
         return DriverManager.getConnection(buildJdbcUrl(dialect), props);
      }

      final int previousTimeout = DriverManager.getLoginTimeout();
      try {

         DriverManager.setLoginTimeout(loginTimeoutSeconds);

         return DriverManager.getConnection(buildJdbcUrl(dialect), props);

      } finally {
         DriverManager.setLoginTimeout(previousTimeout);
      }
   }

   /**
    * Loads and registers the JDBC driver (from an external JAR via DriverShim or from the OSGi
    * classpath) once per JVM session so DriverManager and Hibernate can resolve the JDBC URL.
    */
   public void registerJdbcDriver(final ISqlDialect dialect) throws Exception {

      final String driverClassName = dialect.driverClassName();
      final String jarKey = driverJarPath.trim() + "|" + driverClassName; //$NON-NLS-1$

      if (!REGISTERED_DRIVERS.add(jarKey)) {
         return;
      }

      try {

         final ClassLoader loader = createDriverClassLoader();
         final Class<?> driverClass = Class.forName(driverClassName, true, loader);
         final Driver driver = (Driver) driverClass.getDeclaredConstructor().newInstance();

         if (!driverJarPath.isBlank()) {
            DriverManager.registerDriver(new DriverShim(driver));
         } else {
            DriverManager.registerDriver(driver);
         }

      } catch (final Exception e) {

         // Remove key so a retry (for example after fixing the JAR path) can try again
         REGISTERED_DRIVERS.remove(jarKey);

         throw e;
      }
   }

   public void saveToPreferences() {

   // SET_FORMATTING_OFF

         _prefStore.setValue(prefKey(dialectType, PREF_KEY_SQL_HOST),            host);
         _prefStore.setValue(prefKey(dialectType, PREF_KEY_SQL_PORT),            port);
         _prefStore.setValue(prefKey(dialectType, PREF_KEY_SQL_DATABASE_NAME),   databaseName);
         _prefStore.setValue(prefKey(dialectType, PREF_KEY_SQL_SCHEMA),          schema);
         _prefStore.setValue(prefKey(dialectType, PREF_KEY_SQL_USER),            user);
         _prefStore.setValue(prefKey(dialectType, PREF_KEY_SQL_OPTIONS),         jdbcOptions);
         _prefStore.setValue(prefKey(dialectType, PREF_KEY_SQL_DRIVER_JAR),      driverJarPath);

   // SET_FORMATTING_ON

      savePasswordSecurely(dialectType, password);
   }

}
