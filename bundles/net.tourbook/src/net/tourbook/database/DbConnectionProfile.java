package net.tourbook.database;

import java.util.HashMap;
import java.util.Map;

import net.tourbook.application.TourbookPlugin;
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
                                  String jdbcOptions) {

   private static final String SECURE_NODE_PATH = "/net/tourbook/database"; //$NON-NLS-1$
   private static final String SECURE_KEY_PASSWORD = "externalDbPassword"; //$NON-NLS-1$

   private static final IPreferenceStore _prefStore = TourbookPlugin.getDefault().getPreferenceStore();

   public static DbConnectionProfile forInternalH2(final String folderPath) {

      return new DbConnectionProfile(
            SqlDialectType.H2,
            "", //$NON-NLS-1$
            0,
            folderPath,
            "PUBLIC", //$NON-NLS-1$
            "sa", //$NON-NLS-1$
            "", //$NON-NLS-1$
            ""); //$NON-NLS-1$
   }

   /**
    * Loads either the Internal H2 or External SQL Server profile based on active preferences.
    */
   public static DbConnectionProfile loadActiveFromPreferences() {

      return _prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL)
            ? loadExternalFromPreferences()
            : loadInternalFromPreferences();
   }

   private static String prefKey(final SqlDialectType type, final String field) {

      return ITourbookPreferences.TOUR_DATABASE_EXT_PREFIX + type.name() + "__" + field; //$NON-NLS-1$
   }

   public static DbConnectionProfile loadInternalFromPreferences() {

      final String path = _prefStore.getString(ITourbookPreferences.TOUR_DATABASE_INTERNAL_PATH);

      return forInternalH2(path.isEmpty() ? TourDatabase.getDefaultInternalDatabasePath() : path);
   }

   public static DbConnectionProfile loadForDialect(final SqlDialectType dialectType) {

      final ISqlDialect dialect = SqlDialectFactory.getDialect(dialectType);

// SET_FORMATTING_OFF

      final String host       = _prefStore.getString(prefKey(dialectType, "HOST"));    //$NON-NLS-1$
      final int    port       = _prefStore.getInt   (prefKey(dialectType, "PORT"));    //$NON-NLS-1$
      final String dbName     = _prefStore.getString(prefKey(dialectType, "NAME"));    //$NON-NLS-1$
      final String schema     = _prefStore.getString(prefKey(dialectType, "SCHEMA"));  //$NON-NLS-1$
      final String user       = _prefStore.getString(prefKey(dialectType, "USER"));    //$NON-NLS-1$
      final String options    = _prefStore.getString(prefKey(dialectType, "OPTIONS")); //$NON-NLS-1$

      return new DbConnectionProfile(
            dialectType,
            host.isEmpty() ? "localhost" : host, //$NON-NLS-1$
            port > 0 ? port : dialect.defaultPort(),
            dbName.isEmpty() ? "mytourbook" : dbName, //$NON-NLS-1$
            schema.isEmpty() ? dialect.defaultSchema() : schema,
            user,
            loadPasswordSecurely(dialectType),
            options.isEmpty() ? dialect.defaultJdbcOptions() : options);

// SET_FORMATTING_ON
   }

   public void saveToPreferences() {

// SET_FORMATTING_OFF

      _prefStore.setValue(prefKey(dialectType, "HOST"),     host);         //$NON-NLS-1$
      _prefStore.setValue(prefKey(dialectType, "PORT"),     port);         //$NON-NLS-1$
      _prefStore.setValue(prefKey(dialectType, "NAME"),     databaseName); //$NON-NLS-1$
      _prefStore.setValue(prefKey(dialectType, "SCHEMA"),   schema);       //$NON-NLS-1$
      _prefStore.setValue(prefKey(dialectType, "USER"),     user);         //$NON-NLS-1$
      _prefStore.setValue(prefKey(dialectType, "OPTIONS"),  jdbcOptions);  //$NON-NLS-1$

// SET_FORMATTING_ON

      savePasswordSecurely(dialectType, password);
   }

   public static void savePasswordSecurely(final String password) {
      try {
         final ISecurePreferences node = SecurePreferencesFactory.getDefault().node(SECURE_NODE_PATH);
         node.put(SECURE_KEY_PASSWORD, password != null ? password : "", true); //$NON-NLS-1$
         node.flush();
      } catch (final Exception ex) {
         StatusUtil.log(ex);
      }
   }

   private static String secureNodePath(final SqlDialectType dialectType) {
      return SECURE_NODE_PATH + "/" + dialectType.name(); //$NON-NLS-1$
   }

   public static void savePasswordSecurely(final SqlDialectType dialectType, final String password) {
      try {
         final ISecurePreferences node = SecurePreferencesFactory.getDefault().node(secureNodePath(dialectType));
         node.put(SECURE_KEY_PASSWORD, password != null ? password : "", true); //$NON-NLS-1$
         node.flush();
      } catch (final Exception ex) {
         StatusUtil.log(ex);
      }
   }

   public static String loadPasswordSecurely(final SqlDialectType dialectType) {
      try {
         final ISecurePreferences root = SecurePreferencesFactory.getDefault();
         final String nodePath = secureNodePath(dialectType);
         if (root.nodeExists(nodePath)) {
            return root.node(nodePath).get(SECURE_KEY_PASSWORD, ""); //$NON-NLS-1$
         }
      } catch (final StorageException ex) {
         StatusUtil.log(ex);
      }
      return ""; //$NON-NLS-1$
   }

   public static String loadPasswordSecurely() {

      try {

         final ISecurePreferences root = SecurePreferencesFactory.getDefault();

         if (root.nodeExists(SECURE_NODE_PATH)) {
            return root.node(SECURE_NODE_PATH).get(SECURE_KEY_PASSWORD, ""); //$NON-NLS-1$
         }

      } catch (final StorageException ex) {
         StatusUtil.log(ex);
      }
      return ""; //$NON-NLS-1$
   }

   public boolean isInternal() {
      return dialectType == SqlDialectType.H2;
   }

   public String buildJdbcUrl(final ISqlDialect dialect) {
      return dialect.buildJdbcUrl(this);
   }

   /**
    * Builds JPA / Hibernate properties to pass into Persistence.createEntityManagerFactory(...).
    */
   public Map<String, Object> toHibernateProperties(final ISqlDialect dialect) {

      final Map<String, Object> props = new HashMap<>();
      props.put("jakarta.persistence.jdbc.driver", dialect.driverClassName()); //$NON-NLS-1$
      props.put("jakarta.persistence.jdbc.url", dialect.buildJdbcUrl(this)); //$NON-NLS-1$
      props.put("jakarta.persistence.jdbc.user", user); //$NON-NLS-1$
      props.put("jakarta.persistence.jdbc.password", password); //$NON-NLS-1$
      props.put("hibernate.dialect", dialect.hibernateDialectClass()); //$NON-NLS-1$

      if (dialect.supportsSchemas() && schema != null && !schema.isBlank()) {
         props.put("hibernate.default_schema", schema.trim()); //$NON-NLS-1$
      }

      return props;
   }

   public String getSummary() {

      if (isInternal()) {
         return "Internal H2 (" + databaseName + ")"; //$NON-NLS-1$ //$NON-NLS-2$
      }

      return dialectType.getDisplayName() + " @ " + host + ":" + port + "/" + databaseName; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
   }
}
