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
package net.tourbook.preferences;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.EnumMap;
import java.util.Map;

import net.tourbook.Messages;
import net.tourbook.application.TourbookPlugin;
import net.tourbook.database.DbConnectionProfile;
import net.tourbook.database.TourDatabase;
import net.tourbook.database.dialect.ISqlDialect;
import net.tourbook.database.dialect.SqlDialectFactory;
import net.tourbook.database.dialect.SqlDialectType;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.BusyIndicator;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Spinner;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.part.PageBook;

public class PrefPageDatabase extends PreferencePage implements IWorkbenchPreferencePage {

   public static final String                             ID                           = "net.tourbook.preferences.PrefPageDatabase"; //$NON-NLS-1$

   private static final long                              MIN_RECOMMENDED_PACKET_BYTES = 64L * 1024L * 1024L;

   private static final SqlDialectType[]                  EXTERNAL_TYPES               = {
         
         SqlDialectType.MARIADB_MYSQL,
         SqlDialectType.POSTGRESQL,
         SqlDialectType.MSSQL
   };

   private static final IPreferenceStore                  _prefStore                   = TourbookPlugin.getPrefStore();
   private final Map<SqlDialectType, DbConnectionProfile> _profilesByDialect           = new EnumMap<>(SqlDialectType.class);

   private boolean                                        _isStartupMode;

   private SqlDialectType                                 _currentExternalType;
   private boolean                                        _initialIsExternal;
   private String                                         _initialConfigFingerprint;

   // Top-level Internal vs. External Mode
   private Button _radioInternalDb;
   private Button _radioExternalDb;

   // PageBook & Pages
   private PageBook  _pageBook;
   private Composite _pageInternal;
   private Composite _pageExternal;

   // Internal H2 Controls
   private Text   _txtInternalPath;
   private Button _btnBrowseInternalPath;

   // External SQL Server Controls
   private Combo   _comboServerType;
   private Text    _txtHost;
   private Spinner _spinnerPort;
   private Text    _txtDbName;
   private Label   _lblSchema;
   private Text    _txtSchema;
   private Text    _txtUser;
   private Text    _txtPassword;
   private Text    _txtJdbcOptions;
   private Text    _txtDriverJar;
   private Button  _btnBrowseDriverJar;
   private Button  _btnTestConnection;
   private Label   _lblConnectionStatus;

   // Migration Controls
   private Group  _groupMigration;
   private Label  _lblActiveDbStatus;
   private Button _btnCopyInternalToExternal;
   private Button _btnCopyExternalToInternal;

   private void applyExternalProfileToUi(final DbConnectionProfile profile) {

      final ISqlDialect dialect = SqlDialectFactory.getDialect(profile.dialectType());
      final boolean supportsSchemas = dialect.supportsSchemas();

      _lblSchema.setEnabled(supportsSchemas);
      _txtSchema.setEnabled(supportsSchemas);

      _txtHost.setText(profile.host());
      _spinnerPort.setSelection(profile.port());
      _txtDbName.setText(profile.databaseName());
      _txtSchema.setText(profile.schema());
      _txtUser.setText(profile.user());
      _txtPassword.setText(profile.password());
      _txtJdbcOptions.setText(profile.jdbcOptions());
      _txtDriverJar.setText(profile.driverJarPath());
   }

   private DbConnectionProfile buildExternalProfileFromUi(final SqlDialectType type) {

      return new DbConnectionProfile(
            type,
            _txtHost.getText().trim(),
            _spinnerPort.getSelection(),
            _txtDbName.getText().trim(),
            _txtSchema.getText().trim(),
            _txtUser.getText().trim(),
            _txtPassword.getText(),
            _txtJdbcOptions.getText().trim(),
            _txtDriverJar.getText().trim());
   }

   private DbConnectionProfile buildInternalProfileFromUi() {

      return DbConnectionProfile.forInternalH2(_txtInternalPath.getText().trim());
   }

   private String computeConfigFingerprint() {

      final SqlDialectType type = getSelectedExternalDialectType();

      return String.join("|", //$NON-NLS-1$
            _txtInternalPath.getText().trim(),
            type.name(),
            _txtHost.getText().trim(),
            String.valueOf(_spinnerPort.getSelection()),
            _txtDbName.getText().trim(),
            _txtSchema.getText().trim(),
            _txtUser.getText().trim(),
            _txtPassword.getText(),
            _txtJdbcOptions.getText().trim(),
            _txtDriverJar.getText().trim());
   }

   @Override
   protected Control createContents(final Composite parent) {

      final Composite container = new Composite(parent, SWT.NONE);
      GridDataFactory.fillDefaults().grab(true, true).applyTo(container);
      GridLayoutFactory.fillDefaults().numColumns(1).applyTo(container);
      {
         createUI_10_ModeSelectorGroup(container);
         createUI_20_PageBook(container);
         createUI_60_MigrationGroup(container);
         createUI_90_RestartHint(container);
      }

      fillUI();

      restoreFromPreferences();
      updateUI_PageBook();
      updateUI_Migration();

      enableControls();

      return container;
   }

   private void createUI_10_ModeSelectorGroup(final Composite parent) {

      final Group group = new Group(parent, SWT.NONE);
      group.setText("Active Database Mode");
      GridDataFactory.fillDefaults().grab(true, false).applyTo(group);
      GridLayoutFactory.swtDefaults().numColumns(2).applyTo(group);
      {
         _radioInternalDb = new Button(group, SWT.RADIO);
//       _radioInternalDb.setText("Internal Embedded Database (H2)");
         _radioInternalDb.setText(Messages.Pref_TourDb_Radio_Internal);
         _radioInternalDb.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> updateUI_PageBook()));

         _radioExternalDb = new Button(group, SWT.RADIO);
//       _radioExternalDb.setText("External SQL Server");
         _radioExternalDb.setText(Messages.Pref_TourDb_Radio_External);
         _radioExternalDb.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> updateUI_PageBook()));
      }
   }

   private void createUI_20_PageBook(final Composite parent) {

      _pageBook = new PageBook(parent, SWT.NONE);
      GridDataFactory.fillDefaults().grab(true, false).indent(0, 8).applyTo(_pageBook);

      _pageInternal = createUI_30_InternalDbPage(_pageBook);
      _pageExternal = createUI_40_ExternalServerPage(_pageBook);
   }

   private Composite createUI_30_InternalDbPage(final Composite parent) {

      final Group groupInternal = new Group(parent, SWT.NONE);
      groupInternal.setText("Internal Embedded Database (H2)");
      GridLayoutFactory.swtDefaults().numColumns(3).applyTo(groupInternal);

      new Label(groupInternal, SWT.NONE).setText("Database Folder:");

      _txtInternalPath = new Text(groupInternal, SWT.BORDER);
      GridDataFactory.fillDefaults().grab(true, false).applyTo(_txtInternalPath);

      _btnBrowseInternalPath = new Button(groupInternal, SWT.PUSH);
      _btnBrowseInternalPath.setText("Browse...");
      _btnBrowseInternalPath.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> onBrowseInternalPath()));

      final Label lblInfo = new Label(groupInternal, SWT.WRAP);
      lblInfo.setText("Stores all tours locally in an embedded H2 database without requiring an external server");
      GridDataFactory.fillDefaults().span(3, 1).grab(true, false).indent(0, 6).applyTo(lblInfo);

      return groupInternal;
   }

   private Composite createUI_40_ExternalServerPage(final Composite parent) {

      final Group groupExternal = new Group(parent, SWT.NONE);
      groupExternal.setText("External SQL Server Connection");
      GridLayoutFactory.swtDefaults().numColumns(4).applyTo(groupExternal);

      // Server Type
      new Label(groupExternal, SWT.NONE).setText("Server Type:");
      _comboServerType = new Combo(groupExternal, SWT.READ_ONLY | SWT.DROP_DOWN);
      _comboServerType.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> onExternalServerTypeChanged()));
      GridDataFactory.fillDefaults().span(3, 1).grab(true, false).applyTo(_comboServerType);

      // Host + Port
      new Label(groupExternal, SWT.NONE).setText("Host:");
      _txtHost = new Text(groupExternal, SWT.BORDER);
      GridDataFactory.fillDefaults().grab(true, false).applyTo(_txtHost);

      new Label(groupExternal, SWT.NONE).setText("Port:");
      _spinnerPort = new Spinner(groupExternal, SWT.BORDER);
      _spinnerPort.setMinimum(1);
      _spinnerPort.setMaximum(65535);

      // Database Name
      new Label(groupExternal, SWT.NONE).setText("Database Name:");
      _txtDbName = new Text(groupExternal, SWT.BORDER);
      GridDataFactory.fillDefaults().span(3, 1).grab(true, false).applyTo(_txtDbName);

      // Schema
      _lblSchema = new Label(groupExternal, SWT.NONE);
      _lblSchema.setText("Schema:");
      _txtSchema = new Text(groupExternal, SWT.BORDER);
      GridDataFactory.fillDefaults().span(3, 1).grab(true, false).applyTo(_txtSchema);

      // Username + Password
      new Label(groupExternal, SWT.NONE).setText("Username:");
      _txtUser = new Text(groupExternal, SWT.BORDER);
      GridDataFactory.fillDefaults().grab(true, false).applyTo(_txtUser);

      new Label(groupExternal, SWT.NONE).setText("Password:");
      _txtPassword = new Text(groupExternal, SWT.BORDER | SWT.PASSWORD);
      GridDataFactory.fillDefaults().grab(true, false).applyTo(_txtPassword);

      // JDBC Options
      new Label(groupExternal, SWT.NONE).setText("JDBC Options:");
      _txtJdbcOptions = new Text(groupExternal, SWT.BORDER);
      GridDataFactory.fillDefaults().span(3, 1).grab(true, false).applyTo(_txtJdbcOptions);

      // JDBC Driver JAR (optional external JAR override)
      new Label(groupExternal, SWT.NONE).setText("JDBC Driver JAR:");
      _txtDriverJar = new Text(groupExternal, SWT.BORDER);
      _txtDriverJar.setMessage("Optional (uses bundled driver if empty)");
      GridDataFactory.fillDefaults().span(2, 1).grab(true, false).applyTo(_txtDriverJar);

      _btnBrowseDriverJar = new Button(groupExternal, SWT.PUSH);
      _btnBrowseDriverJar.setText("Browse...");
      _btnBrowseDriverJar.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> onBrowseDriverJar()));

      // Test Connection + Status
      _btnTestConnection = new Button(groupExternal, SWT.PUSH);
      _btnTestConnection.setText("Test Connection");
      _btnTestConnection.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> onTestConnection()));

      _lblConnectionStatus = new Label(groupExternal, SWT.WRAP);
      GridDataFactory.fillDefaults()
            .span(3, 1)
            .grab(true, false)
            .align(SWT.FILL, SWT.CENTER)
            .applyTo(_lblConnectionStatus);

      return groupExternal;
   }

   private void createUI_60_MigrationGroup(final Composite parent) {

      _groupMigration = new Group(parent, SWT.NONE);
      _groupMigration.setText("Database Migration");
      GridDataFactory.fillDefaults().grab(true, false).indent(0, 8).applyTo(_groupMigration);
      GridLayoutFactory.swtDefaults().numColumns(1).applyTo(_groupMigration);

      _lblActiveDbStatus = new Label(_groupMigration, SWT.WRAP);
      GridDataFactory.fillDefaults().grab(true, false).applyTo(_lblActiveDbStatus);

      _btnCopyInternalToExternal = new Button(_groupMigration, SWT.PUSH);
      _btnCopyInternalToExternal.setText("Copy Internal (H2)  -->  External SQL Server...");
      GridDataFactory.fillDefaults().indent(0, 4).applyTo(_btnCopyInternalToExternal);
      _btnCopyInternalToExternal.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> onCopyInternalToExternal()));

      _btnCopyExternalToInternal = new Button(_groupMigration, SWT.PUSH);
      _btnCopyExternalToInternal.setText("Copy External SQL Server  -->  Internal (H2)...");
      _btnCopyExternalToInternal.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> onCopyExternalToInternal()));
   }

   private void createUI_90_RestartHint(final Composite parent) {

      final Label lblHint = new Label(parent, SWT.WRAP);
      lblHint.setText("Note: Switching databases or changing server settings requires restarting MyTourbook");
      lblHint.setVisible(!_isStartupMode);
      GridDataFactory.fillDefaults().grab(true, false).indent(0, 8).applyTo(lblHint);
   }

   private void enableControls() {

      // this is always in the workbench sub folder
      _txtInternalPath.setEnabled(false);
      _btnBrowseInternalPath.setEnabled(false);
   }

   private void fillUI() {

      for (final SqlDialectType type : EXTERNAL_TYPES) {
         _comboServerType.add(type.getDisplayName());
      }
   }

   private SqlDialectType getSelectedExternalDialectType() {
      final int idx = _comboServerType.getSelectionIndex();
      return (idx >= 0 && idx < EXTERNAL_TYPES.length) ? EXTERNAL_TYPES[idx] : EXTERNAL_TYPES[0];
   }

   @Override
   public void init(final IWorkbench workbench) {
      setDescription("Select and configure the internal embedded database or an external SQL server");
   }

   private void onBrowseDriverJar() {

      final FileDialog dialog = new FileDialog(getShell(), SWT.OPEN);
      dialog.setText("Select JDBC Driver JAR (" + getSelectedExternalDialectType().getDisplayName() + ")");
      dialog.setFilterExtensions(new String[] { "*.jar", "*.*" }); //$NON-NLS-1$ //$NON-NLS-2$
      dialog.setFilterNames(new String[] { "JDBC Driver JAR (*.jar)", "All Files (*.*)" });

      final String currentJar = _txtDriverJar.getText().trim();
      if (!currentJar.isEmpty()) {
         final Path jarPath = Path.of(currentJar);
         if (Files.isDirectory(jarPath)) {
            dialog.setFilterPath(jarPath.toString());
         } else if (jarPath.getParent() != null) {
            dialog.setFilterPath(jarPath.getParent().toString());
            dialog.setFileName(jarPath.getFileName().toString());
         }
      }

      final String selectedJar = dialog.open();
      if (selectedJar != null) {
         _txtDriverJar.setText(selectedJar);
      }
   }

   private void onBrowseInternalPath() {

      final DirectoryDialog dialog = new DirectoryDialog(getShell());
      dialog.setText("Select Internal H2 Database Folder");
      dialog.setFilterPath(_txtInternalPath.getText().trim());

      final String selectedPath = dialog.open();
      if (selectedPath != null) {
         _txtInternalPath.setText(selectedPath);
      }
   }

   private void onCopyExternalToInternal() {

      final DbConnectionProfile sourceExternal = buildExternalProfileFromUi(getSelectedExternalDialectType());
      final DbConnectionProfile targetH2 = buildInternalProfileFromUi();

      final boolean confirmed = MessageDialog.openQuestion(
            getShell(),
            "Copy External Server to Internal Database",
            "Copy all tours and lookup tables from:  " + sourceExternal.getSummary() + "\nto:  " + targetH2.getSummary()
                  + "\n\nExisting data in the internal H2 database will be overwritten. Continue?");

      if (confirmed) {
//         TourDatabase.copyDatabase(sourceExternal, targetH2, getShell());
      }
   }

   private void onCopyInternalToExternal() {

      final DbConnectionProfile sourceH2 = buildInternalProfileFromUi();
      final DbConnectionProfile targetExternal = buildExternalProfileFromUi(getSelectedExternalDialectType());

      final boolean confirmed = MessageDialog.openQuestion(
            getShell(),
            "Copy Internal Database to External Server",
            "Copy all tours and lookup tables from:  " + sourceH2.getSummary() + "\nto:  " + targetExternal.getSummary()
                  + "\n\nExisting data in the external database will be overwritten. Continue?");

      if (confirmed) {
//         TourDatabase.copyDatabase(sourceH2, targetExternal, getShell());
      }
   }

   private void onExternalServerTypeChanged() {

      // Stash current UI values into the previous dialect's profile before switching
      if (_currentExternalType != null) {
         _profilesByDialect.put(_currentExternalType, buildExternalProfileFromUi(_currentExternalType));
      }

      _currentExternalType = getSelectedExternalDialectType();
      applyExternalProfileToUi(_profilesByDialect.get(_currentExternalType));
      _lblConnectionStatus.setText(""); //$NON-NLS-1$
      updateUI_Migration();
   }

   private void onTestConnection() {

      final DbConnectionProfile profile = buildExternalProfileFromUi(getSelectedExternalDialectType());
      final ISqlDialect dialect = SqlDialectFactory.getDialect(profile.dialectType());

      BusyIndicator.showWhile(getShell().getDisplay(), () -> {

         try {
            DriverManager.setLoginTimeout(5);

            try (Connection conn = profile.openJdbcConnection(dialect);
                  Statement stmt = conn.createStatement()) {

               stmt.execute(dialect.pingQuery());

               final DatabaseMetaData meta = conn.getMetaData();
               final StringBuilder status = new StringBuilder();
               status.append("Connected: ")
                     .append(meta.getDatabaseProductName())
                     .append(" ")
                     .append(meta.getDatabaseProductVersion());

               if (profile.dialectType() == SqlDialectType.MARIADB_MYSQL) {
                  try (ResultSet rs = stmt.executeQuery("SELECT @@max_allowed_packet")) { //$NON-NLS-1$
                     if (rs.next()) {
                        final long maxPacket = rs.getLong(1);
                        if (maxPacket > 0 && maxPacket < MIN_RECOMMENDED_PACKET_BYTES) {
                           status.append(" (Warning: max_allowed_packet is ")
                                 .append(maxPacket / (1024L * 1024L))
                                 .append(" MB; >= 64 MB recommended)");
                        }
                     }
                  }
               }

               _lblConnectionStatus.setText(status.toString());
            }
         } catch (final Exception ex) {
            _lblConnectionStatus.setText("Connection failed: " + ex.getMessage());
         }
      });
   }

   @Override
   protected void performDefaults() {

      _radioInternalDb.setSelection(true);
      _radioExternalDb.setSelection(false);
      _txtInternalPath.setText(TourDatabase.getInternalDatabasePath());

      for (final SqlDialectType type : EXTERNAL_TYPES) {
         final ISqlDialect dialect = SqlDialectFactory.getDialect(type);
         _profilesByDialect.put(type,
               new DbConnectionProfile(
                     type,
                     "localhost", //$NON-NLS-1$
                     dialect.defaultPort(),
                     "mytourbook", //$NON-NLS-1$
                     dialect.defaultSchema(),
                     "", //$NON-NLS-1$
                     "", //$NON-NLS-1$
                     dialect.defaultJdbcOptions(),
                     "")); //$NON-NLS-1$
      }

      _comboServerType.select(0);
      _currentExternalType = EXTERNAL_TYPES[0];
      applyExternalProfileToUi(_profilesByDialect.get(_currentExternalType));
      _lblConnectionStatus.setText(""); //$NON-NLS-1$

      updateUI_PageBook();
      updateUI_Migration();

      super.performDefaults();
   }

   @Override
   public boolean performOk() {

      final boolean isExternal = _radioExternalDb.getSelection();
      final SqlDialectType selectedExtType = getSelectedExternalDialectType();

      // Capture latest UI edits for the currently visible external dialect
      _profilesByDialect.put(selectedExtType, buildExternalProfileFromUi(selectedExtType));

      _prefStore.setValue(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL, isExternal);
      _prefStore.setValue(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_TYPE, selectedExtType.name());

      for (final DbConnectionProfile profile : _profilesByDialect.values()) {
         profile.saveToPreferences();
      }

      if (!_isStartupMode) {

         final boolean configChanged = isExternal != _initialIsExternal
               || !computeConfigFingerprint().equals(_initialConfigFingerprint);

         if (configChanged && MessageDialog.openQuestion(
               getShell(),
               "Restart Required",
               "The database configuration has changed and requires restarting MyTourbook. Restart now?")) {
            PlatformUI.getWorkbench().restart();
         }
      }

      return super.performOk();
   }

   private void restoreFromPreferences() {

      final boolean isExternal = _prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL);
      _radioInternalDb.setSelection(!isExternal);
      _radioExternalDb.setSelection(isExternal);

      _txtInternalPath.setText(TourDatabase.getInternalDatabasePath());

      for (final SqlDialectType type : EXTERNAL_TYPES) {
         _profilesByDialect.put(type, DbConnectionProfile.loadForDialect(type));
      }

      final String savedType = _prefStore.getString(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_TYPE);
      int typeIndex = 0;
      for (int i = 0; i < EXTERNAL_TYPES.length; i++) {
         if (EXTERNAL_TYPES[i].name().equals(savedType)) {
            typeIndex = i;
            break;
         }
      }

      _comboServerType.select(typeIndex);
      _currentExternalType = EXTERNAL_TYPES[typeIndex];
      applyExternalProfileToUi(_profilesByDialect.get(_currentExternalType));

      _initialIsExternal = isExternal;
      _initialConfigFingerprint = computeConfigFingerprint();
   }

   public void setStartupMode(final boolean isStartupMode) {

      _isStartupMode = isStartupMode;
   }

   private void updateUI_Migration() {

      if (_isStartupMode) {
         _lblActiveDbStatus.setText("Currently Running: None (Startup Mode)");
         _btnCopyInternalToExternal.setEnabled(false);
         _btnCopyExternalToInternal.setEnabled(false);
         return;
      }

      final boolean activeIsExternal = TourDatabase.isExternalDatabase();
      _lblActiveDbStatus.setText("Currently Running: "
            + (activeIsExternal ? "External SQL Server" : "Internal Embedded Database (H2)"));

      _btnCopyInternalToExternal.setEnabled(true);
      _btnCopyExternalToInternal.setEnabled(true);
   }

   private void updateUI_PageBook() {
      _pageBook.showPage(_radioExternalDb.getSelection() ? _pageExternal : _pageInternal);
   }
}
