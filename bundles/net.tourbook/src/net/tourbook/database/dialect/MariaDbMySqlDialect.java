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
package net.tourbook.database.dialect;

import net.tourbook.database.DbConnectionProfile;

final class MariaDbMySqlDialect implements ISqlDialect {

   @Override
   public SqlDialectType type() {
      return SqlDialectType.MARIADB_MYSQL;
   }

   @Override
   public String identityPrimaryKeyColumn(final String col) {
      return col + " BIGINT NOT NULL AUTO_INCREMENT";
   }

   @Override
   public String blobType() {
      return "LONGBLOB";
   }

   @Override
   public String clobType() {
      return "LONGTEXT";
   }

   @Override
   public String varcharType(final int len) {

      if (len > 16000) {
         return "MEDIUMTEXT"; //$NON-NLS-1$
      }

      return "VARCHAR(" + len + ")"; //$NON-NLS-1$ //$NON-NLS-2$
   }

   @Override
   public String doubleType() {
      return "DOUBLE PRECISION";
   }

   @Override
   public String booleanType() {
      return "BOOLEAN";
   }

   @Override
   public String booleanDefault(final boolean val) {
      return val ? "1" : "0";
   }

   @Override
   public String quoteIdentifier(final String id) {
      return "`" + id + "`";
   }

   @Override
   public String pingQuery() {
      return "SELECT 1";
   }

   @Override
   public String limitOffsetPlaceholders() {
      return "LIMIT ? OFFSET ?";
   }

   @Override
   public String restartIdentitySql(final String table, final String col, final long maxId) {
      return "ALTER TABLE " + table + " AUTO_INCREMENT = " + (maxId + 1);
   }

   @Override
   public String alterColumnTypeSql(final String table, final String col, final String newType) {
      return "ALTER TABLE " + table + " MODIFY COLUMN " + col + " " + newType;
   }

   @Override
   public String renameIndexSql(final String table, final String oldIndex, final String newIndex) {
      return "ALTER TABLE " + table + " RENAME INDEX " + oldIndex + " TO " + newIndex;
   }

   @Override
   public String dropIndexSql(final String table, final String indexName) {
      return "DROP INDEX " + indexName + " ON " + table; //$NON-NLS-1$ //$NON-NLS-2$
   }

   @Override
   public int defaultPort() {
      return 3306;
   }

   @Override
   public boolean supportsSchemas() {
      return false;
   }

   @Override
   public String defaultSchema() {
      return ""; //$NON-NLS-1$
   }

   @Override
   public String defaultJdbcOptions() {
      return "rewriteBatchedStatements=true&maxAllowedPacket=268435456"; //$NON-NLS-1$
   }

   @Override
   public String driverClassName() {
      return "org.mariadb.jdbc.Driver"; //$NON-NLS-1$
   }

   @Override
   public String hibernateDialectClass() {
      return "org.hibernate.dialect.MariaDBDialect"; //$NON-NLS-1$
   }

   @Override
   public String buildJdbcUrl(final DbConnectionProfile profile) {

      final StringBuilder url = new StringBuilder("jdbc:mariadb://") //$NON-NLS-1$
            .append(profile.host())
            .append(':')
            .append(profile.port())
            .append('/')
            .append(profile.databaseName());

      if (profile.jdbcOptions() != null && !profile.jdbcOptions().isBlank()) {
         final String opts = profile.jdbcOptions().trim();
         url.append(opts.startsWith("?") ? opts : "?" + opts); //$NON-NLS-1$ //$NON-NLS-2$
      }
      
      return url.toString();
   }

}
