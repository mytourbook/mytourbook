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

import java.lang.reflect.InvocationTargetException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.OperationCanceledException;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.SubMonitor;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.operation.IRunnableWithProgress;

/**
 * Eclipse RCP progress and cancellation wrapper around {@link DatabaseCopier}.
 * Can be run either as a background {@link Job} or via {@link #asRunnableWithProgress()}
 * inside a modal {@link org.eclipse.jface.dialogs.ProgressMonitorDialog}.
 */
public class DatabaseCopyJob extends Job {

   private final Connection   _sourceConn;
   private final Connection   _targetConn;
   private final List<String> _targetTables;
   private final boolean      _clearTargetFirst;

   public DatabaseCopyJob(final String jobName,
                          final Connection sourceConn,
                          final Connection targetConn,
                          final List<String> targetTables,
                          final boolean clearTargetFirst) {
      super(jobName);

      _sourceConn = sourceConn;
      _targetConn = targetConn;
      _targetTables = targetTables;
      _clearTargetFirst = clearTargetFirst;

      setUser(true);
   }

   public IRunnableWithProgress asRunnableWithProgress() {
      return monitor -> {
         try {
            executeCopy(monitor);
         } catch (final OperationCanceledException e) {
            throw new InterruptedException("Database copy canceled by user.");
         } catch (final SQLException e) {
            throw new InvocationTargetException(e);
         }
      };
   }

   private void executeCopy(final IProgressMonitor monitor) throws SQLException {

      final SubMonitor subMonitor = SubMonitor.convert(monitor, "Preparing database copy...", 100);

      final DatabaseCopier copier = new DatabaseCopier(msg -> subMonitor.subTask(msg),
            () -> {
               if (subMonitor.isCanceled()) {
                  throw new OperationCanceledException();
               }
            });

      copier.copyDatabase(_sourceConn, _targetConn, _targetTables, _clearTargetFirst, subMonitor);
   }

   @Override
   protected IStatus run(final IProgressMonitor monitor) {
      try {
         executeCopy(monitor);
         return Status.OK_STATUS;

      } catch (final OperationCanceledException e) {
         return Status.CANCEL_STATUS;

      } catch (final SQLException e) {
         return new Status(
               IStatus.ERROR,
               "net.tourbook", //$NON-NLS-1$
               "Database copy failed: " + e.getMessage(),
               e);
      }
   }
}
