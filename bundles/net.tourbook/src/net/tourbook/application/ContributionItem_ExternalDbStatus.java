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
   private ToolItem _toolItemServerStatus;

   private Image    _imageInternal_SqlOnline;
   private Image    _imageInternal_SqlOffline;
   private Image    _imageExternal_SqlOnline;
   private Image    _imageExternal_SqlOffline;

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
               updateUI_StatusIconAndTooltip();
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

      _imageInternal_SqlOnline = UI.disposeResource(_imageInternal_SqlOnline);
      _imageInternal_SqlOffline = UI.disposeResource(_imageInternal_SqlOffline);
      _imageExternal_SqlOnline = UI.disposeResource(_imageExternal_SqlOnline);
      _imageExternal_SqlOffline = UI.disposeResource(_imageExternal_SqlOffline);

      super.dispose();
   }

   private void disposeItems() {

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

      _toolItemServerStatus = index >= 0
            ? new ToolItem(toolbar, SWT.PUSH, index)
            : new ToolItem(toolbar, SWT.PUSH);

      _toolItemServerStatus.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> openDatabasePreferences()));

      updateUI_StatusIconAndTooltip();
   }

   private void initUI() {

      _imageInternal_SqlOnline = TourbookPlugin.getThemedImageDescriptor(Images.Database_Internal_Ext_Online).createImage();
      _imageInternal_SqlOffline = TourbookPlugin.getThemedImageDescriptor(Images.Database_Internal_Ext_Offline).createImage();
      _imageExternal_SqlOnline = TourbookPlugin.getThemedImageDescriptor(Images.Database_External_Online).createImage();
      _imageExternal_SqlOffline = TourbookPlugin.getThemedImageDescriptor(Images.Database_External_Offline).createImage();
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

      // update state just after closing the pref page
      if (isVisible()) {
         _monitorJob.cancel();
         _monitorJob.schedule();
      }
   }

   /**
    * Immediately show/hide state toolbar.
    * <p>
    * This fixes the visibility, it is a complicated workaround, AI found it
    *
    * @param isShouldShow
    */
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

      updateUI_StatusIconAndTooltip();
   }

   private void updateUI_StatusIconAndTooltip() {

      if (_toolItemServerStatus == null || _toolItemServerStatus.isDisposed()) {
         return;
      }

      final boolean isRuntimeExternal = TourDatabase.isExternalDatabase();
      final boolean isConfiguredExternal = _prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL);
      final boolean isServerOnline = Boolean.TRUE.equals(_lastIsRunning);

      final DbConnectionProfile activeProfile = isRuntimeExternal
            ? DbConnectionProfile.loadExternalFromPreferences()
            : DbConnectionProfile.forInternalH2();

      final DbConnectionProfile externalProfile = _lastProfile != null
            ? _lastProfile
            : DbConnectionProfile.loadExternalFromPreferences();

      // 1. Select icon
      final Image icon;

      if (isRuntimeExternal) {
         icon = isServerOnline ? _imageExternal_SqlOnline : _imageExternal_SqlOffline;
      } else {
         icon = isServerOnline ? _imageInternal_SqlOnline : _imageInternal_SqlOffline;
      }

      _toolItemServerStatus.setImage(icon);

      // 2. Build unified tooltip
      final String activeText = isRuntimeExternal
            ? "Active Database: External SQL Server\n%s".formatted(activeProfile.getSummary())
            : "Active Database: Internal Embedded (H2)\n%s".formatted(activeProfile.getSummary());

      final String restartNotice = (isRuntimeExternal != isConfiguredExternal)
            ? "(Restart required to switch to %s)".formatted(isConfiguredExternal ? "External SQL" : "Internal H2")
            : UI.EMPTY_STRING;

      final String serverText = isServerOnline
            ? "External SQL Server: Online (%s)".formatted(externalProfile.getSummary())
            : "External SQL Server: Offline (%s)".formatted(externalProfile.getSummary());

      _toolItemServerStatus.setToolTipText("%s\n%s\n\n%s\n\nClick to open Database Preferences".formatted(
            activeText,
            restartNotice,
            serverText));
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
