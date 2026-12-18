package net.tourbook.application;

import java.net.InetSocketAddress;
import java.net.Socket;

import net.tourbook.database.DbConnectionProfile;
import net.tourbook.preferences.ITourbookPreferences;
import net.tourbook.preferences.PrefPageDatabase;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.action.ContributionItem;
import org.eclipse.jface.action.IContributionManager;
import org.eclipse.jface.action.StatusLineLayoutData;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CLabel;
import org.eclipse.swt.events.MouseListener;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.dialogs.PreferencesUtil;

public class ExternalDbStatusContribution extends ContributionItem {

   public static final String      ID                = "net.tourbook.statusline.externalDbStatus"; //$NON-NLS-1$

   private static final int        POLL_INTERVAL_MS  = 10_000;
   private static final int        SOCKET_TIMEOUT_MS = 1_500;

   private final IPreferenceStore  _prefStore        = TourbookPlugin.getPrefStore();

   private CLabel                  _lblStatus;
   private Job                     _monitorJob;
   private IPropertyChangeListener _prefListener;

   public ExternalDbStatusContribution() {
      super(ID);
      createMonitorJob();
      addPrefListener();
      updateVisibilityAndSchedule();
   }

   @Override
   public void fill(final Composite parent) {

      if (!isVisible()) {
         return;
      }

      final Label sep = new Label(parent, SWT.SEPARATOR);
      final StatusLineLayoutData sepData = new StatusLineLayoutData();
      sepData.heightHint = 16;
      sep.setLayoutData(sepData);

      _lblStatus = new CLabel(parent, SWT.NONE);
      final StatusLineLayoutData layoutData = new StatusLineLayoutData();
      layoutData.widthHint = 130;
      _lblStatus.setLayoutData(layoutData);
      _lblStatus.setText("SQL DB: ...");
      _lblStatus.setCursor(Display.getDefault().getSystemCursor(SWT.CURSOR_HAND));
      _lblStatus.addMouseListener(MouseListener.mouseUpAdapter(e -> openDatabasePreferences()));

      _monitorJob.cancel();
      _monitorJob.schedule();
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
               if (_lblStatus != null && !_lblStatus.isDisposed()) {
                  updateStatusUI(isRunning, profile);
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

   private void updateStatusUI(final boolean isRunning, final DbConnectionProfile profile) {

      final String summary = profile.getSummary();

      if (isRunning) {
         _lblStatus.setText("SQL DB: Online");
         _lblStatus.setForeground(Display.getCurrent().getSystemColor(SWT.COLOR_DARK_GREEN));
         _lblStatus.setToolTipText("External SQL Server is running (" + summary + ")\nClick to open Database Preferences");
      } else {
         _lblStatus.setText("SQL DB: Offline");
         _lblStatus.setForeground(Display.getCurrent().getSystemColor(SWT.COLOR_RED));
         _lblStatus.setToolTipText("External SQL Server is NOT reachable (" + summary + ")\nClick to open Database Preferences");
      }
   }

   private void updateVisibilityAndSchedule() {

      final boolean shouldShow = _prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_SHOW_EXTERNAL_DB_STATUS);

      setVisible(shouldShow);

      final IContributionManager parent = getParent();
      if (parent != null) {
         parent.update(true);
      }

      if (shouldShow) {
         _monitorJob.cancel();
         _monitorJob.schedule();
      } else {
         _monitorJob.cancel();
      }
   }

   private void addPrefListener() {

      _prefListener = event -> {
         final String prop = event.getProperty();
         if (prop.equals(ITourbookPreferences.TOUR_DATABASE_IS_SHOW_EXTERNAL_DB_STATUS)
               || prop.equals(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_TYPE)
               || prop.startsWith(ITourbookPreferences.TOUR_DATABASE_EXTERNAL_PREFIX)) {
            Display.getDefault().asyncExec(this::updateVisibilityAndSchedule);
         }
      };

      _prefStore.addPropertyChangeListener(_prefListener);
   }

   private void openDatabasePreferences() {

      PreferencesUtil.createPreferenceDialogOn(
            Display.getDefault().getActiveShell(),
            PrefPageDatabase.ID,
            null,
            null).open();
   }

   @Override
   public void dispose() {

      if (_monitorJob != null) {
         _monitorJob.cancel();
      }
      if (_prefListener != null) {
         _prefStore.removePropertyChangeListener(_prefListener);
      }

      super.dispose();
   }
}
