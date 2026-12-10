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

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import net.tourbook.database.dialect.ISqlDialect;
import net.tourbook.database.dialect.SqlDialectType;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.SubMonitor;

/**
 * Bidirectional JDBC table copier across H2, MariaDB/MySQL, PostgreSQL, and MS SQL Server.
 * Resolves FK dependency order dynamically, reports proportional Eclipse progress,
 * preserves explicit identity PKs, resets sequences, and verifies target row counts.
 */
public class DatabaseCopier {

   private static final int       BATCH_SIZE = 500;

   private final Consumer<String> _progressLogger;
   private final Runnable         _cancelCheck;

   private record ColumnInfo(String name, int jdbcType) {}

   private record ColumnMapping(String sourceName, String targetName, int targetJdbcType) {}

   private record TableMetadata(List<ColumnInfo> columns, String identityColumn) {}

   public DatabaseCopier(final Consumer<String> progressLogger) {

      this(progressLogger, () -> {});
   }

   public DatabaseCopier(final Consumer<String> progressLogger, final Runnable cancelCheck) {

      _progressLogger = progressLogger != null ? progressLogger : msg -> {};
      _cancelCheck = cancelCheck != null ? cancelCheck : () -> {};
   }

   private String buildInsertSql(final ISqlDialect targetDialect,
                                 final String targetTableName,
                                 final List<ColumnMapping> mappings,
                                 final boolean hasIdentityCol) {

      final String colList = mappings.stream()
            .map(m -> targetDialect.quoteIdentifier(m.targetName))
            .collect(Collectors.joining(", ")); //$NON-NLS-1$

      final String placeholders = mappings.stream()
            .map(m -> "?") //$NON-NLS-1$
            .collect(Collectors.joining(", ")); //$NON-NLS-1$

      final String overridingClause = (targetDialect.type() == SqlDialectType.POSTGRESQL && hasIdentityCol)
            ? " OVERRIDING SYSTEM VALUE" //$NON-NLS-1$
            : ""; //$NON-NLS-1$

      return "INSERT INTO " + targetDialect.quoteIdentifier(targetTableName) //$NON-NLS-1$
            + " (" + colList + ")" + overridingClause + " VALUES (" + placeholders + ")"; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$ //$NON-NLS-4$
   }

   private String buildSelectSql(final ISqlDialect sourceDialect,
                                 final String sourceTableName,
                                 final List<ColumnMapping> mappings) {

      final String colList = mappings.stream()
            .map(m -> sourceDialect.quoteIdentifier(m.sourceName))
            .collect(Collectors.joining(", ")); //$NON-NLS-1$

      return "SELECT " + colList + " FROM " + sourceDialect.quoteIdentifier(sourceTableName); //$NON-NLS-1$ //$NON-NLS-2$
   }

   private void clearTargetTables(final Connection targetConn,
                                  final ISqlDialect targetDialect,
                                  final List<String> insertOrder,
                                  final SubMonitor monitor) throws SQLException {

      final List<String> deleteOrder = new ArrayList<>(insertOrder);
      Collections.reverse(deleteOrder);

      final SubMonitor clearMonitor = SubMonitor.convert(monitor, "Clearing target tables...", deleteOrder.size());

      for (final String table : deleteOrder) {

         _cancelCheck.run();
         _progressLogger.accept("Clearing target table: %s".formatted(table));

         try (Statement stmt = targetConn.createStatement()) {
            stmt.executeUpdate("DELETE FROM " + targetDialect.quoteIdentifier(table)); //$NON-NLS-1$
         }

         clearMonitor.worked(1);
      }

      targetConn.commit();
      clearMonitor.done();
   }

   public void copyDatabase(final Connection sourceConn,
                            final Connection targetConn,
                            final List<String> targetTables,
                            final boolean clearTargetFirst) throws SQLException {

      copyDatabase(sourceConn, targetConn, targetTables, clearTargetFirst, null);
   }

   public void copyDatabase(final Connection sourceConn,
                            final Connection targetConn,
                            final List<String> allTargetTables,
                            final boolean isClearTargetFirst,
                            final IProgressMonitor monitor) throws SQLException {

      final ISqlDialect sourceDialect = ISqlDialect.forConnection(sourceConn);
      final ISqlDialect targetDialect = ISqlDialect.forConnection(targetConn);

      final boolean originalAutoCommit = targetConn.getAutoCommit();
      targetConn.setAutoCommit(false);

      try {

         if (targetDialect.type() == SqlDialectType.MARIADB_MYSQL) {
            try (Statement stmt = targetConn.createStatement()) {
               stmt.execute("SET SESSION sql_mode = CONCAT(@@SESSION.sql_mode, ',NO_AUTO_VALUE_ON_ZERO')"); //$NON-NLS-1$
            }
         }

         final List<String> allTables = (allTargetTables != null && !allTargetTables.isEmpty())
               ? allTargetTables
               : discoverUserTables(targetConn, targetDialect);

         final List<String> insertOrder = resolveForeignKeyOrder(targetConn, targetDialect, allTables);
         final int numTables = insertOrder.size();

         final SubMonitor rootMonitor = SubMonitor.convert(
               monitor,
               "Copying %d tables (%s -> %s)...".formatted(numTables, sourceDialect.type(), targetDialect.type()),
               100);

         rootMonitor.subTask("Counting source rows...");
         final Map<String, Long> rowCounts = countSourceRows(sourceConn, sourceDialect, insertOrder, rootMonitor.split(5));
         final long totalRows = rowCounts.values().stream().mapToLong(Long::longValue).sum();

         if (isClearTargetFirst) {
            clearTargetTables(targetConn, targetDialect, insertOrder, rootMonitor.split(5));
         } else {
            rootMonitor.worked(5);
         }

         final Map<String, Integer> tableTicks = new LinkedHashMap<>();
         int totalCopyTicks = 0;
         for (final String table : insertOrder) {
            final long rows = rowCounts.getOrDefault(table, 0L);
            final int ticks = (int) Math.min(Integer.MAX_VALUE / Math.max(1, numTables), (rows / BATCH_SIZE) + 1);
            tableTicks.put(table, ticks);
            totalCopyTicks += ticks;
         }

         final SubMonitor copyMonitor = rootMonitor.split(85);
         copyMonitor.setWorkRemaining(Math.max(1, totalCopyTicks));

         for (int tableIndex = 0; tableIndex < numTables; tableIndex++) {

            _cancelCheck.run();

            final String table = insertOrder.get(tableIndex);
            final long expectedRows = rowCounts.getOrDefault(table, 0L);
            final int allocatedTicks = tableTicks.get(table);

            copyMonitor.setTaskName("Copying table %d/%d: %s (%,d / %,d total rows)".formatted(
                  tableIndex + 1,
                  numTables,
                  table,
                  expectedRows,
                  totalRows));

            copyTable(
                  sourceConn,
                  sourceDialect,
                  targetConn,
                  targetDialect,
                  table,
                  expectedRows,
                  copyMonitor.split(allocatedTicks));

            targetConn.commit();
         }

         verifyTargetRowCounts(targetConn, targetDialect, insertOrder, rowCounts, rootMonitor.split(5));

         _progressLogger.accept("Database copy and verification completed successfully (%,d total rows across %d tables)".formatted(
               totalRows,
               numTables));

      } catch (final SQLException | RuntimeException e) {
         targetConn.rollback();
         throw e;
      } finally {
         targetConn.setAutoCommit(originalAutoCommit);
      }
   }

   private void copyTable(final Connection sourceConn,
                          final ISqlDialect sourceDialect,
                          final Connection targetConn,
                          final ISqlDialect targetDialect,
                          final String tableName,
                          final long expectedRows,
                          final SubMonitor tableMonitor) throws SQLException {

      final int expectedBatches = (int) (expectedRows / BATCH_SIZE) + 1;
      final SubMonitor tableProgress = SubMonitor.convert(tableMonitor, expectedBatches);

      try {
         final TableMetadata targetMeta = inspectTargetTable(targetConn, targetDialect, tableName);
         if (targetMeta.columns.isEmpty()) {
            return;
         }

         final String sourceTableName = resolveExactTableName(
               sourceConn.getMetaData(),
               sourceConn.getCatalog(),
               getDefaultSchema(sourceConn, sourceDialect),
               tableName);

         final Map<String, String> sourceColLookup = getSourceColumnsCaseInsensitive(
               sourceConn,
               sourceDialect,
               sourceTableName);

         final List<ColumnMapping> mappings = new ArrayList<>();
         for (final ColumnInfo targetCol : targetMeta.columns) {
            final String sourceColName = sourceColLookup.get(targetCol.name.toUpperCase(Locale.ROOT));
            if (sourceColName != null) {
               mappings.add(new ColumnMapping(sourceColName, targetCol.name, targetCol.jdbcType));
            }
         }

         if (mappings.isEmpty()) {
            return;
         }

         final boolean hasIdentityCol = targetMeta.identityColumn != null
               && mappings.stream().anyMatch(m -> m.targetName.equalsIgnoreCase(targetMeta.identityColumn));

         final String selectSql = buildSelectSql(sourceDialect, sourceTableName, mappings);
         final String insertSql = buildInsertSql(targetDialect, tableName, mappings, hasIdentityCol);

         _progressLogger.accept("Copying table: %s".formatted(tableName));

         final boolean needsMssqlIdentityInsert = targetDialect.type() == SqlDialectType.MSSQL && hasIdentityCol;
         if (needsMssqlIdentityInsert) {
            setMssqlIdentityInsert(targetConn, targetDialect, tableName, true);
         }

         long rowCount = 0;
         try (Statement selectStmt = sourceConn.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
               ResultSet rs = selectStmt.executeQuery(selectSql);
               PreparedStatement insertStmt = targetConn.prepareStatement(insertSql)) {

            selectStmt.setFetchSize(BATCH_SIZE);

            while (rs.next()) {

               for (int i = 0; i < mappings.size(); i++) {
                  copyValue(rs, i + 1, insertStmt, i + 1, mappings.get(i).targetJdbcType);
               }
               insertStmt.addBatch();
               rowCount++;

               if (rowCount % BATCH_SIZE == 0) {
                  _cancelCheck.run();
                  insertStmt.executeBatch();
                  tableProgress.worked(1);
                  _progressLogger.accept("  %s: %,d / %,d rows...".formatted(tableName, rowCount, expectedRows));
               }
            }

            if (rowCount % BATCH_SIZE != 0) {
               _cancelCheck.run();
               insertStmt.executeBatch();
            }

         } finally {
            if (needsMssqlIdentityInsert) {
               setMssqlIdentityInsert(targetConn, targetDialect, tableName, false);
            }
         }

         if (hasIdentityCol) {
            restartIdentityToCurrentMax(targetConn, targetDialect, tableName, targetMeta.identityColumn);
         }

         _progressLogger.accept("  Copied %,d rows into %s".formatted(rowCount, tableName));

      } finally {
         tableProgress.done();
      }
   }

   private void copyValue(final ResultSet rs,
                          final int srcIdx,
                          final PreparedStatement ps,
                          final int dstIdx,
                          final int targetJdbcType) throws SQLException {

      final Object val = rs.getObject(srcIdx);
      if (val == null || rs.wasNull()) {
         ps.setNull(dstIdx, targetJdbcType);
         return;
      }

      switch (targetJdbcType) {
      case Types.BLOB, Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY -> {
         final byte[] bytes = rs.getBytes(srcIdx);
         if (bytes == null) {
            ps.setNull(dstIdx, targetJdbcType);
         } else {
            ps.setBytes(dstIdx, bytes);
         }
      }
      case Types.CLOB, Types.NCLOB, Types.LONGVARCHAR, Types.LONGNVARCHAR -> {
         final String text = rs.getString(srcIdx);
         if (text == null) {
            ps.setNull(dstIdx, targetJdbcType);
         } else {
            ps.setString(dstIdx, text);
         }
      }
      case Types.BOOLEAN, Types.BIT                                       -> {
         if (val instanceof final Boolean b) {
            ps.setBoolean(dstIdx, b);
         } else if (val instanceof final Number n) {
            ps.setBoolean(dstIdx, n.intValue() != 0);
         } else {
            ps.setBoolean(dstIdx, Boolean.parseBoolean(val.toString()));
         }
      }
      default                                                             -> ps.setObject(dstIdx, val);
      }
   }

   private Map<String, Long> countSourceRows(final Connection sourceConn,
                                             final ISqlDialect sourceDialect,
                                             final List<String> tables,
                                             final SubMonitor monitor) throws SQLException {

      final Map<String, Long> counts = new LinkedHashMap<>();
      final SubMonitor scanMonitor = SubMonitor.convert(monitor, tables.size());

      final DatabaseMetaData meta = sourceConn.getMetaData();
      final String catalog = sourceConn.getCatalog();
      final String schema = getDefaultSchema(sourceConn, sourceDialect);

      for (final String table : tables) {
         _cancelCheck.run();
         final String exactSourceTable = resolveExactTableName(meta, catalog, schema, table);
         final String sql = "SELECT COUNT(*) FROM " + sourceDialect.quoteIdentifier(exactSourceTable); //$NON-NLS-1$

         long count = 0L;
         try (Statement stmt = sourceConn.createStatement();
               ResultSet rs = stmt.executeQuery(sql)) {
            if (rs.next()) {
               count = rs.getLong(1);
            }
         } catch (final SQLException e) {
            count = 0L;
         }

         counts.put(table, count);
         scanMonitor.worked(1);
      }

      scanMonitor.done();
      return counts;
   }

   private List<String> discoverUserTables(final Connection conn, final ISqlDialect dialect) throws SQLException {

      final List<String> allTables = new ArrayList<>();
      final DatabaseMetaData meta = conn.getMetaData();
      final String schema = getDefaultSchema(conn, dialect);

      try (ResultSet rs = meta.getTables(conn.getCatalog(), schema, "%", new String[] { "TABLE" })) { //$NON-NLS-1$ //$NON-NLS-2$
         while (rs.next()) {
            final String tableName = rs.getString("TABLE_NAME"); //$NON-NLS-1$
            final String tableSchem = rs.getString("TABLE_SCHEM"); //$NON-NLS-1$
            if ("sys".equalsIgnoreCase(tableSchem) || "INFORMATION_SCHEMA".equalsIgnoreCase(tableSchem)) { //$NON-NLS-1$ //$NON-NLS-2$
               continue;
            }
            allTables.add(tableName);
         }
      }
      return allTables;
   }

   private String getDefaultSchema(final Connection conn, final ISqlDialect dialect) throws SQLException {
      final String schema = conn.getSchema();
      if (schema != null && !schema.isEmpty()) {
         return schema;
      }
      return switch (dialect.type()) {
      case H2            -> "PUBLIC"; //$NON-NLS-1$
      case POSTGRESQL    -> "public"; //$NON-NLS-1$
      case MSSQL         -> "dbo"; //$NON-NLS-1$
      case MARIADB_MYSQL -> null;
      };
   }

   private Map<String, String> getSourceColumnsCaseInsensitive(final Connection sourceConn,
                                                               final ISqlDialect sourceDialect,
                                                               final String sourceTableName) throws SQLException {

      final Map<String, String> cols = new LinkedHashMap<>();
      final String sql = "SELECT * FROM " + sourceDialect.quoteIdentifier(sourceTableName) + " WHERE 1 = 0"; //$NON-NLS-1$ //$NON-NLS-2$

      try (Statement stmt = sourceConn.createStatement();
            ResultSet rs = stmt.executeQuery(sql)) {
         final ResultSetMetaData rsMeta = rs.getMetaData();
         for (int i = 1; i <= rsMeta.getColumnCount(); i++) {
            final String label = rsMeta.getColumnLabel(i);
            cols.put(label.toUpperCase(Locale.ROOT), label);
         }
      }
      return cols;
   }

   private TableMetadata inspectTargetTable(final Connection conn,
                                            final ISqlDialect dialect,
                                            final String tableName) throws SQLException {

      final DatabaseMetaData meta = conn.getMetaData();
      final String catalog = conn.getCatalog();
      final String schema = getDefaultSchema(conn, dialect);
      final String exactName = resolveExactTableName(meta, catalog, schema, tableName);

      final List<ColumnInfo> cols = new ArrayList<>();
      String identityCol = null;

      try (ResultSet rs = meta.getColumns(catalog, schema, exactName, "%")) { //$NON-NLS-1$

         while (rs.next()) {

            final String colName = rs.getString("COLUMN_NAME"); //$NON-NLS-1$
            final int jdbcType = rs.getInt("DATA_TYPE"); //$NON-NLS-1$
            final String isAutoInc = rs.getString("IS_AUTOINCREMENT"); //$NON-NLS-1$
            final String isGenerated = rs.getString("IS_GENERATEDCOLUMN"); //$NON-NLS-1$

            if ("YES".equalsIgnoreCase(isGenerated) && !"YES".equalsIgnoreCase(isAutoInc)) { //$NON-NLS-1$ //$NON-NLS-2$
               continue;
            }

            if ("YES".equalsIgnoreCase(isAutoInc)) { //$NON-NLS-1$
               identityCol = colName;
            }
            cols.add(new ColumnInfo(colName, jdbcType));
         }
      }

      return new TableMetadata(cols, identityCol);
   }

   private String resolveExactTableName(final DatabaseMetaData meta,
                                        final String catalog,
                                        final String schema,
                                        final String tableName) throws SQLException {

      try (ResultSet rs = meta.getTables(catalog, schema, "%", new String[] { "TABLE" })) { //$NON-NLS-1$ //$NON-NLS-2$
         while (rs.next()) {
            final String found = rs.getString("TABLE_NAME"); //$NON-NLS-1$
            if (found != null && found.equalsIgnoreCase(tableName)) {
               return found;
            }
         }
      }
      return tableName;
   }

   private List<String> resolveForeignKeyOrder(final Connection conn,
                                               final ISqlDialect dialect,
                                               final List<String> tables) throws SQLException {

      final DatabaseMetaData meta = conn.getMetaData();
      final String catalog = conn.getCatalog();
      final String schema = getDefaultSchema(conn, dialect);

      final Map<String, String> canonicalNames = new LinkedHashMap<>();
      for (final String t : tables) {
         canonicalNames.put(t.toUpperCase(Locale.ROOT), t);
      }

      final Map<String, Set<String>> dependencies = new LinkedHashMap<>();
      final Map<String, Set<String>> dependents = new LinkedHashMap<>();
      for (final String upper : canonicalNames.keySet()) {
         dependencies.put(upper, new LinkedHashSet<>());
         dependents.put(upper, new LinkedHashSet<>());
      }

      for (final Map.Entry<String, String> entry : canonicalNames.entrySet()) {
         final String childUpper = entry.getKey();
         final String childActual = resolveExactTableName(meta, catalog, schema, entry.getValue());

         try (ResultSet fkRs = meta.getImportedKeys(catalog, schema, childActual)) {
            while (fkRs.next()) {
               final String parentTable = fkRs.getString("PKTABLE_NAME"); //$NON-NLS-1$
               if (parentTable == null) {
                  continue;
               }
               final String parentUpper = parentTable.toUpperCase(Locale.ROOT);
               if (!parentUpper.equals(childUpper) && canonicalNames.containsKey(parentUpper)) {
                  dependencies.get(childUpper).add(parentUpper);
                  dependents.get(parentUpper).add(childUpper);
               }
            }
         }
      }

      final Deque<String> ready = new ArrayDeque<>();
      for (final Map.Entry<String, Set<String>> entry : dependencies.entrySet()) {
         if (entry.getValue().isEmpty()) {
            ready.add(entry.getKey());
         }
      }

      final List<String> sorted = new ArrayList<>(canonicalNames.size());
      while (!ready.isEmpty()) {
         final String current = ready.poll();
         sorted.add(canonicalNames.get(current));

         for (final String child : dependents.get(current)) {
            final Set<String> childDeps = dependencies.get(child);
            childDeps.remove(current);
            if (childDeps.isEmpty()) {
               ready.add(child);
            }
         }
      }

      if (sorted.size() < canonicalNames.size()) {
         for (final Map.Entry<String, String> entry : canonicalNames.entrySet()) {
            if (!sorted.contains(entry.getValue())) {
               sorted.add(entry.getValue());
            }
         }
      }

      return sorted;
   }

   public void restartIdentityToCurrentMax(final Connection conn,
                                           final ISqlDialect dialect,
                                           final String table,
                                           final String identityColumn) throws SQLException {

      final String quotedTable = dialect.quoteIdentifier(table);
      final String quotedCol = dialect.quoteIdentifier(identityColumn);

      long currentMaxId = 0L;
      final String maxQuery = "SELECT COALESCE(MAX(" + quotedCol + "), 0) FROM " + quotedTable; //$NON-NLS-1$ //$NON-NLS-2$

      try (Statement stmt = conn.createStatement();
            ResultSet rs = stmt.executeQuery(maxQuery)) {
         if (rs.next()) {
            currentMaxId = rs.getLong(1);
         }
      }

      final String restartSql = dialect.restartIdentitySql(quotedTable, quotedCol, currentMaxId);
      if (restartSql != null && !restartSql.isBlank()) {
         try (Statement stmt = conn.createStatement()) {
            stmt.execute(restartSql);
         }
      }
   }

   private void setMssqlIdentityInsert(final Connection conn,
                                       final ISqlDialect dialect,
                                       final String tableName,
                                       final boolean enable) throws SQLException {

      final String sql = "SET IDENTITY_INSERT " + dialect.quoteIdentifier(tableName) + (enable ? " ON" : " OFF"); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
      try (Statement stmt = conn.createStatement()) {
         stmt.execute(sql);
      }
   }

   private void verifyTargetRowCounts(final Connection targetConn,
                                      final ISqlDialect targetDialect,
                                      final List<String> tables,
                                      final Map<String, Long> expectedSourceCounts,
                                      final SubMonitor monitor) throws SQLException {

      final SubMonitor verifyMonitor = SubMonitor.convert(monitor, "Verifying copied row counts...", tables.size()); //$NON-NLS-1$
      final List<String> mismatches = new ArrayList<>();

      for (final String table : tables) {
         _cancelCheck.run();
         verifyMonitor.subTask("Verifying table: " + table); //$NON-NLS-1$

         final long expected = expectedSourceCounts.getOrDefault(table, 0L);
         final String sql = "SELECT COUNT(*) FROM " + targetDialect.quoteIdentifier(table); //$NON-NLS-1$

         long actual = 0L;
         try (Statement stmt = targetConn.createStatement();
               ResultSet rs = stmt.executeQuery(sql)) {
            if (rs.next()) {
               actual = rs.getLong(1);
            }
         }

         if (actual != expected) {
            mismatches.add(String.format("%s (expected %,d, found %,d)", table, expected, actual)); //$NON-NLS-1$
         }

         verifyMonitor.worked(1);
      }

      if (!mismatches.isEmpty()) {
         throw new SQLException(
               "Database copy verification failed — row count mismatch in: " + String.join(", ", mismatches)); //$NON-NLS-1$ //$NON-NLS-2$
      }

      verifyMonitor.done();
   }
}
