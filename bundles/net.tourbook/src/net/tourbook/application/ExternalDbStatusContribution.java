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
import org.eclipse.e4.ui.model.application.ui.MUIElement;
import org.eclipse.e4.ui.model.application.ui.basic.MWindow;
import org.eclipse.e4.ui.workbench.modeling.EModelService;
import org.eclipse.jface.action.ContributionItem;
import org.eclipse.jface.action.IContributionManager;
import org.eclipse.jface.layout.GridDataFactory;
import org.eclipse.jface.layout.GridLayoutFactory;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.MouseListener;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.CoolBar;
import org.eclipse.swt.widgets.CoolItem;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.dialogs.PreferencesUtil;

public class ExternalDbStatusContribution extends ContributionItem {

   public static final String            ID                = "net.tourbook.application.ExternalDbStatusContribution"; //$NON-NLS-1$

   private static final IPreferenceStore _prefStore        = TourbookPlugin.getPrefStore();

   private static final int              POLL_INTERVAL_MS  = 10_000;
   private static final int              SOCKET_TIMEOUT_MS = 1_500;

   private Job                           _monitorJob;
   private IPropertyChangeListener       _prefListener;

   private Boolean                       _lastIsRunning;
   private DbConnectionProfile           _lastProfile;

   private ToolItem                      _toolItem;
   private ToolItem                      _spacerToolItem;

   /*
    * UI controls
    */
   private Composite _container;
   private Label     _lblStatus;
   private Image     _spacerImage;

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

            Display.getDefault().asyncExec(() -> updateUI_VisibilityAndSchedule());
         }
      };

      _prefStore.addPropertyChangeListener(_prefListener);
   }

   private void applyStatusTextAndColor(final boolean isRunning, final DbConnectionProfile profile) {

      final String summary = profile.getSummary();

      if (isRunning) {

         _lblStatus.setText("SQL DB: Online");
         _lblStatus.setForeground(Display.getCurrent().getSystemColor(UI.IS_DARK_THEME ? SWT.COLOR_GREEN : SWT.COLOR_DARK_GREEN));
         _lblStatus.setToolTipText("External SQL Server is running\n(%s)\nClick to open Database Preferences".formatted(summary));

      } else {

         _lblStatus.setText("SQL DB: Offline");
         _lblStatus.setForeground(Display.getCurrent().getSystemColor(SWT.COLOR_RED));
         _lblStatus.setToolTipText("External SQL Server is NOT reachable\n(%s)\nClick to open Database Preferences".formatted(summary));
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

   private void createStatusWidgets(final Composite parent) {

      _container = new Composite(parent, SWT.NONE);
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
            _lblStatus.setText("SQL DB: Offline");
         }
      }
   }

   @Override
   public void dispose() {

      if (_monitorJob != null) {
         _monitorJob.cancel();
      }
      if (_prefListener != null) {
         _prefStore.removePropertyChangeListener(_prefListener);
      }

      disposeSpacerImage();

      super.dispose();
   }

   private void disposeSpacerImage() {

      _spacerImage = UI.disposeResource(_spacerImage);
   }

   @Override
   public void fill(final ToolBar toolbar, final int index) {

      if (!isVisible()) {
         return;
      }

      disposeSpacerImage();

      createStatusWidgets(toolbar);

      final Point controlSize = _container.computeSize(SWT.DEFAULT, SWT.DEFAULT, true);

      _toolItem = index >= 0
            ? new ToolItem(toolbar, SWT.SEPARATOR, index)
            : new ToolItem(toolbar, SWT.SEPARATOR);

      _toolItem.setControl(_container);
      _toolItem.setWidth(controlSize.x);

      // Force ToolBar row height on Windows so the Label is not clipped top/bottom
      final PaletteData palette = new PaletteData(new RGB[] { new RGB(0, 0, 0) });
      final ImageData imageData = new ImageData(1, controlSize.y + 4, 1, palette);
      imageData.transparentPixel = 0;
      _spacerImage = new Image(Display.getCurrent(), imageData);

      _spacerToolItem = index >= 0
            ? new ToolItem(toolbar, SWT.PUSH, index + 1)
            : new ToolItem(toolbar, SWT.PUSH);
      _spacerToolItem.setImage(_spacerImage);
      _spacerToolItem.setEnabled(false);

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

   /**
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

      _lastIsRunning = isRunning;
      _lastProfile = profile;

      applyStatusTextAndColor(isRunning, profile);

      _container.layout(true, true);

      if (_toolItem != null && !_toolItem.isDisposed()) {

         /*
          * Complicated resizing, that the state text is not truncated
          */

         _toolItem.setWidth(_container.computeSize(SWT.DEFAULT, SWT.DEFAULT).x);

         final ToolBar toolBar = _toolItem.getParent();
         toolBar.pack(true);

         if (toolBar.getParent() instanceof final CoolBar coolBar) {

            for (final CoolItem coolItem : coolBar.getItems()) {

               if (coolItem.getControl() == toolBar) {

                  final Point preferred = coolItem.computeSize(toolBar.getSize().x, toolBar.getSize().y);

                  coolItem.setPreferredSize(preferred);
                  coolItem.setMinimumSize(preferred);
                  break;
               }
            }

            coolBar.layout(true, true);

         } else if (toolBar.getParent() != null) {

            toolBar.getParent().layout(true, true);
         }
      }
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
