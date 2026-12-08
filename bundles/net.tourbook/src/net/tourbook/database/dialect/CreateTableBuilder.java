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

import java.util.ArrayList;
import java.util.List;

public final class CreateTableBuilder {

   private final String           _tableName;

   private final ISqlDialect      _sqlDialect;
   private final List<Definition> _allDefinitions = new ArrayList<>();

   private record Definition(String left, String right) {}

   public CreateTableBuilder(final String tableName, final ISqlDialect sqlDialect) {

      _tableName = tableName;
      _sqlDialect = sqlDialect;
   }

   public String build() {

      final int maxLeftWidth = _allDefinitions.stream()
            .mapToInt(def -> def.left().length())
            .max()
            .orElse(0);

      final String format = "%-" + maxLeftWidth + "s   %s";

      final List<String> formattedLines = new ArrayList<>(_allDefinitions.size());
      for (final Definition def : _allDefinitions) {
         formattedLines.add(String.format(format, def.left(), def.right()));
      }

      return "CREATE TABLE " + _tableName + " (\n   "
            + String.join(",\n   ", formattedLines)
            + "\n)";
   }

   public CreateTableBuilder column(final String columnName, final String typeAndModifiers) {

      _allDefinitions.add(new Definition(columnName, typeAndModifiers));

      return this;
   }

   /**
    * @param constraintName
    * @param columnName
    * @param refTable
    * @param refColumn
    * @param onDeleteAction
    *
    * @return
    */
   public CreateTableBuilder foreignKey(final String constraintName,
                                        final String columnName,
                                        final String refTable,
                                        final String refColumn,
                                        final String onDeleteAction) {

      final String suffix = (onDeleteAction == null || onDeleteAction.isBlank())
            ? ""
            : " " + onDeleteAction;

      _allDefinitions.add(new Definition(
            "CONSTRAINT",
            constraintName + " FOREIGN KEY (" + columnName + ") REFERENCES "
                  + refTable + " (" + refColumn + ")" + suffix));

      return this;
   }

   public CreateTableBuilder primaryKey(final String constraintName, final String... columnNames) {

      _allDefinitions.add(new Definition(
            "CONSTRAINT",
            constraintName + " PRIMARY KEY (" + String.join(", ", columnNames) + ")"));

      return this;
   }

   public CreateTableBuilder primaryKeyIdentity(final String columnName) {

      final String constraintName = _tableName + "_pk"; //$NON-NLS-1$

      // Split identity column definition into columnName and type/modifiers for alignment
      final String fullColDef = _sqlDialect.identityPrimaryKeyColumn(columnName);
      final int firstSpace = fullColDef.indexOf(' ');

      _allDefinitions.add(new Definition(
            fullColDef.substring(0, firstSpace),
            fullColDef.substring(firstSpace + 1)));

      _allDefinitions.add(new Definition(
            "CONSTRAINT",
            constraintName + " PRIMARY KEY (" + columnName + ")"));

      return this;
   }
}
