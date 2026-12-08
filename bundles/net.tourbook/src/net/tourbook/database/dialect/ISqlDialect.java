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

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;

public interface ISqlDialect {

   static ISqlDialect forConnection(final Connection conn) throws SQLException {
      
      return switch (SqlDialectType.fromConnection(conn)) {
         case H2            -> new H2Dialect();
         case MARIADB_MYSQL -> new MariaDbMySqlDialect();
         case POSTGRESQL    -> new PostgreSqlDialect();
         case MSSQL         -> new MsSqlDialect();
      };
   }

   SqlDialectType type();

   // --- Column & Data Types ---

   String identityPrimaryKeyColumn(String columnName);
   String blobType();
   String clobType();
   String varcharType(int length);
   String doubleType();
   String booleanType();
   String booleanDefault(boolean value);

   // --- Identifiers, Queries & Sequences ---

   String quoteIdentifier(String identifier);
   String pingQuery();
   String limitOffsetClause(int limit, long offset);
   String restartIdentitySql(String table, String column, long currentMaxId);

   // --- Schema Migrations (updateDb_*) ---

   default String addColumnSql(final String table, final String column, final String typeAndModifiers) {
      return "ALTER TABLE " + table + " ADD COLUMN " + column + " " + typeAndModifiers;
   }

   default String dropColumnSql(final String table, final String column) {
      return "ALTER TABLE " + table + " DROP COLUMN " + column;
   }
   
   default String renameColumnSql(final String table, final String oldColumn, final String newColumn) {
      return "ALTER TABLE " + table + " RENAME COLUMN " + oldColumn + " TO " + newColumn;
   }

   String alterColumnTypeSql(String table, String column, String newTypeAndModifiers);
   String dropIndexSql(String table, String indexName);

   // --- Safe Metadata Helpers ---

   default boolean isTableExists(final Connection conn, final String tableName) throws SQLException {

      final DatabaseMetaData meta = conn.getMetaData();
      final String[] candidates = {
            tableName.toUpperCase(Locale.ROOT),
            tableName.toLowerCase(Locale.ROOT)
      };

      for (final String candidate : candidates) {
         try (ResultSet rs = meta.getTables(null, null, candidate, new String[] { "TABLE" })) {
            if (rs.next()) {
               return true;
            }
         }
      }
      return false;
   }

   default boolean isColumnExists(final Connection conn,
                                  final String tableName,
                                  final String columnName) throws SQLException {

      final DatabaseMetaData meta = conn.getMetaData();

      final String[] tableCandidates = {
            tableName.toUpperCase(Locale.ROOT),
            tableName.toLowerCase(Locale.ROOT)
      };

      final String[] colCandidates = {
            columnName.toUpperCase(Locale.ROOT),
            columnName.toLowerCase(Locale.ROOT)
      };

      for (final String tbl : tableCandidates) {
         for (final String col : colCandidates) {
            try (ResultSet rs = meta.getColumns(null, null, tbl, col)) {
               if (rs.next()) {
                  return true;
               }
            }
         }
      }

      return false;
   }
   
   /**
    * @param conn
    * @param tableName
    * @param indexName
    * 
    * @return Returns <code>true</code> when the index name already exists
    * 
    * @throws SQLException
    */
   default boolean isIndexExistsByName(final Connection conn,
                                       final String tableName,
                                       final String indexName) throws SQLException {

      final DatabaseMetaData meta = conn.getMetaData();
      final String catalog = conn.getCatalog();

      final String[] allTableCandidates = {
            tableName.toUpperCase(Locale.ROOT),
            tableName.toLowerCase(Locale.ROOT)
      };

      for (final String upperOrLowerTableName : allTableCandidates) {

         try (ResultSet rs = meta.getIndexInfo(catalog, null, upperOrLowerTableName, false, false)) {

            while (rs.next()) {

               final String existingIndex = rs.getString("INDEX_NAME"); //$NON-NLS-1$

               if (existingIndex != null && existingIndex.equalsIgnoreCase(indexName)) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   default boolean isColumnLeadingIndexExists(final Connection conn,
                                              final String tableName,
                                              final String columnName) throws SQLException {

      final DatabaseMetaData meta = conn.getMetaData();
      final String catalog = conn.getCatalog();
      final String targetCol = columnName.toUpperCase(Locale.ROOT);

      final String[] allTableCandidates = {
            tableName.toUpperCase(Locale.ROOT),
            tableName.toLowerCase(Locale.ROOT)
      };

      for (final String tbl : allTableCandidates) {

         try (ResultSet rs = meta.getIndexInfo(catalog, null, tbl, false, false)) {

            while (rs.next()) {

               final String existingCol = rs.getString("COLUMN_NAME"); //$NON-NLS-1$
               final short ordinalPos = rs.getShort("ORDINAL_POSITION"); //$NON-NLS-1$

               if (ordinalPos == 1
                     && existingCol != null
                     && targetCol.equals(existingCol.toUpperCase(Locale.ROOT))) {

                  return true;
               }
            }
         }
      }

      return false;
   }
   
   default String renameIndexSql(final String table, final String oldIndex, final String newIndex) {
      
      return "ALTER INDEX " + oldIndex + " RENAME TO " + newIndex;
   }

   default void restartIdentityToCurrentMax(final Connection conn,
                                            final String table,
                                            final String pkColumn) throws SQLException {

      long maxId = 0;
      final String maxSql = "SELECT COALESCE(MAX(" + pkColumn + "), 0) FROM " + table;

      try (Statement stmt = conn.createStatement();
           ResultSet rs = stmt.executeQuery(maxSql)) {

         if (rs.next()) {
            maxId = rs.getLong(1);
         }

         // Use execute() instead of executeUpdate() because PostgreSQL setval() returns a result row
         stmt.execute(restartIdentitySql(table, pkColumn, maxId));
      }
   }
}
