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
import java.sql.SQLException;
import java.util.Locale;

public enum SqlDialectType {

// SET_FORMATTING_OFF

   H2             ("Embedded H2"),
   MARIADB_MYSQL  ("MariaDB / MySQL"),
   POSTGRESQL     ("PostgreSQL"),
   MSSQL          ("Microsoft SQL Server")
   ;

// SET_FORMATTING_ON

   private final String _displayName;

   SqlDialectType(final String displayName) {
      _displayName = displayName;
   }

   public static SqlDialectType fromConnection(final Connection conn) throws SQLException {

      final String product = conn.getMetaData()
            .getDatabaseProductName()
            .toLowerCase(Locale.ROOT);

      if (product.contains("h2")) {
         return H2;
      }
      if (product.contains("mariadb") || product.contains("mysql")) {
         return MARIADB_MYSQL;
      }
      if (product.contains("postgresql")) {
         return POSTGRESQL;
      }
      if (product.contains("microsoft") || product.contains("sql server")) {
         return MSSQL;
      }

      throw new SQLException("Unsupported database product: " + product); //$NON-NLS-1$
   }

   public String getDisplayName() {
      return _displayName;
   }
}
