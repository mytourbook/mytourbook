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
package net.tourbook.preferences;

import net.tourbook.Messages;
import net.tourbook.application.TourbookPlugin;
import net.tourbook.common.UI;
import net.tourbook.database.ExternalDatabase;
import net.tourbook.database.ExternalSqlConfigUI;
import net.tourbook.database.TourDatabase;
import net.tourbook.tour.TourLogManager;
import net.tourbook.tour.TourLogManager.AutoOpenEvent;
import net.tourbook.tour.TourManager;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.layout.PixelConverter;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.events.MouseWheelListener;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Spinner;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.eclipse.ui.PlatformUI;

public class PrefPageTour extends PreferencePage implements IWorkbenchPreferencePage {

   public static final String            ID                           = "net.tourbook.preferences.PrefPageTour"; //$NON-NLS-1$

   private static final String           STATE_PREF_TOUR_SELECTED_TAB = "STATE_PREF_TOUR_SELECTED_TAB";          //$NON-NLS-1$

   private static final IPreferenceStore _prefStore                   = TourbookPlugin.getPrefStore();

   private final boolean                 _isOSX                       = UI.IS_OSX;
   private final boolean                 _isLinux                     = UI.IS_LINUX;

   private SelectionListener             _defaultListener;
   private MouseWheelListener            _defaultMouseWheelListener;

   private int                           _defaultInfoWidth;
   private int                           _defaultSpinnerWidth;

   private PixelConverter                _pc;
   private ExternalSqlConfigUI           _configUI;

   /*
    * UI controls
    */
   private Button     _btnClearLog;
   private Button     _btnTestConnection;

   private Spinner    _spinnerTourCacheSize;

   private Button     _btnClearCache;
   private Button     _rdoDbSystem_InternalH2;
   private Button     _rdoDbSystem_External;

   private CTabFolder _tabFolder;

   public PrefPageTour() {
//      noDefaultAndApplyButton();
   }

   private void actionTestConnection() {

      _configUI.saveState_ExternalDatabase();

      // force to display the log view
      TourLogManager.showLogView(AutoOpenEvent.EXCEPTION);

      ExternalDatabase.testConnection();
   }

   @Override
   protected Control createContents(final Composite parent) {

      initUI(parent);

      final Composite container = createUI(parent);

      restoreState();

      enableControls();

      return container;
   }

   private Composite createUI(final Composite parent) {

      _tabFolder = new CTabFolder(parent, SWT.TOP);
      GridDataFactory.fillDefaults()
            .grab(true, true)
            .applyTo(_tabFolder);
//      _tabFolder.setBackground(Display.getCurrent().getSystemColor(SWT.COLOR_RED));
      {
         final CTabItem tabMeasurementSystem = new CTabItem(_tabFolder, SWT.NONE);
         tabMeasurementSystem.setControl(createUI_10_TourDB(_tabFolder));
         tabMeasurementSystem.setText(Messages.Pref_TourDb_Group_TourDB);

         final CTabItem tabTimeZone = new CTabItem(_tabFolder, SWT.NONE);
         tabTimeZone.setControl(createUI_20_TourCache(_tabFolder));
         tabTimeZone.setText(Messages.Pref_Tour_Group_TourCache);
      }

      return _tabFolder;
   }

   private Composite createUI_10_TourDB(final Composite parent) {

      final GridDataFactory gdGrabWidth = GridDataFactory.fillDefaults().grab(true, false);

      final Composite container = new Composite(parent, SWT.NONE);
      gdGrabWidth.applyTo(container);
      GridLayoutFactory.swtDefaults().numColumns(1).applyTo(container);
//      container.setBackground(UI.SYS_COLOR_GREEN);
      {
         _rdoDbSystem_InternalH2 = new Button(container, SWT.RADIO);
         _rdoDbSystem_InternalH2.setText(Messages.Pref_TourDb_Radio_Internal);
//       _rdoDbSystem_InternalH2.setToolTipText(Messages.Pref_TourDb_Radio_Internal_Tooltip);
         _rdoDbSystem_InternalH2.addSelectionListener(_defaultListener);

         _rdoDbSystem_External = new Button(container, SWT.RADIO);
         _rdoDbSystem_External.setText(Messages.Pref_TourDb_Radio_External);
//       _rdoDbSystem_External.setToolTipText(Messages.Pref_TourDb_Radio_External_Tooltip);

         _configUI = new ExternalSqlConfigUI(container,

               // horizontal indent
               12);

         final Composite containerActions = new Composite(parent, SWT.NONE);
         gdGrabWidth.indent(12, 20).grab(true, false).applyTo(containerActions);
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

      return container;
   }

   private Composite createUI_20_TourCache(final Composite parent) {

      final int verticalIndent = 20;

      final GridDataFactory gd = GridDataFactory.fillDefaults()
            .indent(0, verticalIndent)
            .align(SWT.BEGINNING, SWT.CENTER);

      final Composite container = new Composite(parent, SWT.NONE);
      GridDataFactory.fillDefaults().grab(true, false).applyTo(container);
      GridLayoutFactory.swtDefaults().numColumns(3).applyTo(container);
      {
         {
            /*
             * Info
             */
            final Label label = new Label(container, SWT.WRAP);
            label.setText(Messages.Pref_Tour_Label_TourCacheSize_Info);
            GridDataFactory.fillDefaults()
                  .hint(_defaultInfoWidth, SWT.DEFAULT)
                  .grab(true, false)
                  .span(3, 1)
                  .applyTo(label);
         }
         {
            /*
             * Cache size
             */
            final Label label = new Label(container, NONE);
            label.setText(Messages.Pref_Tour_Label_TourCacheSize);
            gd.applyTo(label);

            // spinner: cache size
            _spinnerTourCacheSize = new Spinner(container, SWT.BORDER);

            // cache size ==1 causes "java.lang.IllegalStateException: Queue full"
            _spinnerTourCacheSize.setMinimum(2);
            _spinnerTourCacheSize.setMaximum(100_000);
            _spinnerTourCacheSize.addMouseWheelListener(_defaultMouseWheelListener);
            GridDataFactory.fillDefaults()
                  .indent(0, verticalIndent)
                  .hint(_defaultSpinnerWidth, SWT.DEFAULT)
                  .align(SWT.BEGINNING, SWT.CENTER).applyTo(_spinnerTourCacheSize);

            /*
             * Clear cache
             */
            _btnClearCache = new Button(container, SWT.PUSH);
            _btnClearCache.setText("Clear &Tour Cache");
            _btnClearCache.addSelectionListener(SelectionListener.widgetSelectedAdapter(
                  selectionEvent -> TourManager.getInstance().clearTourDataCache()));
            gd.applyTo(_btnClearCache);
         }
      }

      return container;
   }

   private void enableControls() {

   }

   @Override
   public void init(final IWorkbench workbench) {

      setPreferenceStore(_prefStore);
   }

   private void initUI(final Composite parent) {

      _pc = new PixelConverter(parent);

      _defaultSpinnerWidth = _isLinux ? SWT.DEFAULT : _pc.convertWidthInCharsToPixels(_isOSX ? 14 : 7);
      _defaultInfoWidth = _pc.convertWidthInCharsToPixels(50);

      _defaultMouseWheelListener = mouseEvent -> UI.adjustSpinnerValueOnMouseScroll(mouseEvent);
      _defaultListener = SelectionListener.widgetSelectedAdapter(selectionEvent -> enableControls());
   }

   @Override
   protected void performApply() {

      saveState();

      super.performApply();
   }

   @Override
   public boolean performCancel() {

      saveState_UI();

      return super.performCancel();
   }

   @Override
   protected void performDefaults() {

      _spinnerTourCacheSize.setSelection(_prefStore.getDefaultInt(ITourbookPreferences.TOUR_CACHE_SIZE));

      final boolean isExternal = _prefStore.getDefaultBoolean(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL);
      _rdoDbSystem_InternalH2.setSelection(isExternal);
      _rdoDbSystem_External.setSelection(isExternal == false);

      super.performDefaults();
   }

   @Override
   public boolean performOk() {

      final int oldCacheSize = _prefStore.getInt(ITourbookPreferences.TOUR_CACHE_SIZE);
      final boolean oldIsExternal = _prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL);

      saveState();

      boolean isRestart = false;

      final int newCacheSize = _prefStore.getInt(ITourbookPreferences.TOUR_CACHE_SIZE);
      final boolean newIsExternal = _prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL);

      if (newCacheSize != oldCacheSize) {

         // tour cache size is modified

         if (MessageDialog.openQuestion(Display.getDefault().getActiveShell(),
               Messages.Pref_Tour_Dialog_TourCacheIsModified_Title,
               Messages.Pref_Tour_Dialog_TourCacheIsModified_Message)) {

            isRestart = true;
         }
      }

      if (isRestart == false && oldIsExternal != newIsExternal) {

         // db system is modified

         if (MessageDialog.openQuestion(Display.getDefault().getActiveShell(),
               Messages.Pref_TourDb_Dialog_TourDbSystemIsModified_Title,
               Messages.Pref_TourDb_Dialog_TourDbSystemIsModified_Message)) {

            isRestart = true;
         }
      }

      if (isRestart) {

         Display.getCurrent().asyncExec(() -> PlatformUI.getWorkbench().restart());
      }

      return true;
   }

   private void restoreState() {

// SET_FORMATTING_OFF

      final boolean isExternalDb = _prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL);

      _tabFolder                    .setSelection(_prefStore.getInt(STATE_PREF_TOUR_SELECTED_TAB));

      _spinnerTourCacheSize         .setSelection(_prefStore.getInt(ITourbookPreferences.TOUR_CACHE_SIZE));

      // tour db system
      _rdoDbSystem_InternalH2       .setSelection(isExternalDb == false);
      _rdoDbSystem_External         .setSelection(isExternalDb);

// SET_FORMATTING_ON
   }

   private void saveState() {

      final boolean isExternalDb = _rdoDbSystem_External.getSelection();

      TourDatabase.setIsExternalDatabase(isExternalDb);

// SET_FORMATTING_OFF

      _prefStore.setValue(ITourbookPreferences.TOUR_CACHE_SIZE,            _spinnerTourCacheSize.getSelection());
      _prefStore.setValue(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL,  isExternalDb);

// SET_FORMATTING_ON

      saveState_UI();
   }

   private void saveState_UI() {

      if (_tabFolder == null || _tabFolder.isDisposed()) {
         return;
      }

      _prefStore.setValue(STATE_PREF_TOUR_SELECTED_TAB, _tabFolder.getSelectionIndex());
   }
}
