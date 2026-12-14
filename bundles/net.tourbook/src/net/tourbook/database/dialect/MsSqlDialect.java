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

final class MsSqlDialect implements ISqlDialect {

   @Override
   public SqlDialectType type() {
      return SqlDialectType.MSSQL;
   }

   @Override
   public String identityPrimaryKeyColumn(final String col) {
      return col + " BIGINT NOT NULL IDENTITY(1,1)";
   }

   @Override
   public String blobType() {
      return "VARBINARY(MAX)";
   }

   @Override
   public String clobType() {
      return "NVARCHAR(MAX)";
   }

   @Override
   public String varcharType(final int len) {

      if (len > 4000) {
         return "NVARCHAR(MAX)"; //$NON-NLS-1$
      }

      return "NVARCHAR(" + len + ")"; //$NON-NLS-1$ //$NON-NLS-2$
   }
   
   @Override
   public String doubleType() {
      return "FLOAT";
   }

   @Override
   public String booleanType() {
      return "BIT";
   }

   @Override
   public String booleanDefault(final boolean val) {
      return val ? "1" : "0";
   }

   @Override
   public String quoteIdentifier(final String id) {
      return "\"" + id + "\"";
   }

   @Override
   public String pingQuery() {
      return "SELECT 1";
   }

   @Override
   public String limitOffsetPlaceholders() {
      // Requires an ORDER BY clause on the SELECT statement
      return "OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
   }

   @Override
   public String restartIdentitySql(final String table, final String col, final long maxId) {

      final String unquoted = table.replace("\"", "").replace("[", "").replace("]", "");
      
      if (maxId <= 0) {
      
         // Only reseed to 0 if the table previously generated an identity value; otherwise leave seed at 1
         return "IF IDENT_CURRENT('" + unquoted + "') IS NOT NULL DBCC CHECKIDENT ('" + unquoted + "', RESEED, 0)";
      }
      
      return "DBCC CHECKIDENT ('" + unquoted + "', RESEED, " + maxId + ")";
   }

   @Override
   public String addColumnSql(final String table, final String col, final String typeAndModifiers) {
      return "ALTER TABLE " + table + " ADD " + col + " " + typeAndModifiers;
   }

   @Override
   public String renameColumnSql(final String table, final String oldCol, final String newCol) {
      return "EXEC sp_rename '" + table + "." + oldCol + "', '" + newCol + "', 'COLUMN'";
   }

   @Override
   public String alterColumnTypeSql(final String table, final String col, final String newType) {
      return "ALTER TABLE " + table + " ALTER COLUMN " + col + " " + newType;
   }

   @Override
   public String renameIndexSql(final String table, final String oldIndex, final String newIndex) {
      return "EXEC sp_rename '" + table + "." + oldIndex + "', '" + newIndex + "', 'INDEX'";
   }

   @Override
   public String dropIndexSql(final String table, final String indexName) {
      return "DROP INDEX " + indexName + " ON " + table; //$NON-NLS-1$ //$NON-NLS-2$
   }

   @Override
   public int defaultPort() {
      return 1433;
   }

   @Override
   public boolean supportsSchemas() {
      return true;
   }

   @Override
   public String defaultSchema() {
      return "dbo"; //$NON-NLS-1$
   }

   @Override
   public String defaultJdbcOptions() {
      return "encrypt=true;trustServerCertificate=true"; //$NON-NLS-1$
   }

   @Override
   public String driverClassName() {
      return "com.microsoft.sqlserver.jdbc.SQLServerDriver"; //$NON-NLS-1$
   }

   @Override
   public String hibernateDialectClass() {
      return "org.hibernate.dialect.SQLServerDialect"; //$NON-NLS-1$
   }

   @Override
   public String buildJdbcUrl(final DbConnectionProfile profile) {

      final StringBuilder url = new StringBuilder("jdbc:sqlserver://") //$NON-NLS-1$
            .append(profile.host())
            .append(':')
            .append(profile.port())
            .append(";databaseName=") //$NON-NLS-1$
            .append(profile.databaseName());

      if (profile.jdbcOptions() != null && !profile.jdbcOptions().isBlank()) {
         final String opts = profile.jdbcOptions().trim();
         url.append(opts.startsWith(";") ? opts : ";" + opts); //$NON-NLS-1$ //$NON-NLS-2$
      }
      
      return url.toString();
   }
}
