/*******************************************************************************
 * Copyright (C) 2005, 2026 Wolfgang Schramm and Contributors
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
package net.tourbook.ui.action;

import java.io.IOException;

import net.tourbook.Messages;
import net.tourbook.application.TourbookPlugin;
import net.tourbook.common.util.StatusUtil;
import net.tourbook.database.TourDatabase;
import net.tourbook.preferences.ITourbookPreferences;
import net.tourbook.tour.TourManager;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.IPersistentPreferenceStore;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.PlatformUI;

public class ActionHandler_Database_ConsistencyCheck extends AbstractHandler {

   private static final IPreferenceStore _prefStore = TourbookPlugin.getPrefStore();

   @Override
   public Object execute(final ExecutionEvent event) throws ExecutionException {

      if (TourManager.isTourModified()) {
         return null;
      }

      if (TourDatabase.isExternalDatabase()) {

         // an external db is not supported

         MessageDialog.openInformation(

               Display.getDefault().getActiveShell(),
               Messages.Dialog_ConsistencyCheck_Title,
               Messages.Dialog_ConsistencyCheck_Message_OnlyForH2);

         return null;
      }

      final Display display = Display.getDefault();

      if (new MessageDialog(display.getActiveShell(),

            Messages.Dialog_ConsistencyCheck_Title,
            null, // no title image

            Messages.Dialog_ConsistencyCheck_Message_RunAfterRestart,
            MessageDialog.QUESTION,

            1, // default index

            // define buttons
            Messages.Dialog_ConsistencyCheck_Action_RestartAndCheck,
            Messages.App_Action_Cancel

      ).open() == IDialogConstants.OK_ID) {

         // set flag that the h2 should be checked
         _prefStore.setValue(ITourbookPreferences.TOUR_DATABASE_IS_RUN_TOOL_CHECK_H2_CONSISTENCY, true);

         // force save pref store to file
         if (_prefStore instanceof final IPersistentPreferenceStore prefStoreWithSave) {
            try {
               prefStoreWithSave.save();
            } catch (final IOException e) {
               StatusUtil.log(e);
            }
         }

         display.asyncExec(() -> PlatformUI.getWorkbench().restart());
      }

      return null;
   }
}
