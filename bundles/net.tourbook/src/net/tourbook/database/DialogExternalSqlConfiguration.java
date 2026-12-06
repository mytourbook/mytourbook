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

import net.tourbook.application.TourbookPlugin;
import net.tourbook.common.UI;
import net.tourbook.common.util.Util;

import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;

public class DialogExternalSqlConfiguration extends TitleAreaDialog {

   private static final IDialogSettings _state = TourbookPlugin.getState("net.tourbook.database.DialogExternalSqlConfiguration");//$NON-NLS-1$

   private boolean                      _isConnectionSuccessful;
   private Exception                    _lastConnectionException;

   private ExternalSqlConfigUI          _configUI;

   /*
    * UI controls
    */
   private Button _btnTestConnection;

   public DialogExternalSqlConfiguration(final Exception lastConnectionException) {

      super(Display.getDefault().getActiveShell());

      _lastConnectionException = lastConnectionException;

      // make dialog resizable
      setShellStyle(getShellStyle() | SWT.RESIZE);
   }

   @Override
   protected void configureShell(final Shell shell) {

      super.configureShell(shell);

      // set window title
      shell.setText("External Database Configuration");
   }

   @Override
   public void create() {

      super.create();

      setTitle("Configure the external sql database");

      if (_lastConnectionException != null) {
         setErrorMessage(createConnectionErrorMessage(_lastConnectionException));
      }
   }

   @Override
   protected void createButtonsForButtonBar(final Composite parent) {

      {
         /*
          * Button: Test connection
          */
         _btnTestConnection = createButton(
               parent,
               IDialogConstants.CLIENT_ID + 2,
               "&Test Connection",
               false);
         _btnTestConnection.setToolTipText("Test connection with the current configuration");

         _btnTestConnection.addSelectionListener(SelectionListener.widgetSelectedAdapter(selectionEvent -> onTestConnection()));
      }

      // create close button
      createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CLOSE_LABEL, true);
   }

   String createConnectionErrorMessage(final Exception exception) {

      if (exception == null) {
         return "null";
      }

      final String stackTrace = Util.getStackTrace(exception);

      return "Cannot connect to the external database" + UI.NEW_LINE + stackTrace;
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
      GridLayoutFactory.swtDefaults().numColumns(1).applyTo(container);
      {
         _configUI = new ExternalSqlConfigUI(container);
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

   public boolean isConnectionSuccessful() {
      return _isConnectionSuccessful;
   }

   private void onTestConnection() {

      _configUI.saveState_ExternalDatabase();

      setMessage("Tesing connection");
      setErrorMessage(null);

      if (ExternalDatabase.testConnection(false)) {

         final String connectionUrl = ExternalDatabase.getConnectionUrl();

         _isConnectionSuccessful = true;
         setMessage("Could connect to %s".formatted(connectionUrl));

      } else {

         _isConnectionSuccessful = false;

         final Exception connectionException = ExternalDatabase.getConnectionException();

         setErrorMessage(createConnectionErrorMessage(connectionException));
      }
   }

}
