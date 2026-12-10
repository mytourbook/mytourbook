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
   public String limitOffsetClause(final int limit, final long offset) {
      // Requires an ORDER BY clause on the SELECT statement
      return "OFFSET " + offset + " ROWS FETCH NEXT " + limit + " ROWS ONLY";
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

}
