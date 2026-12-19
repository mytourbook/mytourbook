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
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.EnumMap;
import java.util.Map;

import net.tourbook.Messages;
import net.tourbook.application.TourbookPlugin;
import net.tourbook.common.UI;
import net.tourbook.common.util.Util;
import net.tourbook.database.DbConnectionProfile;
import net.tourbook.database.TourDatabase;
import net.tourbook.database.dialect.ISqlDialect;
import net.tourbook.database.dialect.SqlDialectFactory;
import net.tourbook.database.dialect.SqlDialectType;
import net.tourbook.tour.TourManager;

import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.BusyIndicator;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.events.ControlListener;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Spinner;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.forms.events.ExpansionAdapter;
import org.eclipse.ui.forms.events.ExpansionEvent;
import org.eclipse.ui.forms.widgets.ExpandableComposite;

public class PrefPageDatabase extends PreferencePage implements IWorkbenchPreferencePage {

   public static final String                             ID                                 = "net.tourbook.preferences.PrefPageDatabase"; //$NON-NLS-1$

   private static final String                            STATE_IS_EXTERNAL_SECTION_EXPANDED = "STATE_IS_EXTERNAL_SECTION_EXPANDED";

   private static final IPreferenceStore                  _prefStore                         = TourbookPlugin.getPrefStore();
   private static final IDialogSettings                   _state                             = TourbookPlugin.getState(ID);

   private static final long                              MIN_RECOMMENDED_PACKET_BYTES       = 64L * 1024L * 1024L;

   private static final SqlDialectType[]                  ALL_EXTERNAL_SQL_DIALECTS          = {

         SqlDialectType.MARIADB_MYSQL,
         SqlDialectType.POSTGRESQL,
         SqlDialectType.MSSQL
   };

   private final Map<SqlDialectType, DbConnectionProfile> _allProfilesByDialect              = new EnumMap<>(SqlDialectType.class);

   private boolean                                        _isStartupMode;

   private SqlDialectType                                 _currentExternalSqlDialect;

   private boolean                                        _initialIsExternal;
   private SqlDialectType                                 _initialExternalSqlDialect;
   private Map<SqlDialectType, DbConnectionProfile>       _initialProfilesByDialect;

//   private PixelConverter                                 _pc;

   /*
    * UI controls
    */
   private Composite           _pageContainer;
   private ScrolledComposite   _scrolledContainer;
   private ExpandableComposite _expandableExternal;

   private Button              _btnBrowseDriverJar;
   private Button              _btnTestConnection;
   private Button              _btnCopyInternalToExternal;
   private Button              _btnCopyExternalToInternal;

   private Button              _chkShowWorkbenchStatus;
   private Button              _radioInternalDb;
   private Button              _radioExternalDb;

   private Label               _lblActiveDbStatus;
   private Label               _lblConnectionStatus;
   private Label               _lblSchema;

   private Text                _txtDbName;
   private Text                _txtDriverJar;
   private Text                _txtHost;
   private Text                _txtInternalPath;
   private Text                _txtJdbcOptions;
   private Text                _txtPassword;
   private Text                _txtSchema;
   private Text                _txtUser;

   private Spinner             _spinnerPort;

   private Combo               _comboServerType;

   private DbConnectionProfile buildExternalProfileFromUI(final SqlDialectType sqlDialectType) {

// SET_FORMATTING_OFF

      return new DbConnectionProfile(

            sqlDialectType,
            _txtHost          .getText().trim(),
            _spinnerPort      .getSelection(),
            _txtDbName        .getText().trim(),
            _txtSchema        .getText().trim(),
            _txtUser          .getText().trim(),
            _txtPassword      .getText(),
            _txtJdbcOptions   .getText().trim(),
            _txtDriverJar     .getText().trim());

// SET_FORMATTING_ON
   }

   @Override
   protected Control createContents(final Composite parent) {

      if (!_isStartupMode && TourManager.isTourModified()) {
         return createUI_99_UnsavedTourWarning(parent);
      }

      initUI(parent);

      UI.createLabel(parent, "Use the internal embedded database or configure an external SQL server");

      _scrolledContainer = new ScrolledComposite(parent, SWT.V_SCROLL);
      _scrolledContainer.setExpandHorizontal(true);
      _scrolledContainer.setExpandVertical(true);
      GridDataFactory.fillDefaults().grab(true, true).applyTo(_scrolledContainer);

      // Ensure mouse-wheel scrolling works even when hovering over child groups/labels
      _scrolledContainer.addListener(SWT.Activate, event -> _scrolledContainer.setFocus());
      _scrolledContainer.addControlListener(ControlListener.controlResizedAdapter(e -> onResizeLayout()));

      _pageContainer = new Composite(_scrolledContainer, SWT.NONE);
      GridLayoutFactory.fillDefaults().numColumns(1).applyTo(_pageContainer);
      {
         createUI_10_ModeSelectorGroup(_pageContainer);
         createUI_20_InternalDb(_pageContainer);
         createUI_30_ExternalSection(_pageContainer);
      }

      _scrolledContainer.setContent(_pageContainer);

      fillUI();

      restoreState();
      updateUI_Migration();

      enableControls();
      onResizeLayout();

      return _scrolledContainer;
   }

   private void createUI_10_ModeSelectorGroup(final Composite parent) {

      final Group group = new Group(parent, SWT.NONE);
      group.setText("Active Database Mode");
      GridDataFactory.fillDefaults().grab(true, false).applyTo(group);
      GridLayoutFactory.swtDefaults().numColumns(2).applyTo(group);
      {
         _radioInternalDb = new Button(group, SWT.RADIO);
         _radioInternalDb.setText(Messages.Pref_TourDb_Radio_Internal);
//       _radioInternalDb.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> updateUI_PageBook()));

         _radioExternalDb = new Button(group, SWT.RADIO);
         _radioExternalDb.setText(Messages.Pref_TourDb_Radio_External);
         _radioExternalDb.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> updateUI_ExternalSection(true)));
      }
   }

   private void createUI_20_InternalDb(final Composite parent) {

      final Group group = new Group(parent, SWT.NONE);
      group.setText("Internal Embedded Database (H2)");
      GridDataFactory.fillDefaults().grab(true, false).applyTo(group);
      GridLayoutFactory.swtDefaults().numColumns(2).applyTo(group);
      {
         UI.createLabel(group, "Database Folder");

         _txtInternalPath = new Text(group, SWT.BORDER);
         GridDataFactory.fillDefaults()
               .grab(true, false)
               .applyTo(_txtInternalPath);

         // this location is always in the workbench sub folder
         _txtInternalPath.setEnabled(false);

         final Label lblInfo = new Label(group, SWT.WRAP);
         lblInfo.setText("Stores all tours locally in an embedded H2 database");
         GridDataFactory.fillDefaults()
               .span(2, 1)
               .grab(true, false)
               .indent(0, 6)
               .applyTo(lblInfo);
      }
   }

   private void createUI_30_ExternalSection(final Composite parent) {

      _expandableExternal = new ExpandableComposite(parent,
            SWT.NONE,

//            ExpandableComposite.COMPACT
            ExpandableComposite.FOCUS_TITLE
                  | ExpandableComposite.TWISTIE
//            | ExpandableComposite.CLIENT_INDENT

      );

      _expandableExternal.setText("External SQL Server Configuration");

      _expandableExternal.addExpansionListener(new ExpansionAdapter() {
         @Override
         public void expansionStateChanged(final ExpansionEvent e) {
            onResizeLayout();
         }
      });

//      _expandableExternal.setBackground(UI.SYS_COLOR_GREEN);

      GridDataFactory.fillDefaults()
            .grab(true, false)
            .applyTo(_expandableExternal);

      final Composite container = new Composite(_expandableExternal, SWT.NONE);
      GridDataFactory.fillDefaults().grab(true, false).applyTo(container);
      GridLayoutFactory.fillDefaults().numColumns(1).applyTo(container);
//      container.setBackground(UI.SYS_COLOR_YELLOW);
      {
         createUI_40_ExternalServer(container);
         createUI_50_SqlServerStatus(container);
         createUI_60_Migration(container);
         createUI_90_RestartHint(container);
      }

      _expandableExternal.setClient(container);
   }

   private void createUI_40_ExternalServer(final Composite parent) {

      final GridDataFactory gd = GridDataFactory.fillDefaults().grab(true, false);
      final GridDataFactory gd3 = GridDataFactory.fillDefaults().span(3, 1).grab(true, false);

      final Group group = new Group(parent, SWT.NONE);
      group.setText("External SQL Server Connection");
      gd.applyTo(group);
      GridLayoutFactory.swtDefaults().numColumns(4).applyTo(group);
//      group.setBackground(UI.SYS_COLOR_GREEN);
      {
         {
            // Server Type
            UI.createLabel(group, "Server T&ype");

            _comboServerType = new Combo(group, SWT.READ_ONLY | SWT.DROP_DOWN);
            _comboServerType.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> onSelectExternalServerType()));
            gd3.applyTo(_comboServerType);
         }
         {
            // Host
            UI.createLabel(group, "&Host");

            _txtHost = new Text(group, SWT.BORDER);
            gd3.applyTo(_txtHost);
         }
         {
            // Port
            UI.createLabel(group, "Po&rt");
            _spinnerPort = new Spinner(group, SWT.BORDER);
            _spinnerPort.setMinimum(1);
            _spinnerPort.setMaximum(65535);

            UI.createSpacer_Horizontal(group, 2);
         }
         {
            // Database Name
            UI.createLabel(group, "Database &Name");
            _txtDbName = new Text(group, SWT.BORDER);
            gd3.applyTo(_txtDbName);
         }
         {
            // Schema
            _lblSchema = new Label(group, SWT.NONE);
            _lblSchema.setText("Sche&ma");
            _txtSchema = new Text(group, SWT.BORDER);
            gd3.applyTo(_txtSchema);
         }
         {
            // Username + Password
            UI.createLabel(group, "&Username");
            _txtUser = new Text(group, SWT.BORDER);
            gd3.applyTo(_txtUser);

            UI.createLabel(group, "Pass&word");
            _txtPassword = new Text(group, SWT.BORDER | SWT.PASSWORD);
            gd3.applyTo(_txtPassword);
         }
         {
            // JDBC Options
            UI.createLabel(group, "JDBC &Options");
            _txtJdbcOptions = new Text(group, SWT.BORDER);
            gd3.applyTo(_txtJdbcOptions);
         }
         {
            // JDBC Driver JAR (optional external JAR override)
            UI.createLabel(group, "JDBC Dri&ver JAR");
            final Composite container = new Composite(group, SWT.NONE);
            gd3.applyTo(container);
            GridLayoutFactory.fillDefaults().numColumns(2).applyTo(container);
            {
               _txtDriverJar = new Text(container, SWT.BORDER);
               gd.applyTo(_txtDriverJar);

               _btnBrowseDriverJar = new Button(container, SWT.PUSH);
               _btnBrowseDriverJar.setText("Browse...");
               _btnBrowseDriverJar.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> onBrowseDriverJar()));
            }
         }
         {
            // Test Connection + Status
            _btnTestConnection = new Button(group, SWT.PUSH);
            _btnTestConnection.setText("&Test Connection");
            _btnTestConnection.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> onTestConnection()));
            GridDataFactory.fillDefaults()
                  .align(SWT.BEGINNING, SWT.BEGINNING)
                  .applyTo(_btnTestConnection);

            _lblConnectionStatus = new Label(group, SWT.WRAP);
            GridDataFactory.fillDefaults()
                  .span(3, 1)
                  .grab(true, false)
                  .align(SWT.BEGINNING, SWT.CENTER)
                  .applyTo(_lblConnectionStatus);
         }
      }
   }

   private void createUI_50_SqlServerStatus(final Composite parent) {

      _chkShowWorkbenchStatus = new Button(parent, SWT.CHECK);
      _chkShowWorkbenchStatus.setText("Show external SQL server status in the a&pp toolbar");
      GridDataFactory.fillDefaults().span(4, 1).applyTo(_chkShowWorkbenchStatus);
   }

   private void createUI_60_Migration(final Composite parent) {

      final Group group = new Group(parent, SWT.NONE);
      group.setText("Database Migration");
      GridDataFactory.fillDefaults().grab(true, false).indent(0, 10).applyTo(group);
      GridLayoutFactory.swtDefaults().numColumns(1).applyTo(group);
      {
         _lblActiveDbStatus = new Label(group, SWT.WRAP);
         GridDataFactory.fillDefaults().grab(true, false).applyTo(_lblActiveDbStatus);

         _btnCopyInternalToExternal = new Button(group, SWT.PUSH);
         _btnCopyInternalToExternal.setText("Copy Internal (H2)  -->  External SQL Server...");
         _btnCopyInternalToExternal.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> onCopyInternalToExternal()));
         GridDataFactory.fillDefaults().indent(0, 4).applyTo(_btnCopyInternalToExternal);

         _btnCopyExternalToInternal = new Button(group, SWT.PUSH);
         _btnCopyExternalToInternal.setText("Copy External SQL Server  -->  Internal (H2)...");
         _btnCopyExternalToInternal.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> onCopyExternalToInternal()));
         GridDataFactory.fillDefaults()
//               .align(SWT.BEGINNING, SWT.FILL)
               .applyTo(_btnCopyExternalToInternal);
      }
   }

   private void createUI_90_RestartHint(final Composite parent) {

      final Label lblHint = new Label(parent, SWT.WRAP);
      lblHint.setText("Note: Switching databases or changing server settings requires restarting MyTourbook");
      lblHint.setVisible(!_isStartupMode);
      GridDataFactory.fillDefaults()
            .align(SWT.BEGINNING, SWT.FILL)
            .applyTo(lblHint);
   }

   private Control createUI_99_UnsavedTourWarning(final Composite parent) {

      final Composite container = new Composite(parent, SWT.NONE);
      GridDataFactory.fillDefaults().grab(true, true).applyTo(container);
      GridLayoutFactory.fillDefaults().numColumns(1).applyTo(container);
      {
         final Label lblWarning = new Label(container, SWT.WRAP);
         lblWarning.setText(
               "A tour is currently modified in the Tour Editor or Tour Chart.\n\nSave or discard your changes before opening the Database preferences.");
         GridDataFactory.fillDefaults().grab(true, false).applyTo(lblWarning);
      }

      // Hide Apply / Restore Defaults buttons so performOk() isn't triggered
      noDefaultAndApplyButton();

      return container;
   }

   @Override
   public void dispose() {

      // keep expandable state
      if (_expandableExternal != null && !_expandableExternal.isDisposed()) {

         _state.put(STATE_IS_EXTERNAL_SECTION_EXPANDED, _expandableExternal.isExpanded());
      }

      super.dispose();
   }

   private void enableControls() {

   }

   private void enableControls(final DbConnectionProfile profile) {

      final ISqlDialect dialect = SqlDialectFactory.getDialect(profile.dialectType());
      final boolean isSupportsSchemas = dialect.supportsSchemas();

      _lblSchema.setEnabled(isSupportsSchemas);
      _txtSchema.setEnabled(isSupportsSchemas);
   }

   private void fillUI() {

      for (final SqlDialectType sqlDialect : ALL_EXTERNAL_SQL_DIALECTS) {
         _comboServerType.add(sqlDialect.getDisplayName());
      }
   }

   private SqlDialectType getSelectedExternalDialectType() {

      final int typeIndex = _comboServerType.getSelectionIndex();

      final SqlDialectType selectedSqlDialect = (typeIndex >= 0 && typeIndex < ALL_EXTERNAL_SQL_DIALECTS.length)
            ? ALL_EXTERNAL_SQL_DIALECTS[typeIndex]
            : ALL_EXTERNAL_SQL_DIALECTS[0];

      return selectedSqlDialect;
   }

   @Override
   public void init(final IWorkbench workbench) {}

   private void initUI(final Composite parent) {

//      _pc = new PixelConverter(parent);
//
   }

   private void onBrowseDriverJar() {

      final FileDialog dialog = new FileDialog(getShell(), SWT.OPEN);
      dialog.setText("Select JDBC Driver JAR (" + getSelectedExternalDialectType().getDisplayName() + ")");
      dialog.setFilterExtensions(new String[] { "*.jar", "*.*" }); //$NON-NLS-1$ //$NON-NLS-2$
      dialog.setFilterNames(new String[] { "JDBC Driver JAR (*.jar)", "All Files (*.*)" });

      final String currentJar = _txtDriverJar.getText().trim();

      if (!currentJar.isEmpty()) {

         try {

            final Path jarPath = Path.of(currentJar);

            if (Files.isDirectory(jarPath)) {

               dialog.setFilterPath(jarPath.toString());

            } else if (jarPath.getParent() != null) {

               dialog.setFilterPath(jarPath.getParent().toString());
               dialog.setFileName(jarPath.getFileName().toString());
            }

         } catch (final InvalidPathException ignored) {

            // Fall back to the default dialog directory if the typed path has invalid syntax
         }
      }

      final String selectedJar = dialog.open();
      if (selectedJar != null) {
         _txtDriverJar.setText(selectedJar);
      }
   }

   private void onCopyExternalToInternal() {

      final DbConnectionProfile sourceExternal = buildExternalProfileFromUI(getSelectedExternalDialectType());
      final ISqlDialect dialect = SqlDialectFactory.getDialect(sourceExternal.dialectType());

      final String validationError = validateExternalProfile(sourceExternal, dialect);
      if (validationError != null) {
         setConnectionStatus(validationError);
         MessageDialog.openError(getShell(), "Invalid Server Configuration", validationError);
         return;
      }

      final DbConnectionProfile targetH2 = DbConnectionProfile.forInternalH2();

      final boolean isConfirmed = MessageDialog.openQuestion(getShell(),
            "Copy External Server to Internal Database",
            "Copy all tours and lookup tables from:  " + sourceExternal.getSummary() + "\nto:  " + targetH2.getSummary()
                  + "\n\nExisting data in the internal H2 database will be overwritten. Continue?");

      if (isConfirmed) {
//         TourDatabase.copyDatabase(sourceExternal, targetH2, getShell());
      }
   }

   private void onCopyInternalToExternal() {

      final DbConnectionProfile targetExternal = buildExternalProfileFromUI(getSelectedExternalDialectType());
      final ISqlDialect dialect = SqlDialectFactory.getDialect(targetExternal.dialectType());

      final String validationError = validateExternalProfile(targetExternal, dialect);
      if (validationError != null) {
         setConnectionStatus(validationError);
         MessageDialog.openError(getShell(), "Invalid Server Configuration", validationError);
         return;
      }

      final DbConnectionProfile sourceH2 = DbConnectionProfile.forInternalH2();

      final boolean isConfirmed = MessageDialog.openQuestion(getShell(),
            "Copy Internal Database to External Server",
            "Copy all tours and lookup tables from:  " + sourceH2.getSummary() + "\nto:  " + targetExternal.getSummary()
                  + "\n\nExisting data in the external database will be overwritten. Continue?");

      if (isConfirmed) {
//         TourDatabase.copyDatabase(sourceH2, targetExternal, getShell());
      }
   }

   private void onResizeLayout() {

      if (_scrolledContainer == null || _scrolledContainer.isDisposed()) {
         return;
      }

      _pageContainer.layout(true, true);

      final int clientWidth = _scrolledContainer.getClientArea().width;
      final Point contentSize = _pageContainer.computeSize(
            clientWidth > 0 ? clientWidth : SWT.DEFAULT,
            SWT.DEFAULT);

      _scrolledContainer.setMinSize(0, contentSize.y);
   }

   private void onSelectExternalServerType() {

      // Stash current UI values into the previous dialect's profile before switching
      if (_currentExternalSqlDialect != null) {
         _allProfilesByDialect.put(_currentExternalSqlDialect, buildExternalProfileFromUI(_currentExternalSqlDialect));
      }

      _currentExternalSqlDialect = getSelectedExternalDialectType();
      updateUI_FromModel(_allProfilesByDialect.get(_currentExternalSqlDialect));
      setConnectionStatus(UI.EMPTY_STRING);
      updateUI_Migration();
   }

   private void onTestConnection() {

      final DbConnectionProfile profile = buildExternalProfileFromUI(getSelectedExternalDialectType());
      final ISqlDialect dialect = SqlDialectFactory.getDialect(profile.dialectType());

      final String validationError = validateExternalProfile(profile, dialect);
      if (validationError != null) {
         setConnectionStatus(validationError);
         return;
      }

      BusyIndicator.showWhile(getShell().getDisplay(), () -> {

         try {

            try (Connection conn = profile.openJdbcConnection(dialect, 5);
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
               setConnectionStatus(status.toString());
            }

         } catch (final Exception ex) {

            setConnectionStatus("Connection failed: " + ex.getMessage());
         }
      });
   }

   @Override
   protected void performDefaults() {

      if (!_isStartupMode && TourManager.isTourModified()) {
         return;
      }

      _radioInternalDb.setSelection(true);
      _radioExternalDb.setSelection(false);

      _txtInternalPath.setText(TourDatabase.getInternalDatabasePath());

      _chkShowWorkbenchStatus.setSelection(_prefStore.getDefaultBoolean(ITourbookPreferences.TOUR_DATABASE_IS_SHOW_EXTERNAL_DB_STATUS));

      for (final SqlDialectType dialectType : ALL_EXTERNAL_SQL_DIALECTS) {

         final ISqlDialect dialect = SqlDialectFactory.getDialect(dialectType);

         _allProfilesByDialect.put(dialectType,

               new DbConnectionProfile(
                     dialectType,
                     "localhost", //$NON-NLS-1$
                     dialect.defaultPort(),
                     "mytourbook", //$NON-NLS-1$
                     dialect.defaultSchema(),
                     UI.EMPTY_STRING,
                     UI.EMPTY_STRING,
                     dialect.defaultJdbcOptions(),
                     UI.EMPTY_STRING));
      }

      _comboServerType.select(0);
      _currentExternalSqlDialect = ALL_EXTERNAL_SQL_DIALECTS[0];
      updateUI_FromModel(_allProfilesByDialect.get(_currentExternalSqlDialect));
      setConnectionStatus(UI.EMPTY_STRING);

      updateUI_ExternalSection(false);
      updateUI_Migration();

      super.performDefaults();
   }

   @Override
   public boolean performOk() {

      if (!_isStartupMode && TourManager.isTourModified()) {
         return true;
      }

      final boolean isExternal = saveState();

      if (!_isStartupMode) {

         final boolean configChanged = isExternal != _initialIsExternal
               || getSelectedExternalDialectType() != _initialExternalSqlDialect
               || !_allProfilesByDialect.equals(_initialProfilesByDialect);

         if (configChanged && MessageDialog.openQuestion(getShell(),
               "Restart Required",
               "The database configuration has changed and requires restarting MyTourbook. Restart now?")) {

            // run async to fix exception
            Display.getDefault().asyncExec(() -> {
               PlatformUI.getWorkbench().restart();
            });

         }
      }

      return super.performOk();
   }

   private void restoreState() {

      final boolean isExternalDB = _prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL);
      final boolean isSavedExpanded = Util.getStateBoolean(_state, STATE_IS_EXTERNAL_SECTION_EXPANDED, false);

      _radioInternalDb.setSelection(!isExternalDB);
      _radioExternalDb.setSelection(isExternalDB);

      // Keep expanded if External mode is active, otherwise honor the user's last expand state
      final boolean isExpanded = isExternalDB || isSavedExpanded;
      _expandableExternal.setExpanded(isExpanded);

      _chkShowWorkbenchStatus.setSelection(_prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_SHOW_EXTERNAL_DB_STATUS));

      _txtInternalPath.setText(TourDatabase.getInternalDatabasePath());

      for (final SqlDialectType type : ALL_EXTERNAL_SQL_DIALECTS) {
         _allProfilesByDialect.put(type, DbConnectionProfile.loadForDialect(type));
      }

      final String savedType = _prefStore.getString(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_TYPE);
      int typeIndex = 0;
      for (int i = 0; i < ALL_EXTERNAL_SQL_DIALECTS.length; i++) {
         if (ALL_EXTERNAL_SQL_DIALECTS[i].name().equals(savedType)) {
            typeIndex = i;
            break;
         }
      }

      _comboServerType.select(typeIndex);
      _currentExternalSqlDialect = ALL_EXTERNAL_SQL_DIALECTS[typeIndex];
      updateUI_FromModel(_allProfilesByDialect.get(_currentExternalSqlDialect));

      // keep initial values
      _initialIsExternal = isExternalDB;
      _initialExternalSqlDialect = _currentExternalSqlDialect;
      _initialProfilesByDialect = new EnumMap<>(_allProfilesByDialect);
   }

   private boolean saveState() {

      final boolean isExternal = _radioExternalDb.getSelection();
      final SqlDialectType selectedExtType = getSelectedExternalDialectType();

      // Capture latest UI edits for the currently visible external dialect
      _allProfilesByDialect.put(selectedExtType, buildExternalProfileFromUI(selectedExtType));

      _prefStore.setValue(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL, isExternal);
      _prefStore.setValue(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_TYPE, selectedExtType.name());
      _prefStore.setValue(ITourbookPreferences.TOUR_DATABASE_IS_SHOW_EXTERNAL_DB_STATUS, _chkShowWorkbenchStatus.getSelection());

      for (final DbConnectionProfile profile : _allProfilesByDialect.values()) {
         profile.saveToPreferences();
      }

      return isExternal;
   }

   private void setConnectionStatus(final String status) {

      _lblConnectionStatus.setText(status);

      onResizeLayout();
   }

   public void setStartupMode(final boolean isStartupMode) {

      _isStartupMode = isStartupMode;
   }

   private void updateUI_ExternalSection(final boolean isExpanded) {

      if (_expandableExternal.isExpanded() != isExpanded) {

         _expandableExternal.setExpanded(isExpanded);

         onResizeLayout();
      }
   }

   private void updateUI_FromModel(final DbConnectionProfile profile) {

// SET_FORMATTING_OFF

      _spinnerPort      .setSelection(profile.port());

      _txtDbName        .setText(profile.databaseName());
      _txtDriverJar     .setText(profile.driverJarPath());
      _txtHost          .setText(profile.host());
      _txtJdbcOptions   .setText(profile.jdbcOptions());
      _txtPassword      .setText(profile.password());
      _txtSchema        .setText(profile.schema());
      _txtUser          .setText(profile.user());

// SET_FORMATTING_ON

      enableControls(profile);
   }

   private void updateUI_Migration() {

      if (_isStartupMode) {

         _lblActiveDbStatus.setText("Currently Running: None (Startup Mode)");

         _btnCopyInternalToExternal.setEnabled(false);
         _btnCopyExternalToInternal.setEnabled(false);

         return;
      }

      final String dbSystem = TourDatabase.isExternalDatabase()
            ? "External SQL Server"
            : "Internal Embedded Database (H2)";

      _lblActiveDbStatus.setText("Currently Running: %s".formatted(dbSystem));

      _btnCopyInternalToExternal.setEnabled(true);
      _btnCopyExternalToInternal.setEnabled(true);
   }

   private String validateExternalProfile(final DbConnectionProfile profile, final ISqlDialect dialect) {

      if (profile.host().isEmpty()) {
         return "Host must not be empty";
      }

      if (profile.databaseName().isEmpty()) {
         return "Database Name must not be empty";
      }

      if (dialect.supportsSchemas() && profile.schema().isEmpty()) {
         return "Schema must not be empty";
      }

      if (profile.user().isEmpty()) {
         return "Username must not be empty";
      }

      final String driverJar = profile.driverJarPath();
      if (driverJar.isEmpty()) {
         return "JDBC Driver JAR must not be empty";
      }

      try {

         if (!Files.isRegularFile(Path.of(driverJar))) {
            return "JDBC Driver JAR file does not exist";
         }

      } catch (final InvalidPathException ex) {

         return "JDBC Driver JAR path is invalid";
      }

      return null;
   }

}
