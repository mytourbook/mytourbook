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

import net.tourbook.Messages;
import net.tourbook.application.TourbookPlugin;

import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;

public class DialogExternalSqlConfiguration extends TitleAreaDialog {

   private static final IDialogSettings  _state     = TourbookPlugin.getState("net.tourbook.database.DialogExternalSqlConfiguration");//$NON-NLS-1$
   private static final IPreferenceStore _prefStore = TourbookPlugin.getPrefStore();

   /*
    * UI controls
    */

   private Button _btnSave;

   private Shell  _dialogShell;

   public DialogExternalSqlConfiguration() {

      super(Display.getDefault().getActiveShell());

      // make dialog resizable
      setShellStyle(getShellStyle() | SWT.RESIZE);
   }

   @Override
   protected void configureShell(final Shell shell) {

      super.configureShell(shell);

      _dialogShell = shell;

      // set window title
      shell.setText("External Database Configuration");
   }

   @Override
   protected void createButtonsForButtonBar(final Composite parent) {

      {
         /*
          * Button: Compact
          */
         _btnSave = createButton(
               parent,
               IDialogConstants.CLIENT_ID + 2,
               Messages.App_Action_Save,
               false);
         _btnSave.setToolTipText(Messages.Dialog_CompactDb_Button_Compact_Tooltip);
         _btnSave.addSelectionListener(SelectionListener.widgetSelectedAdapter(selectionEvent -> onSave()));
      }

      // create close button
      createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CLOSE_LABEL, true);
   }

   @Override
   protected Control createDialogArea(final Composite parent) {

      initUI(parent);

      final Control ui = createUI(parent);

      return ui;
   }

   private Control createUI(final Composite parent) {

      final Composite container = new Composite(parent, SWT.NONE);
      GridDataFactory.fillDefaults().grab(true, false).applyTo(container);
      GridLayoutFactory.fillDefaults().numColumns(1).applyTo(container);
      {
         new ExternalSqlConfigUI(container);
      }

      return container;
   }

   @Override
   protected IDialogSettings getDialogBoundsSettings() {

      // keep window size and position
      return _state;
   }

   private void initUI(final Composite parent) {

   }

   private void onSave() {

   }

}
