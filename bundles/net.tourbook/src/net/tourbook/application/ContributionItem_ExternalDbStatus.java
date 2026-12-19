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
package net.tourbook.application;

import java.net.InetSocketAddress;
import java.net.Socket;

import net.tourbook.Images;
import net.tourbook.common.UI;
import net.tourbook.database.DbConnectionProfile;
import net.tourbook.database.TourDatabase;
import net.tourbook.preferences.ITourbookPreferences;
import net.tourbook.preferences.PrefPageDatabase;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.e4.ui.model.application.ui.MUIElement;
import org.eclipse.e4.ui.model.application.ui.basic.MWindow;
import org.eclipse.e4.ui.workbench.modeling.EModelService;
import org.eclipse.jface.action.ContributionItem;
import org.eclipse.jface.action.IContributionManager;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.dialogs.PreferencesUtil;

public class ContributionItem_ExternalDbStatus extends ContributionItem {

   public static final String            ID                = "net.tourbook.application.ContributionItem_ExternalDbStatus"; //$NON-NLS-1$

   private static final IPreferenceStore _prefStore        = TourbookPlugin.getPrefStore();

   private static final int              POLL_INTERVAL_MS  = 10_000;
   private static final int              SOCKET_TIMEOUT_MS = 1_500;

   private Job                           _monitorJob;
   private IPropertyChangeListener       _prefListener;

   private Boolean                       _lastIsRunning;
   private DbConnectionProfile           _lastProfile;

   /*
    * UI controls
    */
   private ToolItem _toolItemActiveDb;
   private ToolItem _toolItemServerStatus;

   private Image    _imageDbInternal;
   private Image    _imageDbExternal;
   private Image    _imageSqlOnline;
   private Image    _imageSqlOffline;

   public ContributionItem_ExternalDbStatus() {

      super(ID);

      initUI();

      createMonitorJob();
      addPrefListener();
      setVisible(isStatusVisible());

      if (isVisible()) {
         _monitorJob.schedule();
      }
   }

   private void addPrefListener() {

      _prefListener = event -> {

         final String prop = event.getProperty();

         if (prop.equals(ITourbookPreferences.TOUR_DATABASE_IS_SHOW_EXTERNAL_DB_STATUS)
               || prop.equals(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL)
               || prop.equals(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_TYPE)
               || prop.startsWith(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_PREFIX)) {

            Display.getDefault().asyncExec(() -> {
               updateUI_ApplyActiveDbIconAndTooltip();
               updateUI_VisibilityAndSchedule();
            });
         }
      };

      _prefStore.addPropertyChangeListener(_prefListener);
   }

   private void createMonitorJob() {

      _monitorJob = new Job("External SQL Server Status Monitor") { //$NON-NLS-1$
         @Override
         protected IStatus run(final IProgressMonitor monitor) {

            if (monitor.isCanceled() || !isVisible()) {
               return Status.CANCEL_STATUS;
            }

            final DbConnectionProfile profile = DbConnectionProfile.loadExternalFromPreferences();
            final boolean isRunning = isServerReachable(profile.host(), profile.port());

            Display.getDefault().asyncExec(() -> {
               if (_toolItemServerStatus != null && !_toolItemServerStatus.isDisposed()) {
                  updateUI_Status(isRunning, profile);
               }
            });

            if (!monitor.isCanceled()) {
               schedule(POLL_INTERVAL_MS);
            }

            return Status.OK_STATUS;
         }
      };

      _monitorJob.setSystem(true);
   }

   @Override
   public void dispose() {

      if (_monitorJob != null) {
         _monitorJob.cancel();
      }
      if (_prefListener != null) {
         _prefStore.removePropertyChangeListener(_prefListener);
      }

      disposeItems();

      _imageDbInternal = UI.disposeResource(_imageDbInternal);
      _imageDbExternal = UI.disposeResource(_imageDbExternal);
      _imageSqlOffline = UI.disposeResource(_imageSqlOffline);
      _imageSqlOnline = UI.disposeResource(_imageSqlOnline);

      super.dispose();
   }

   private void disposeItems() {

      if (_toolItemActiveDb != null && !_toolItemActiveDb.isDisposed()) {
         _toolItemActiveDb.dispose();
         _toolItemActiveDb = null;
      }

      if (_toolItemServerStatus != null && !_toolItemServerStatus.isDisposed()) {
         _toolItemServerStatus.dispose();
         _toolItemServerStatus = null;
      }
   }

   @Override
   public void fill(final ToolBar toolbar, final int index) {

      if (!isVisible()) {
         return;
      }

      disposeItems();

      final SelectionListener openPrefsListener = SelectionListener.widgetSelectedAdapter(e -> openDatabasePreferences());

      // 1. Active database mode (Internal H2 vs External SQL)
      _toolItemActiveDb = index >= 0
            ? new ToolItem(toolbar, SWT.PUSH, index)
            : new ToolItem(toolbar, SWT.PUSH);
      _toolItemActiveDb.addSelectionListener(openPrefsListener);
      updateUI_ApplyActiveDbIconAndTooltip();

      // 2. External SQL server reachability (Online vs Offline)
      _toolItemServerStatus = index >= 0
            ? new ToolItem(toolbar, SWT.PUSH, index + 1)
            : new ToolItem(toolbar, SWT.PUSH);
      _toolItemServerStatus.addSelectionListener(openPrefsListener);

      if (_lastIsRunning != null && _lastProfile != null) {
         updateUI_ApplyStatusIconAndTooltip(_lastIsRunning, _lastProfile);
      } else {
         _toolItemServerStatus.setImage(_imageSqlOffline);
      }
   }

   private void initUI() {

// SET_FORMATTING_OFF

      _imageDbInternal  = TourbookPlugin.getThemedImageDescriptor(Images.Database_Internal).createImage();
      _imageDbExternal  = TourbookPlugin.getThemedImageDescriptor(Images.Database_External).createImage();
      _imageSqlOnline   = TourbookPlugin.getThemedImageDescriptor(Images.SqlServer_Online).createImage();
      _imageSqlOffline  = TourbookPlugin.getThemedImageDescriptor(Images.SqlServer_Offline).createImage();

// SET_FORMATTING_ON
   }

   @Override
   public boolean isDynamic() {
      return true;
   }

   private boolean isServerReachable(final String host, final int port) {

      if (host == null || host.isBlank() || port <= 0) {
         return false;
      }

      try (Socket socket = new Socket()) {
         socket.connect(new InetSocketAddress(host.trim(), port), SOCKET_TIMEOUT_MS);
         return true;
      } catch (final Exception e) {
         return false;
      }
   }

   private boolean isStatusVisible() {

      return _prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_SHOW_EXTERNAL_DB_STATUS);
   }

   private void openDatabasePreferences() {

      PreferencesUtil.createPreferenceDialogOn(
            Display.getDefault().getActiveShell(),
            PrefPageDatabase.ID,
            null,
            null).open();

      if (isVisible()) {
         _monitorJob.cancel();
         _monitorJob.schedule();
      }
   }

   private void updateUI_ApplyActiveDbIconAndTooltip() {

      if (_toolItemActiveDb == null || _toolItemActiveDb.isDisposed()) {
         return;
      }

      final boolean isRuntimeExternal = TourDatabase.isExternalDatabase();
      final boolean isConfiguredExternal = _prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL);
      final DbConnectionProfile runtimeProfile = isRuntimeExternal
            ? DbConnectionProfile.loadExternalFromPreferences()
            : DbConnectionProfile.forInternalH2();

      _toolItemActiveDb.setImage(isRuntimeExternal ? _imageDbExternal : _imageDbInternal);

      final String activeLabel = isRuntimeExternal
            ? "Active Database: External SQL Server\n%s".formatted(runtimeProfile.getSummary())
            : "Active Database: Internal Embedded (H2)\n%s".formatted(runtimeProfile.getSummary());

      final String restartNotice = (isRuntimeExternal != isConfiguredExternal)
            ? "\n\nMode changed in preferences — restart MyTourbook to apply"
            : UI.EMPTY_STRING;

      _toolItemActiveDb.setToolTipText(activeLabel + restartNotice + "\n\nClick to open Database Preferences");
   }

   private void updateUI_ApplyStatusIconAndTooltip(final boolean isRunning, final DbConnectionProfile profile) {

      if (_toolItemServerStatus == null || _toolItemServerStatus.isDisposed()) {
         return;
      }

      final String summary = profile.getSummary();

      if (isRunning) {

         _toolItemServerStatus.setImage(_imageSqlOnline);
         _toolItemServerStatus.setToolTipText("External SQL Server is running\n%s\n\nClick to open Database Preferences".formatted(summary));

      } else {

         _toolItemServerStatus.setImage(_imageSqlOffline);
         _toolItemServerStatus.setToolTipText("External SQL Server is NOT reachable\n%s\n\nClick to open Database Preferences".formatted(summary));
      }
   }

   private void updateUI_E4ToolBarVisibility(final boolean isShouldShow) {

      final IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
      if (window == null) {
         return;
      }

      final MWindow mWindow = window.getService(MWindow.class);
      final EModelService modelService = window.getService(EModelService.class);

      if (mWindow == null || modelService == null) {
         return;
      }

      final MUIElement toolBarElement = modelService.find(ApplicationActionBarAdvisor.EXTERNAL_DB_STATUS_ITEM, mWindow);
      if (toolBarElement != null) {
         toolBarElement.setVisible(isShouldShow);
      }
   }

   private void updateUI_Status(final boolean isRunning, final DbConnectionProfile profile) {

      final boolean isStateChanged = _lastIsRunning == null
            || _lastIsRunning != isRunning
            || !profile.equals(_lastProfile);

      _lastIsRunning = isRunning;
      _lastProfile = profile;

      if (!isStateChanged) {
         return;
      }

      updateUI_ApplyStatusIconAndTooltip(isRunning, profile);
   }

   private void updateUI_VisibilityAndSchedule() {

      final boolean isShouldShow = isStatusVisible();

      if (isVisible() != isShouldShow) {

         setVisible(isShouldShow);

         final IContributionManager parent = getParent();
         if (parent != null) {
            parent.update(true);
         }

         updateUI_E4ToolBarVisibility(isShouldShow);
      }

      if (isShouldShow) {
         _monitorJob.cancel();
         _monitorJob.schedule();
      } else {
         _monitorJob.cancel();
      }
   }
}
