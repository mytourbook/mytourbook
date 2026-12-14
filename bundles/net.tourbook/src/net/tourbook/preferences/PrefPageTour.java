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
import net.tourbook.tour.TourManager;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.layout.PixelConverter;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.MouseWheelListener;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Spinner;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.eclipse.ui.PlatformUI;

public class PrefPageTour extends PreferencePage implements IWorkbenchPreferencePage {

   public static final String            ID         = "net.tourbook.preferences.PrefPageTour"; //$NON-NLS-1$

   private static final IPreferenceStore _prefStore = TourbookPlugin.getPrefStore();

   private final boolean                 _isOSX     = UI.IS_OSX;
   private final boolean                 _isLinux   = UI.IS_LINUX;

   private MouseWheelListener            _defaultMouseWheelListener;

   private int                           _defaultInfoWidth;
   private int                           _defaultSpinnerWidth;

   private PixelConverter                _pc;

   /*
    * UI controls
    */
   private Button  _btnClearCache;

   private Spinner _spinnerTourCacheSize;

   public PrefPageTour() {
//      noDefaultAndApplyButton();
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

      final int verticalIndent = 20;

      final GridDataFactory gd = GridDataFactory.fillDefaults()
            .indent(0, verticalIndent)
            .align(SWT.BEGINNING, SWT.CENTER);

      final Group group = new Group(parent, SWT.NONE);
      group.setText(Messages.Pref_Tour_Group_TourCache);
      GridDataFactory.fillDefaults().grab(true, false).applyTo(group);
      GridLayoutFactory.swtDefaults().numColumns(3).applyTo(group);
      {
         {
            /*
             * Info
             */
            final Label label = new Label(group, SWT.WRAP);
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
            final Label label = new Label(group, NONE);
            label.setText(Messages.Pref_Tour_Label_TourCacheSize);
            gd.applyTo(label);

            // spinner: cache size
            _spinnerTourCacheSize = new Spinner(group, SWT.BORDER);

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
            _btnClearCache = new Button(group, SWT.PUSH);
            _btnClearCache.setText("Clear &Tour Cache");
            _btnClearCache.addSelectionListener(SelectionListener.widgetSelectedAdapter(
                  selectionEvent -> TourManager.getInstance().clearTourDataCache()));
            gd.applyTo(_btnClearCache);
         }
      }

      return group;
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
   }

   @Override
   protected void performApply() {

      saveState();

      super.performApply();
   }

   @Override
   protected void performDefaults() {

      _spinnerTourCacheSize.setSelection(_prefStore.getDefaultInt(ITourbookPreferences.TOUR_CACHE_SIZE));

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

      _spinnerTourCacheSize.setSelection(_prefStore.getInt(ITourbookPreferences.TOUR_CACHE_SIZE));
   }

   private void saveState() {

      _prefStore.setValue(ITourbookPreferences.TOUR_CACHE_SIZE, _spinnerTourCacheSize.getSelection());
   }
}
