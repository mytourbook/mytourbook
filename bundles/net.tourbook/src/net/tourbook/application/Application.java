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
package net.tourbook.application;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import net.tourbook.Messages;
import net.tourbook.common.UI;
import net.tourbook.common.util.StatusUtil;
import net.tourbook.common.util.Util;
import net.tourbook.database.DbConnectionProfile;
import net.tourbook.database.H2CompactDatabase;
import net.tourbook.database.H2ConsistencyCheck;
import net.tourbook.database.MigrateDerbyToH2;
import net.tourbook.database.TourDatabase;
import net.tourbook.database.dialect.ISqlDialect;
import net.tourbook.database.dialect.SqlDialectFactory;
import net.tourbook.preferences.ITourbookPreferences;
import net.tourbook.preferences.PrefPageDatabase;
import net.tourbook.preferences.PrefPageGeneral_System;

import org.eclipse.equinox.app.IApplication;
import org.eclipse.equinox.app.IApplicationContext;
import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.IPersistentPreferenceStore;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.preference.PreferenceDialog;
import org.eclipse.jface.preference.PreferenceManager;
import org.eclipse.jface.preference.PreferenceNode;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.ProgressBar;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.PlatformUI;

import jakarta.persistence.EntityManager;

/**
 * This class controls all aspects of the application's execution
 */
public class Application implements IApplication {

   private static final String           LOCALHOST                   = "127.0.0.1";                                            //$NON-NLS-1$
   private static final String           INSTANCE_MESSAGE_SET_FOCUS  = "INSTANCE_MESSAGE_SET_FOCUS";                           //$NON-NLS-1$

   private static final IPreferenceStore _prefStore                  = TourbookPlugin.getPrefStore();

   /**
    * Choose a unique, unused port
    * <p>
    * 1024 to 49151 (Registered Ports): Best for user applications and custom servers.
    */
   private static final int              PORT                        = 37217;

   private static ServerSocket           _serverSocket;

   private static final String           SYS_PROP__NO_INSTANCE_CHECK = "noInstanceCheck";                                      //$NON-NLS-1$

   /**
    * When this parameter is set, then another instance of MT is not checked during the app startup
    * <p>
    * Commandline parameter: <code>-DnoInstanceCheck</code>
    */
   private static boolean                IS_INSTANCE_CHECK           = System.getProperty(SYS_PROP__NO_INSTANCE_CHECK) == null;

   static {

      setSystemProperties();

      IS_INSTANCE_CHECK = System.getProperty(SYS_PROP__NO_INSTANCE_CHECK) == null;

      if (IS_INSTANCE_CHECK == false) {

         Util.logSystemProperty_IsEnabled(UI.class,
               SYS_PROP__NO_INSTANCE_CHECK,
               "A 2nd instance of MyTourbook is NOT checked"); //$NON-NLS-1$
      }
   }

   private volatile boolean _isAppShuttingDown = false;

   private static void setSystemProperties() {

      final IDialogSettings state = PrefPageGeneral_System.getState();

      final boolean isSetSystemProperties = Util.getStateBoolean(state,
            PrefPageGeneral_System.STATE_IS_SET_SYSTEM_PROPERTIES,
            PrefPageGeneral_System.STATE_IS_SET_SYSTEM_PROPERTIES_DEFAULT);

      if (isSetSystemProperties == false) {
         return;
      }

      final String propertyData = Util.getStateString(state, PrefPageGeneral_System.STATE_SYSTEM_PROPERTIES, UI.EMPTY_STRING);

      try {

         // 2. Load the string using a StringReader
         final Properties newProperties = new Properties();
         try (StringReader reader = new StringReader(propertyData)) {
            newProperties.load(reader);
         }

         // 3. Merge system properties
         System.getProperties().putAll(newProperties);

      } catch (final IOException e) {

         // StringReader doesn't throw actual disk I/O errors,
         // but the compiler requires handling IOException for .load()
         StatusUtil.log(e);
      }
   }

   private String checkExternalDatabaseConnection() {

      final DbConnectionProfile profile = DbConnectionProfile.loadExternalFromPreferences();
      final ISqlDialect dialect = SqlDialectFactory.getDialect(profile.dialectType());

      try {

         profile.registerJdbcDriver(dialect);

         DriverManager.setLoginTimeout(4);

         try (Connection conn = profile.openJdbcConnection(dialect);
               Statement stmt = conn.createStatement()) {

            stmt.execute(dialect.pingQuery());
         }

         // Ensure TourDatabase loads the latest profile (important after editing settings on retry)
         TourDatabase.resetActiveProfile();

         // Server is reachable -> now initialize TourDatabase JPA/EntityManager
         try (EntityManager em = TourDatabase.getInstance().getEntityManager()) {
            if (em == null) {
               return "EntityManager could not be initialized"; //$NON-NLS-1$
            }
         }

         return null; // Success!

      } catch (final Exception e) {
         return e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
      }
   }

   private boolean checkFirstInstance() {

      try {

         // Bind to localhost only for security
         _serverSocket = new ServerSocket(PORT, 10, InetAddress.getByName(LOCALHOST));

         return true;

      } catch (final Exception e) {

         // Port is blocked; an instance is already running
         return false;
      }
   }

   private void notifyFirstInstance() {

      try (Socket socket = new Socket(LOCALHOST, PORT);
            PrintWriter out = new PrintWriter(socket.getOutputStream(), true)) {

         // send a message
         out.println(INSTANCE_MESSAGE_SET_FOCUS);

      } catch (final Exception e) {

         StatusUtil.logError("Could not contact the primary instance of MyTourbook on port: %d - %s" //$NON-NLS-1$
               .formatted(PORT, e.getMessage()));
      }
   }

   /**
    * Open pref page for database configuration
    */
   private void openDatabasePreferencesAtStartup() {

      final Shell shell = new Shell(UI.display);
      try {
         final PrefPageDatabase prefPage = new PrefPageDatabase();
         prefPage.setTitle("Database");
         prefPage.setStartupMode(true);

         final PreferenceNode node = new PreferenceNode(PrefPageDatabase.ID, prefPage);
         final PreferenceManager manager = new PreferenceManager();
         manager.addToRoot(node);

         final PreferenceDialog dialog = new PreferenceDialog(shell, manager);
         dialog.create();
         dialog.getShell().setText(Messages.App_Title + " - Database Settings");
         dialog.open();

      } finally {
         if (!shell.isDisposed()) {
            shell.dispose();
         }
      }
   }

   private int openExternalDbRecoveryDialog(final String errorDetails) {

      final Shell shell = new Shell(UI.display);
      try {

         final DbConnectionProfile profile = DbConnectionProfile.loadExternalFromPreferences();

         final String sqlServer = profile.getSummary();

         final MessageDialog dialog = new MessageDialog(
               shell,
               Messages.App_Title,
               null,
               "Could not connect to the configured external SQL database:\n\n%s\n\n%s".formatted(sqlServer, errorDetails),
               MessageDialog.ERROR,
               new String[] {
                     "&Retry Connecting",
                     "&Database Settings...",
                     "Use &Internal Database (H2)",
                     "&Exit"
               },
               0);

         return dialog.open();

      } finally {
         if (!shell.isDisposed()) {
            shell.dispose();
         }
      }
   }

   private void shutdownDatabaseWithUI() {

      if (TourDatabase.isExternalDatabase()) {
         return;
      }

      final Display display = UI.display;

      if (display == null || display.isDisposed()) {
         TourDatabase.closeDatabase();
         return;
      }

      final long startTime = System.nanoTime();

      final AtomicBoolean isDone = new AtomicBoolean(false);

      final AtomicReference<Shell> statusShell = new AtomicReference<>();
      final AtomicReference<Label> statusLabel = new AtomicReference<>();
      final AtomicReference<Runnable> elapsedUpdater = new AtomicReference<>();

      // Periodic updater that refreshes the elapsed seconds every 1000 ms
      elapsedUpdater.set(() -> {

         if (isDone.get() || display.isDisposed()) {
            return;
         }

         final Label label = statusLabel.get();
         if (label != null && !label.isDisposed()) {
            final long elapsedSeconds = (System.nanoTime() - startTime) / 1_000_000_000L;
            label.setText(Messages.App_Info_ShuttingDownH2Database.formatted(elapsedSeconds));
         }

         // Reschedule every 1 second until H2 finishes
         display.timerExec(1000, elapsedUpdater.get());
      });

      // 1. Only show the UI popup if H2 takes longer than 500 ms
      display.timerExec(500, () -> {

         if (isDone.get() || display.isDisposed()) {
            return;
         }

         final Shell shell = new Shell(display, SWT.ON_TOP | SWT.TITLE);
         shell.setText(Messages.App_Title);

         final GridLayout layout = new GridLayout(1, false);
         layout.marginWidth = 15;
         layout.marginHeight = 12;
         layout.verticalSpacing = 8;
         shell.setLayout(layout);

         final Label label = new Label(shell, SWT.NONE);
         label.setText(Messages.App_Info_ShuttingDownH2Database.formatted(0));
         label.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

         final ProgressBar progressBar = new ProgressBar(shell, SWT.INDETERMINATE);
         final GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
         gd.widthHint = 320;
         progressBar.setLayoutData(gd);

         shell.pack();

         // Center on primary monitor
         final Rectangle screenBounds = display.getPrimaryMonitor().getBounds();
         final Point shellSize = shell.getSize();
         shell.setLocation(
               screenBounds.x + (screenBounds.width - shellSize.x) / 2,
               screenBounds.y + (screenBounds.height - shellSize.y) / 2);

         shell.open();

         statusShell.set(shell);
         statusLabel.set(label);

         // Start the 1-second counter updates
         elapsedUpdater.get().run();
      });

      // 2. Run the synchronous H2 shutdown on a background thread
      final Thread shutdownThread = new Thread(() -> {
         try {
            TourDatabase.closeDatabase();
         } finally {
            isDone.set(true);
            if (!display.isDisposed()) {
               display.wake();
            }
         }
      }, "H2-Shutdown-UI-Waiter"); //$NON-NLS-1$

      shutdownThread.start();

      // 3. Keep the SWT UI responsive until H2 finishes
      while (!isDone.get() && !display.isDisposed()) {
         if (!display.readAndDispatch()) {
            display.sleep();
         }
      }

      // 4. Close the popup shell once H2 is completely done
      final Shell shell = statusShell.get();
      if (shell != null && !shell.isDisposed()) {
         shell.dispose();
      }
   }

   @Override
   public Object start(final IApplicationContext context) throws Exception {

      // ensure that the splash can display messages
      SplashManager.getInstance().open();

      if (IS_INSTANCE_CHECK) {

         // instance is checked

         // 1. Attempt to claim the port
         final boolean isFirstInstance = checkFirstInstance();

         if (isFirstInstance == false) {

            // show message to user on the second instance before closing
            final Shell shell = new Shell(UI.display);
            {
               MessageDialog.openInformation(shell,
                     Messages.App_Title,
                     Messages.App_Info_AnotherInstanceOfMyTourbookIsRunning);
            }
            shell.dispose();

            // this is a duplicate instance
            notifyFirstInstance();

            // exit immediately
            return IApplication.EXIT_OK;
         }

         // 2. Start the background listener for subsequent instances
         startInstanceListenerThread();
      }

      final Boolean isMigrated = MigrateDerbyToH2.isMigrated();

      if (isMigrated == null) {

         // this is a normal startup

      } else if (Boolean.TRUE.equals(isMigrated)) {

         // do a clean startup

         return IApplication.EXIT_RESTART;

      } else if (Boolean.FALSE.equals(isMigrated)) {

         // exit immediately -> there needs some user actions

         return IApplication.EXIT_OK;
      }

      if (_prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL) == false) {

         if (_prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_RUN_TOOL_COMPACT_H2)) {

            // prevent to do it a second time
            updatePrefStore(ITourbookPreferences.TOUR_DATABASE_IS_RUN_TOOL_COMPACT_H2, false);

            if (H2CompactDatabase.compactH2Database()) {

               // do a clean startup

               return IApplication.EXIT_RESTART;
            }
         }

         if (_prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_RUN_TOOL_CHECK_H2_CONSISTENCY)) {

            // prevent to do it a second time
            updatePrefStore(ITourbookPreferences.TOUR_DATABASE_IS_RUN_TOOL_CHECK_H2_CONSISTENCY, false);

            H2ConsistencyCheck.checkH2Consistency();
         }
      }

      try {

         final SplashManager splashInstance = SplashManager.getInstance();

         while (_prefStore.getBoolean(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL)) {

            // External DB is selected -> verify connection before creating workbench
            final String connectionError = checkExternalDatabaseConnection();

            if (connectionError == null) {
               // Connection succeeded -> proceed to normal workbench startup
               break;
            }

            // Hide splash so it doesn't cover the recovery or preference dialog
            splashInstance.close();

            final int choice = openExternalDbRecoveryDialog(connectionError);

            switch (choice) {

            case 0: // Retry Connection
               splashInstance.open();
               continue;

            case 1: // Open Database Settings...
               openDatabasePreferencesAtStartup();
               splashInstance.open();
               continue;

            case 2: // Switch to Internal Database (H2)
               updatePrefStore(ITourbookPreferences.TOUR_DATABASE_IS_EXTERNAL, false);
               TourDatabase.resetActiveProfile();
               splashInstance.open();
               break;

            case 3: // Exit MyTourbook
            default:
               return IApplication.EXIT_OK;
            }
         }

         // Normal Eclipse RCP startup sequence
         final int returnCode = PlatformUI.createAndRunWorkbench(UI.display, new ApplicationWorkbenchAdvisor());

         if (returnCode == PlatformUI.RETURN_RESTART) {
            return IApplication.EXIT_RESTART;
         }

         return IApplication.EXIT_OK;

      } finally {

         // 1. Close H2 (shows popup automatically if > 500 ms) while ServerSocket still blocks
         shutdownDatabaseWithUI();

         // 2. Now that tourbook.mv.db is flushed and tourbook.lock.db is deleted,
         //    it is safe to close the 2nd-instance ServerSocket.
         stopServerSocket();
      }
   }

   private void startInstanceListenerThread() {

      final String threadName = "MyTourbook 2nd Instance Listener Thread"; //$NON-NLS-1$

      final Thread listenerThread = new Thread(() -> {

         while (!_isAppShuttingDown && _serverSocket != null && !_serverSocket.isClosed()) {

            try ( /*
                   * Listens for a connection to be made to this socket and accepts it. The method
                   * blocks until a connection is made.
                   */
                  Socket clientSocket = _serverSocket.accept();

                  BufferedReader in = new BufferedReader(new InputStreamReader(clientSocket.getInputStream()))) {

               final String message = in.readLine();

               StatusUtil.logInfo("[%s] Connection detected from another MyTourbook instance on port %d with message: %s" //$NON-NLS-1$
                     .formatted(threadName, PORT, message));

               if (INSTANCE_MESSAGE_SET_FOCUS.equals(message)) {

                  // SWT commands must be executed on the UI thread
                  final Display display = PlatformUI.getWorkbench().getDisplay();

                  if (display != null && !display.isDisposed()) {

                     display.asyncExec(() -> {

                        if (display.isDisposed()) {
                           return;
                        }

                        /*
                         * Find MT shell
                         */
                        final Shell[] allShells = display.getShells();

                        for (final Shell shell : allShells) {

                           final String shellTitle = shell.getText();

                           if (shellTitle.contains("MyTourbook")) { //$NON-NLS-1$

                              if (shell.getMinimized()) {
                                 shell.setMinimized(false);
                              }

                              shell.forceActive(); // forces OS window focus
                              shell.setActive();

                              break;
                           }
                        }
                     });
                  }
               }

            } catch (final SocketException e) {

               if (_isAppShuttingDown || _serverSocket == null || _serverSocket.isClosed()) {
                  // Expected when stopServerSocket() closes the socket during shutdown
                  break;
               }

               StatusUtil.log(e);

            } catch (final IOException e) {

               // Loop ends if socket closes during shutdown

               StatusUtil.log("[%s] Exception".formatted(threadName), e); //$NON-NLS-1$
            }
         }

      }, threadName);

      listenerThread.setDaemon(true);
      listenerThread.start();
   }

   @Override
   public void stop() {

      if (PlatformUI.isWorkbenchRunning() == false) {
         return;
      }

      final IWorkbench workbench = PlatformUI.getWorkbench();
      if (workbench == null) {
         return;
      }

      final Display display = workbench.getDisplay();

      display.syncExec(() -> {

         if (!display.isDisposed()) {
            workbench.close();
         }
      });
   }

   private void stopServerSocket() {

      _isAppShuttingDown = true;

      if (_serverSocket != null && !_serverSocket.isClosed()) {

         try {

            _serverSocket.close();

         } catch (final IOException e) {

            StatusUtil.log("Exception when closing server socket".formatted(), e); //$NON-NLS-1$
         }
      }
   }

   private void updatePrefStore(final String textKey, final boolean value) {

      _prefStore.setValue(textKey, value);

      // force save pref store to file
      if (_prefStore instanceof final IPersistentPreferenceStore prefStoreWithSave) {
         try {
            prefStoreWithSave.save();
         } catch (final IOException e) {
            StatusUtil.log(e);
         }
      }
   }
}
