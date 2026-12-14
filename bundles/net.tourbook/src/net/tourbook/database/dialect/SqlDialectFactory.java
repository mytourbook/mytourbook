package net.tourbook.database.dialect;

import java.sql.Connection;
import java.sql.SQLException;

public final class SqlDialectFactory {

   private static final ISqlDialect H2_DIALECT         = new H2Dialect();
   private static final ISqlDialect MARIADB_DIALECT    = new MariaDbMySqlDialect();
   private static final ISqlDialect POSTGRESQL_DIALECT = new PostgreSqlDialect();
   private static final ISqlDialect MSSQL_DIALECT      = new MsSqlDialect();

   private SqlDialectFactory() {}

   public static ISqlDialect getDialect(final Connection conn) throws SQLException {

      return getDialect(SqlDialectType.fromConnection(conn));
   }

   public static ISqlDialect getDialect(final SqlDialectType type) {

      if (type == null) {
         return H2_DIALECT;
      }

      return switch (type) {

         case H2            -> H2_DIALECT;
         case MARIADB_MYSQL -> MARIADB_DIALECT;
         case POSTGRESQL    -> POSTGRESQL_DIALECT;
         case MSSQL         -> MSSQL_DIALECT;
      };
   }
}
