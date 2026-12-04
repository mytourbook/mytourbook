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
import net.tourbook.preferences.ITourbookPreferences;
import net.tourbook.tour.TourLogManager;
import net.tourbook.tour.TourLogManager.AutoOpenEvent;

import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.layout.PixelConverter;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.ModifyListener;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

public class ExternalSqlConfigUI {

   private static final IPreferenceStore _prefStore = TourbookPlugin.getPrefStore();

   private PixelConverter                _pc;

   /*
    * UI controls
    */
   private Button _btnClearLog;
   private Button _btnTestConnection;

   private Label  _lblDatabaseName;
   private Label  _lblConnectionUrl;
   private Label  _lblConnectionUrl_Protocol;
   private Label  _lblConnectionUrl_Parameter;
   private Label  _lblDatabaseUsername;
   private Label  _lblDatabasePassword;
   private Label  _lblJdbcDriver;
   private Label  _lblJarDownloadUrl;

   private Text   _txtDatabaseName;
   private Text   _txtConnectionUrl;
   private Text   _txtConnectionUrl_Protocol;
   private Text   _txtConnectionUrl_Parameter;
   private Text   _txtDatabaseUsername;
   private Text   _txtDatabasePassword;
   private Text   _txtJdbcDriver;
   private Text   _txtJarDownloadUrl;

   private Font   _fontItalic;

   public ExternalSqlConfigUI(final Composite parent) {

      this(parent, 0);
   }

   /**
    * @param parent
    * @param hIndent
    *           Horizontal indent
    */
   public ExternalSqlConfigUI(final Composite parent, final int hIndent) {

      initUI(parent);

      createUI(parent, hIndent);

      restoreState();

      enableControls();
   }

   private void actionTestConnection() {

      saveState_ExternalDatabase();

      // force to display the log view
      TourLogManager.showLogView(AutoOpenEvent.EXCEPTION);

      ExternalDatabase.testConnection();
   }

   private void createUI(final Composite parent, final int hIndent) {

      final GridDataFactory gdGrabWidth = GridDataFactory.fillDefaults().grab(true, false);

      final GridDataFactory gdLabelConnection = GridDataFactory.fillDefaults()
            .align(SWT.BEGINNING, SWT.FILL)
            .indent(hIndent, 0);

      final GridDataFactory gdDefaultWidth = GridDataFactory.fillDefaults()
            .grab(true, false)
            .hint(_pc.convertWidthInCharsToPixels(50), SWT.DEFAULT);

      final GridDataFactory gdLabel = GridDataFactory.fillDefaults()
            .align(SWT.BEGINNING, SWT.FILL);

      final ModifyListener modifyListener = e -> onModify();

      final Composite containerExternal = new Composite(parent, SWT.NONE);
      gdGrabWidth.indent(hIndent, 0).applyTo(containerExternal);
      GridLayoutFactory.fillDefaults().numColumns(2).applyTo(containerExternal);
      {
         {
            _lblJarDownloadUrl = UI.createLabel(containerExternal, "Jar download &address");
            _lblJarDownloadUrl.setToolTipText(
                  "Url to download the jar file, e.g.\nhttps://repo1.maven.org/maven2/org/mariadb/jdbc/mariadb-java-client/3.5.11/mariadb-java-client-3.5.11.jar");
            gdLabel.applyTo(_lblJarDownloadUrl);

            _txtJarDownloadUrl = new Text(containerExternal, SWT.BORDER);
            gdDefaultWidth.applyTo(_txtJarDownloadUrl);

         }
         {
            _lblJdbcDriver = UI.createLabel(containerExternal, "JDBC &driver name");
            _lblJdbcDriver.setToolTipText("e.g. org.mariadb.jdbc.Driver");
            gdLabel.applyTo(_lblJdbcDriver);

            _txtJdbcDriver = new Text(containerExternal, SWT.BORDER);
            gdDefaultWidth.applyTo(_txtJdbcDriver);
         }
         {
            _lblConnectionUrl_Protocol = UI.createLabel(containerExternal, "&Connection url");
            _lblConnectionUrl_Protocol.setToolTipText("A database url of the form jdbc:subprotocol:subname\ne.g. jdbc:mariadb://localhost:3306/");
            gdLabel.applyTo(_lblConnectionUrl_Protocol);

            _txtConnectionUrl_Protocol = new Text(containerExternal, SWT.BORDER);
            _txtConnectionUrl_Protocol.addModifyListener(modifyListener);
            gdDefaultWidth.applyTo(_txtConnectionUrl_Protocol);
         }
         {
            _lblDatabaseName = UI.createLabel(containerExternal, "Database na&me");
            _lblDatabaseName.setToolTipText("Sql database name");
            gdLabelConnection.applyTo(_lblDatabaseName);

            _txtDatabaseName = new Text(containerExternal, SWT.BORDER);
            _txtDatabaseName.addModifyListener(modifyListener);
            gdDefaultWidth.applyTo(_txtDatabaseName);
         }
         {
            _lblConnectionUrl_Parameter = UI.createLabel(containerExternal, "&Parameters");
            _lblConnectionUrl_Parameter.setToolTipText("Additional connection parameters, e.g. ;AUTO_SERVER=TRUE");
            gdLabelConnection.applyTo(_lblConnectionUrl_Parameter);

            _txtConnectionUrl_Parameter = new Text(containerExternal, SWT.BORDER);
            _txtConnectionUrl_Parameter.addModifyListener(modifyListener);
            gdDefaultWidth.applyTo(_txtConnectionUrl_Parameter);
         }
         {
            _lblConnectionUrl = UI.createLabel(containerExternal, "Connection url");
            _lblConnectionUrl.setToolTipText("Concatenated connection url parts");
            _lblConnectionUrl.setFont(_fontItalic);
            gdLabelConnection.applyTo(_lblConnectionUrl);

            _txtConnectionUrl = new Text(containerExternal, SWT.READ_ONLY);
            _txtConnectionUrl.setFont(_fontItalic);
            gdDefaultWidth.applyTo(_txtConnectionUrl);
         }
         {
            _lblDatabaseUsername = UI.createLabel(containerExternal, "Database &username");
            gdLabel.applyTo(_lblDatabaseUsername);

            _txtDatabaseUsername = new Text(containerExternal, SWT.BORDER);
            gdDefaultWidth.applyTo(_txtDatabaseUsername);
         }
         {
            _lblDatabasePassword = UI.createLabel(containerExternal, "Database pass&word");
            gdLabel.applyTo(_lblDatabasePassword);

            _txtDatabasePassword = new Text(containerExternal, SWT.BORDER);
            gdDefaultWidth.applyTo(_txtDatabasePassword);
         }
      }

      final Composite containerActions = new Composite(parent, SWT.NONE);
      gdGrabWidth.indent(hIndent, 20).grab(true, false).applyTo(containerActions);
      GridLayoutFactory.fillDefaults().numColumns(2).applyTo(containerActions);
      {
         _btnTestConnection = new Button(containerActions, SWT.PUSH);
         _btnTestConnection.setText("&Test Connection");
         _btnTestConnection.setToolTipText("Test connection with the current configuration");
         _btnTestConnection.addSelectionListener(SelectionListener.widgetSelectedAdapter(
               selectionEvent -> actionTestConnection()));

         _btnClearLog = new Button(containerActions, SWT.PUSH);
         _btnClearLog.setText("Clear &Log");
         _btnClearLog.setToolTipText("Clear tour log view");
         _btnClearLog.addSelectionListener(SelectionListener.widgetSelectedAdapter(
               selectionEvent -> TourLogManager.clear()));
      }
   }

   private void enableControls() {

   }

   private void initUI(final Composite parent) {

      _pc = new PixelConverter(parent);

      _fontItalic = JFaceResources.getFontRegistry().getItalic(JFaceResources.DIALOG_FONT);
   }

   private void onModify() {

      final String fullUrl = _txtConnectionUrl_Protocol.getText()
            + _txtDatabaseName.getText()
            + _txtConnectionUrl_Parameter.getText();

      _txtConnectionUrl.setText(fullUrl);
   }

   private void restoreState() {

// SET_FORMATTING_OFF

      _txtConnectionUrl_Protocol    .setText(_prefStore.getString(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_CONNECTION_URL_PROTOCOL));
      _txtConnectionUrl_Parameter   .setText(_prefStore.getString(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_CONNECTION_URL_PARAMETERS));
      _txtDatabaseName              .setText(_prefStore.getString(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_DATABASE_NAME));
      _txtDatabaseUsername          .setText(_prefStore.getString(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_DATABASE_USERNAME));
      _txtDatabasePassword          .setText(_prefStore.getString(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_DATABASE_PASSWORD));
      _txtJarDownloadUrl            .setText(_prefStore.getString(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_JAR_DOWNLOAD_URL));
      _txtJdbcDriver                .setText(_prefStore.getString(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_JDBC_DRIVER));

// SET_FORMATTING_ON
   }

   private void saveState_ExternalDatabase() {

// SET_FORMATTING_OFF

      _prefStore.setValue(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_CONNECTION_URL_PROTOCOL,     _txtConnectionUrl_Protocol    .getText().trim());
      _prefStore.setValue(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_CONNECTION_URL_PARAMETERS,   _txtConnectionUrl_Parameter   .getText().trim());
      _prefStore.setValue(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_DATABASE_NAME,               _txtDatabaseName              .getText().trim());
      _prefStore.setValue(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_DATABASE_USERNAME,           _txtDatabaseUsername          .getText().trim());
      _prefStore.setValue(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_DATABASE_PASSWORD,           _txtDatabasePassword          .getText().trim());
      _prefStore.setValue(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_JAR_DOWNLOAD_URL,            _txtJarDownloadUrl            .getText().trim());
      _prefStore.setValue(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_JDBC_DRIVER,                 _txtJdbcDriver                .getText().trim());

// SET_FORMATTING_ON
   }
}
