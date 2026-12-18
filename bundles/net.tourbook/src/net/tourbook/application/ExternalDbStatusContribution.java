package net.tourbook.application;

import java.net.InetSocketAddress;
import java.net.Socket;

import net.tourbook.common.UI;
import net.tourbook.database.DbConnectionProfile;
import net.tourbook.preferences.ITourbookPreferences;
import net.tourbook.preferences.PrefPageDatabase;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.action.ContributionItem;
import org.eclipse.jface.action.IContributionManager;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.MouseListener;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;
import org.eclipse.ui.dialogs.PreferencesUtil;

public class ExternalDbStatusContribution extends ContributionItem {

   public static final String            ID                = "net.tourbook.coolbar.externalDbStatus"; //$NON-NLS-1$

   private static final IPreferenceStore _prefStore        = TourbookPlugin.getPrefStore();

   private static final int              POLL_INTERVAL_MS  = 10_000;
   private static final int              SOCKET_TIMEOUT_MS = 1_500;

   private Composite                     _container;
   private Label                         _lblStatus;
   private ToolItem                      _toolItem;

   private Job                           _monitorJob;
   private IPropertyChangeListener       _prefListener;

   private Boolean                       _lastIsRunning;
   private DbConnectionProfile           _lastProfile;

   public ExternalDbStatusContribution() {

      super(ID);

      createMonitorJob();
      addPrefListener();
      setVisible(isStatusVisible());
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

   private void applyStatusTextAndColor(final boolean isRunning, final DbConnectionProfile profile) {

      final String summary = profile.getSummary();

      if (isRunning) {
         _lblStatus.setText("SQL DB: Online"); //$NON-NLS-1$
         _lblStatus.setForeground(Display.getCurrent().getSystemColor(
               UI.IS_DARK_THEME ? SWT.COLOR_GREEN : SWT.COLOR_DARK_GREEN));
         _lblStatus.setToolTipText("External SQL Server is running (" + summary + ")\nClick to open Database Preferences"); //$NON-NLS-1$ //$NON-NLS-2$
      } else {
         _lblStatus.setText("SQL DB: Offline"); //$NON-NLS-1$
         _lblStatus.setForeground(Display.getCurrent().getSystemColor(SWT.COLOR_RED));
         _lblStatus.setToolTipText("External SQL Server is NOT reachable (" + summary + ")\nClick to open Database Preferences"); //$NON-NLS-1$ //$NON-NLS-2$
      }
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

   @Override
   public void fill(final ToolBar toolbar, final int index) {

      if (!isVisible()) {
         return;
      }

      _container = new Composite(toolbar, SWT.NONE);
      GridLayoutFactory.fillDefaults().margins(6, 0).spacing(0, 0).applyTo(_container);
      {
         _lblStatus = new Label(_container, SWT.NONE);
         _lblStatus.setCursor(Display.getDefault().getSystemCursor(SWT.CURSOR_HAND));
         _lblStatus.addMouseListener(MouseListener.mouseUpAdapter(e -> openDatabasePreferences()));

         GridDataFactory.fillDefaults()
               .align(SWT.FILL, SWT.CENTER)
               .grab(true, true)
               .applyTo(_lblStatus);

         if (_lastIsRunning != null && _lastProfile != null) {
            applyStatusTextAndColor(_lastIsRunning, _lastProfile);
         } else {
            _lblStatus.setText("SQL DB: Offline"); //$NON-NLS-1$
         }
      }

      _toolItem = index >= 0
            ? new ToolItem(toolbar, SWT.SEPARATOR, index)
            : new ToolItem(toolbar, SWT.SEPARATOR);

      _toolItem.setControl(_container);
      _toolItem.setWidth(_container.computeSize(SWT.DEFAULT, SWT.DEFAULT).x);

      _monitorJob.cancel();
      _monitorJob.schedule();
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
   }

   private void updateStatusUI(final boolean isRunning, final DbConnectionProfile profile) {

      _lastIsRunning = isRunning;
      _lastProfile = profile;

      applyStatusTextAndColor(isRunning, profile);

      _container.layout(true, true);

      if (_toolItem != null && !_toolItem.isDisposed()) {
         _toolItem.setWidth(_container.computeSize(SWT.DEFAULT, SWT.DEFAULT).x);
         final ToolBar toolBar = _toolItem.getParent();
         toolBar.pack(true);
         if (toolBar.getParent() != null) {
            toolBar.getParent().layout(true, true);
         }
      }
   }

   private void updateVisibilityAndSchedule() {

      final boolean shouldShow = isStatusVisible();

      if (isVisible() != shouldShow) {

         setVisible(shouldShow);

         final IContributionManager parent = getParent();
         if (parent != null) {
            parent.update(true);
         }
      }

      if (shouldShow) {
         _monitorJob.cancel();
         _monitorJob.schedule();
      } else {
         _monitorJob.cancel();
      }
   }
}
