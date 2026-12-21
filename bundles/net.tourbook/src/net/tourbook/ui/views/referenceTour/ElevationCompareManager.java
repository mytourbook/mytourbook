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
package net.tourbook.ui.views.referenceTour;

import java.lang.reflect.InvocationTargetException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import net.tourbook.Messages;
import net.tourbook.application.PerspectiveFactoryCompareTours;
import net.tourbook.application.TourbookPlugin;
import net.tourbook.common.UI;
import net.tourbook.common.util.StatusUtil;
import net.tourbook.common.util.TreeViewerItem;
import net.tourbook.common.util.Util;
import net.tourbook.data.FlatGainLoss;
import net.tourbook.data.TourCompared;
import net.tourbook.data.TourData;
import net.tourbook.database.TourDatabase;
import net.tourbook.tour.TourManager;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.dialogs.ProgressMonitorDialog;
import org.eclipse.jface.operation.IRunnableWithProgress;
import org.eclipse.osgi.util.NLS;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.WorkbenchException;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityTransaction;

/**
 * The manages the elevation comparison between reference and all selected tours.
 */
public class ElevationCompareManager {

   private static final char            NL                                           = UI.NEW_LINE;

   private static final String          NUMBER_FORMAT_1F                             = "%.1f";                                        //$NON-NLS-1$

   public static final int              REF_TOUR_VIEW_LAYOUT_WITH_YEAR_CATEGORIES    = 0;
   public static final int              REF_TOUR_VIEW_LAYOUT_WITHOUT_YEAR_CATEGORIES = 10;

   private static final String          STATE_REFERENCE_TOUR_VIEW_LAYOUT             = "STATE_REFERENCE_TOUR_VIEW_LAYOUT";            //$NON-NLS-1$

   private static final IDialogSettings _state                                       = TourbookPlugin.getState("TourCompareManager"); //$NON-NLS-1$

   private static int                   _referenceTour_ViewLayout;

   //
   private static ArrayList<RefTourItem>                                  _allRefTourItems_FromLastCompare;
   private final static ArrayList<TVIElevationCompareResult_ComparedTour> _allComparedTourItems = new ArrayList<>();

   //
   private static ThreadPoolExecutor _compareTour_Executor;
   private static CountDownLatch     _countDownLatch;

   static {

      final ThreadFactory threadFactory = new ThreadFactory() {

         @Override
         public Thread newThread(final Runnable r) {

            final Thread thread = new Thread(r, "Comparing tours by elevation");//$NON-NLS-1$

            thread.setPriority(Thread.MIN_PRIORITY);
            thread.setDaemon(true);

            return thread;
         }
      };

      _compareTour_Executor = (ThreadPoolExecutor) Executors.newFixedThreadPool(Util.NUMBER_OF_PROCESSORS, threadFactory);
   }

   public static void clearCompareResult() {

      _allComparedTourItems.clear();

      if (_allRefTourItems_FromLastCompare != null) {
         _allRefTourItems_FromLastCompare.clear();
      }
   }

   /**
    * Compares all reference tours with all compare tours
    *
    * @param selectedRefTourItems
    * @param allComparedItems
    */
   public static void compareTours(final ArrayList<RefTourItem> selectedRefTourItems, final Object[] allComparedItems) {

      final int numComparedTours = allComparedItems.length;

      _allRefTourItems_FromLastCompare = selectedRefTourItems;

      _countDownLatch = new CountDownLatch(numComparedTours);

      try {

         final IRunnableWithProgress runnable = new IRunnableWithProgress() {

            @Override
            public void run(final IProgressMonitor monitor) throws InvocationTargetException, InterruptedException {

               final AtomicLong lastUpdateTime = new AtomicLong(System.currentTimeMillis());
               final AtomicInteger numWorkedTours = new AtomicInteger();
               final AtomicInteger numLastWorked = new AtomicInteger();

               monitor.beginTask(Messages.Elevation_Compare_Monitor_Task, numComparedTours);

               _allComparedTourItems.clear();

               // load all reference tour data
               final ArrayList<TourData> allRefTourData = new ArrayList<>();
               for (final RefTourItem refTourItem : _allRefTourItems_FromLastCompare) {
                  allRefTourData.add(TourManager.getInstance().getTourData(refTourItem.tourId));
               }

               // loop: all compared tours
               for (int itemIndex = 0; itemIndex < numComparedTours; itemIndex++) {

                  if (monitor.isCanceled()) {

                     // Count down only unsubmitted items so await() still waits for active workers
                     int numUnsubmitted = numComparedTours - itemIndex;
                     while (numUnsubmitted-- > 0) {
                        _countDownLatch.countDown();
                     }

                     break;
                  }

                  final Object comparedItem = allComparedItems[itemIndex];
                  final Long tourId;

                  if (comparedItem instanceof final TVIWizardCompareTour wizardTour) {

                     tourId = wizardTour.tourId;

                  } else if (comparedItem instanceof final Long id) {

                     tourId = id;

                  } else {

                     // ignore checked year/month
                     compareTours_15_UpdateMonitor(monitor, numWorkedTours, numLastWorked, lastUpdateTime, numComparedTours);
                     continue;
                  }

                  compareTours_10_Concurrent(
                        tourId,
                        allRefTourData,
                        monitor,
                        numWorkedTours,
                        numLastWorked,
                        lastUpdateTime,
                        numComparedTours);
               }

               // Wait inside the progress dialog thread (never on the SWT UI thread)
               _countDownLatch.await();
            }
         };

         new ProgressMonitorDialog(Display.getDefault().getActiveShell()).run(true, true, runnable);

         showCompareResults();

      } catch (final InvocationTargetException e) {

         final Throwable cause = e.getCause();
         StatusUtil.showStatus(cause != null ? cause : e);

      } catch (final InterruptedException e) {

         // User canceled the comparison; still show any results collected before cancellation
         while (_countDownLatch.getCount() > 0) {
            try {
               _countDownLatch.await();
            } catch (final InterruptedException ignored) {
               // Flag is cleared so next await() blocks until active workers finish
            }
         }

         showCompareResults();
      }
   }

   private static void compareTours_10_Concurrent(final Long tourId,
                                                  final ArrayList<TourData> allRefTourData,
                                                  final IProgressMonitor monitor,
                                                  final AtomicInteger numWorkedTours,
                                                  final AtomicInteger numLastWorked,
                                                  final AtomicLong lastUpdateTime,
                                                  final int numComparedTours) {

      boolean isSubmitted = false;

      try {

         _compareTour_Executor.submit(() -> {

            try {

               if (monitor.isCanceled()) {
                  return;
               }

               // load compared tour from the database
               final TourData compareTourData = TourManager.getInstance().getTourData(tourId);

               if (compareTourData != null
                     && compareTourData.timeSerie != null
                     && compareTourData.timeSerie.length > 0) {

                  // loop: all reference tours
                  for (int refTourIndex = 0; refTourIndex < _allRefTourItems_FromLastCompare.size(); refTourIndex++) {

                     if (monitor.isCanceled()) {
                        return;
                     }

                     final RefTourItem refTourItem = _allRefTourItems_FromLastCompare.get(refTourIndex);

                     // compare the tour
                     final TVIElevationCompareResult_ComparedTour compareResult = compareTours_OneTour(
                           refTourItem,
                           allRefTourData.get(refTourIndex),
                           compareTourData);

                     // ignore tours which could not be compared
                     if (compareResult.computedStartIndex != -1) {

                        compareResult.refTour = refTourItem;
                        compareResult.setComparedTourData(compareTourData);

                        _allComparedTourItems.add(compareResult);
                     }
                  }
               }

            } catch (final Exception e) {

               StatusUtil.log(e);

            } finally {

               compareTours_15_UpdateMonitor(monitor, numWorkedTours, numLastWorked, lastUpdateTime, numComparedTours);
            }
         });

         isSubmitted = true;

      } finally {

         if (!isSubmitted) {
            compareTours_15_UpdateMonitor(monitor, numWorkedTours, numLastWorked, lastUpdateTime, numComparedTours);
         }
      }
   }

   private static void compareTours_15_UpdateMonitor(final IProgressMonitor monitor,
                                                     final AtomicInteger numWorkedTours,
                                                     final AtomicInteger numLastWorked,
                                                     final AtomicLong lastUpdateTime,
                                                     final int numComparedTours) {

      final int tourCounter = numWorkedTours.incrementAndGet();

      monitor.worked(1);

      final long currentTime = System.currentTimeMillis();
      final long previousTime = lastUpdateTime.get();
      final long timeDiff = currentTime - previousTime;

      if (timeDiff > 200 || tourCounter == numComparedTours) {

         if (lastUpdateTime.compareAndSet(previousTime, currentTime)) {

            final int lastWorked = numLastWorked.getAndSet(tourCounter);
            final int numTourDiff = tourCounter - lastWorked;

            final String percentValue = String.format(NUMBER_FORMAT_1F, (float) tourCounter / numComparedTours * 100.0);

            // Compared tours {0} of {1} - {2} % - {3} Δ
            monitor.subTask(NLS.bind(Messages.Elevation_Compare_Monitor_SubTask,
                  new Object[] {
                        tourCounter,
                        numComparedTours,
                        percentValue,
                        numTourDiff,
                  }));
         }
      }

      _countDownLatch.countDown();
   }

   /**
    * @param refTourIndex
    *           Index into refTourContext and refToursData
    * @param compareTourData
    *           Tour data of the tour which will be compared
    * @param compareTourData2
    *
    * @return returns the start index for the ref tour in the compare tour
    */
   private static TVIElevationCompareResult_ComparedTour compareTours_OneTour(final RefTourItem refTour_Item,
                                                                              final TourData refTour_Data,
                                                                              final TourData compareTourData) {

      final TVIElevationCompareResult_ComparedTour compareResult = new TVIElevationCompareResult_ComparedTour();

      /*
       * normalize the compare tour
       */
      final TourDataNormalizer compareTourNormalizer = new TourDataNormalizer();
      final float[] compareTourDataDistance = compareTourData.getMetricDistanceSerie();
      final int[] compareTourDataTime = compareTourData.timeSerie;

      if (compareTourDataDistance == null || compareTourDataTime == null) {
         return compareResult;
      }

      final int numTourSlices = compareTourDataDistance.length;

      // normalize the tour which will be compared
      compareTourNormalizer.normalizeAltitude(compareTourData, 0, numTourSlices - 1);

      final float[] normCompDistances = compareTourNormalizer.getNormalizedDistance();
      final float[] normCompAltitudes = compareTourNormalizer.getNormalizedAltitude();

      if (normCompAltitudes == null || normCompDistances == null) {
         return compareResult;
      }

      final int numCompareSlices = normCompAltitudes.length;

      final float[] normCompAltiDiff = new float[numCompareSlices];

      /*
       * Reference tour item
       */
      final int refMeasureStartIndex = refTour_Item.startIndex;
      final int refMeasureEndIndex = refTour_Item.endIndex;

      // get the reference tour
      if (refTour_Data == null) {
         return compareResult;
      }

      // normalize the reference tour
      final TourDataNormalizer refTourNormalizer = new TourDataNormalizer();
      refTourNormalizer.normalizeAltitude(refTour_Data, refMeasureStartIndex, refMeasureEndIndex);

      final float[] normRefAltitudes = refTourNormalizer.getNormalizedAltitude();
      if (normRefAltitudes == null) {
         return compareResult;
      }

      float minAltiDiff = Float.MAX_VALUE;

      // start index of the reference tour in the compare tour
      int normCompareIndexStart = -1;

      final int compareLastIndex = numCompareSlices;

      for (int normCompareIndex = 0; normCompareIndex < numCompareSlices; normCompareIndex++) {

         float altitudeDiff = -1;

         // loop: all data in the reference tour
         for (int normRefIndex = 0; normRefIndex < normRefAltitudes.length; normRefIndex++) {

            final int compareRefIndex = normCompareIndex + normRefIndex;

            /*
             * make sure the ref index is not bigger than the compare index, this can happen
             * when the reference data exeed the compare data
             */
            if (compareRefIndex == compareLastIndex) {
               altitudeDiff = -1;
               break;
            }

            // get the altitude difference between the reference and the compared value
            altitudeDiff += Math.abs(normRefAltitudes[normRefIndex] - normCompAltitudes[compareRefIndex]);
         }

         // keep altitude difference
         normCompAltiDiff[normCompareIndex] = altitudeDiff;

         /*
          * find the lowest altitude difference, this will be the start point of the reference
          * tour in the compared tour
          */
         if (altitudeDiff < minAltiDiff && altitudeDiff != -1) {
            minAltiDiff = altitudeDiff;
            normCompareIndexStart = normCompareIndex;
         }
      }

      // exit if tour was not found
      if (normCompareIndexStart == -1) {
         return compareResult;
      }

      // get distance for the reference tour
      final float[] distanceSerie = refTour_Data.getMetricDistanceSerie();
      final float refDistance = distanceSerie[refMeasureEndIndex] - distanceSerie[refMeasureStartIndex];

      // get the start/end point in the compared tour
      final float compDistanceStart = normCompDistances[normCompareIndexStart];
      final float compDistanceEnd = compDistanceStart + refDistance;

      /*
       * get the start point in the compare tour
       */
      int compareStartIndex = 0;
      for (; compareStartIndex < numTourSlices; compareStartIndex++) {
         if (compareTourDataDistance[compareStartIndex] >= compDistanceStart) {
            break;
         }
      }

      /*
       * get the end point in the compare tour
       */
      int compareEndIndex = compareStartIndex;
      float oldDistance = compareTourDataDistance[compareEndIndex];
      for (; compareEndIndex < numTourSlices; compareEndIndex++) {
         if (compareTourDataDistance[compareEndIndex] >= compDistanceEnd) {
            break;
         }

         final float newDistance = compareTourDataDistance[compareEndIndex];

         if (oldDistance == newDistance) {} else {
            oldDistance = newDistance;
         }
      }
      compareEndIndex = Math.min(compareEndIndex, numTourSlices - 1);

      /*
       * Create data serie for altitude difference
       */
      final float[] normDistanceSerie = compareTourNormalizer.getNormalizedDistance();
      final float[] compAltiDif = new float[numTourSlices];

      final int maxNormIndex = normDistanceSerie.length - 1;
      int normIndex = 0;

      for (int compIndex = 0; compIndex < numTourSlices; compIndex++) {

         final float compDistance = compareTourDataDistance[compIndex];
         float normDistance = normDistanceSerie[normIndex];

         while (compDistance > normDistance && normIndex < maxNormIndex) {
            normDistance = normDistanceSerie[++normIndex];
         }

         compAltiDif[compIndex] = normCompAltiDiff[normIndex];
      }
      compareResult.altitudeDiffSerie = compAltiDif;

      // create the compare result
      compareResult.minAltitudeDiff = minAltiDiff;

      compareResult.computedStartIndex = compareStartIndex;
      compareResult.computedEndIndex = compareEndIndex;

      final int normIndexDiff = (int) (refDistance / TourDataNormalizer.NORMALIZED_DISTANCE);
      compareResult.normalizedStartIndex = normCompareIndexStart;
      compareResult.normalizedEndIndex = normCompareIndexStart + normIndexDiff;

      final float compareDistance = compareTourDataDistance[compareEndIndex] - compareTourDataDistance[compareStartIndex];
      final int elapsedTime = compareTourDataTime[compareEndIndex] - compareTourDataTime[compareStartIndex];
      final int movingTime = Math.max(0, elapsedTime - compareTourData.getBreakTime(compareStartIndex, compareEndIndex));

      float elevationGain = 0;
      float elevationLoss = 0;

      final FlatGainLoss elevationGainLoss = compareTourData.computeAltitudeUpDown(compareStartIndex, compareEndIndex);
      if (elevationGainLoss != null) {

         elevationGain = elevationGainLoss.elevationGain / UI.UNIT_VALUE_ELEVATION;
         elevationLoss = elevationGainLoss.elevationLoss / UI.UNIT_VALUE_ELEVATION;
      }

      compareResult.compareMovingTime = movingTime;
      compareResult.compareElapsedTime = elapsedTime;
      compareResult.compareDistance = compareDistance;
      compareResult.avgAltimeter = getAvgAltimeter(compareTourData, compareStartIndex, compareEndIndex);

      compareResult.compareSpeed = compareDistance / movingTime * 3.6f;
      compareResult.comparePace = compareDistance == 0
            ? 0
            : movingTime * 1000 / compareDistance;

      compareResult.elevationGain = elevationGain;
      compareResult.elevationLoss = elevationLoss;

      compareResult.timeInterval = compareTourData.getDeviceTimeInterval();

      return compareResult;
   }

   /**
    * @param refId
    *
    * @return Returns a {@link TVIRefTour_RefTourItem} for the refId or <code>null</code> when not
    *         available
    */
   public static TVIRefTour_RefTourItem createCatalogRefItem(final Long refId) {

      // create "dummy" root item that the year statistic works also for ref tours from the compare result view
      final TVIRefTour_RootItem refTour_RootItem = new TVIRefTour_RootItem();

      // get ref item which are children of the root item
      for (final TreeViewerItem treeItem : refTour_RootItem.getFetchedChildren()) {

         if (treeItem instanceof TVIRefTour_RefTourItem) {

            final TVIRefTour_RefTourItem refTourItem = (TVIRefTour_RefTourItem) treeItem;

            if (refTourItem.refId == refId) {

               return refTourItem;
            }
         }
      }

      return null;
   }

   /**
    * @param modifiedTours
    *
    * @return Returns an expression to select tour id's in the WHERE clause
    */
   private static String createRefId_IN(final ArrayList<Long> allSelectedRefTourIds) {

      if (allSelectedRefTourIds.isEmpty()) {
         return UI.EMPTY_STRING;
      }

      final StringBuilder sb = new StringBuilder();
      boolean isFirst = true;

      for (final Long refTourId : allSelectedRefTourIds) {

         if (isFirst) {
            isFirst = false;
         } else {
            sb.append(',');
         }

         sb.append(Long.toString(refTourId));
      }

      return sb.toString();
   }

   /**
    * Create {@link RefTourItem}'s for all provided ref tour id's
    *
    * @param allRefTourIds
    *
    * @return
    */
   static ArrayList<RefTourItem> createRefTourItems(final ArrayList<Long> allRefTourIds) {

      final ArrayList<RefTourItem> allSelectedRefTourItems = new ArrayList<>();

      final String refId_IN = createRefId_IN(allRefTourIds);

      final String sql = UI.EMPTY_STRING

            + "SELECT" + NL //                                       //$NON-NLS-1$

            + " refId," + NL //                                   1  //$NON-NLS-1$
            + " TourData_tourId," + NL //                         2  //$NON-NLS-1$

            + " label," + NL //                                   3  //$NON-NLS-1$
            + " startIndex," + NL //                              4  //$NON-NLS-1$
            + " endIndex" + NL //                                 5  //$NON-NLS-1$

            + " FROM " + TourDatabase.TABLE_TOUR_REFERENCE + NL //   //$NON-NLS-1$

            + " WHERE refId IN (" + refId_IN + " )" + NL //          //$NON-NLS-1$ //$NON-NLS-2$

            + " ORDER BY label" + NL //                              //$NON-NLS-1$
      ;

      try (Connection conn = TourDatabase.getInstance().getConnection()) {

         final PreparedStatement statement = conn.prepareStatement(sql);
         final ResultSet result = statement.executeQuery();

         while (result.next()) {

            final RefTourItem refItem = new RefTourItem();

            refItem.refId = result.getLong(1);
            refItem.tourId = result.getLong(2);

            refItem.label = result.getString(3);
            refItem.startIndex = result.getInt(4);
            refItem.endIndex = result.getInt(5);

            allSelectedRefTourItems.add(refItem);
         }

      } catch (final SQLException e) {
         net.tourbook.ui.UI.showSQLException(e);
      }

      return allSelectedRefTourItems;
   }

   private static float getAvgAltimeter(final TourData tourData, final int compareStartIndex, final int compareEndIndex) {

      final float[] altimeterSerie = tourData.getAltimeterSerie();

      return tourData.computeAvg_FromValues(altimeterSerie, compareStartIndex, compareEndIndex);
   }

   /**
    * @return Returns the reference tours which has been compared
    */
   public static ArrayList<RefTourItem> getComparedReferenceTours() {

      return _allRefTourItems_FromLastCompare;
   }

   /**
    * @return Returns the compare result with all compared tours
    */
   public static TVIElevationCompareResult_ComparedTour[] getComparedTours() {

      return _allComparedTourItems.toArray(new TVIElevationCompareResult_ComparedTour[_allComparedTourItems.size()]);
   }

   /**
    * @param refId
    *           Reference Id
    *
    * @return Returns all compared tours for the reference tour with the <code>refId</code> which
    *         are saved in the database
    */
   public static HashMap<Long, StoredComparedTour> getComparedToursFromDb(final long refId) {

      final HashMap<Long, StoredComparedTour> storedComparedTours = new HashMap<>();

      final String sql = UI.EMPTY_STRING

            + "SELECT" + NL //                                       //$NON-NLS-1$

            + " tourId," + NL //                                  1  //$NON-NLS-1$
            + " comparedId," + NL //                              2  //$NON-NLS-1$
            + " startIndex," + NL //                              3  //$NON-NLS-1$
            + " endIndex," + NL //                                4  //$NON-NLS-1$
            + " tourSpeed," + NL //                               5  //$NON-NLS-1$
            + " tourPace" + NL //                                 6  //$NON-NLS-1$

            + " FROM " + TourDatabase.TABLE_TOUR_COMPARED + NL //    //$NON-NLS-1$
            + " WHERE refTourId=?" + NL //                           //$NON-NLS-1$
      ;

      try (Connection conn = TourDatabase.getInstance().getConnection()) {

         final PreparedStatement statement = conn.prepareStatement(sql);
         statement.setLong(1, refId);

         final ResultSet result = statement.executeQuery();
         while (result.next()) {

            final StoredComparedTour storedComparedTour = new StoredComparedTour();

            final long dbTourId;

            storedComparedTour.tourId = dbTourId = result.getLong(1);
            storedComparedTour.comparedId = result.getLong(2);
            storedComparedTour.startIndex = result.getInt(3);
            storedComparedTour.endIndex = result.getInt(4);
            storedComparedTour.tourSpeed = result.getFloat(5);
            storedComparedTour.tourPace = result.getFloat(6);

            storedComparedTours.put(dbTourId, storedComparedTour);
         }

      } catch (final SQLException e) {
         net.tourbook.ui.UI.showSQLException(e);
      }

      return storedComparedTours;
   }

   public static int getReferenceTour_ViewLayout() {
      return _referenceTour_ViewLayout;
   }

   /**
    * @param isNextTour
    *           When <code>true</code> then navigate to the next tour, when <code>false</code>
    *           then navigate to the previous tour.
    *
    * @return Returns the navigated tour or <code>null</code> when there is no next/previous tour.
    */
   static Object navigateTour(final boolean isNextTour) {

      Object navigatedTour = null;

      final IWorkbenchPage activePage = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();

      /*
       * Firstly navigate in the compare result view when view is available
       */
      final IViewPart comparedTours = activePage.findView(ElevationCompareResultView.ID);

      if (comparedTours instanceof ElevationCompareResultView) {

         navigatedTour = ((ElevationCompareResultView) comparedTours).navigateTour(isNextTour);
      }

      /*
       * Secondly navigate in the reference timeline view when view is available
       */
      if (navigatedTour == null) {

         final IViewPart yearStatView = activePage.findView(ReferenceTimelineView.ID);

         if (yearStatView instanceof ReferenceTimelineView) {

            navigatedTour = ((ReferenceTimelineView) yearStatView).navigateTour(isNextTour);
         }
      }

      return navigatedTour;
   }

   /**
    * Removes a compared tour from the database
    *
    * @param compTourItem
    */
   static boolean removeComparedTourFromDb(final Long compId) {

      boolean returnResult = false;

      final EntityManager em = TourDatabase.getInstance().getEntityManager();
      final EntityTransaction ts = em.getTransaction();

      try {
         final TourCompared compTour = em.find(TourCompared.class, compId);

         if (compTour != null) {
            ts.begin();
            em.remove(compTour);
            ts.commit();
         }

      } catch (final Exception e) {
         e.printStackTrace();
      } finally {
         if (ts.isActive()) {
            ts.rollback();
         } else {
            returnResult = true;
         }
         em.close();
      }

      return returnResult;
   }

   public static void restoreState() {

      _referenceTour_ViewLayout = Util.getStateInt(_state, STATE_REFERENCE_TOUR_VIEW_LAYOUT, REF_TOUR_VIEW_LAYOUT_WITH_YEAR_CATEGORIES);
   }

   /**
    * Saves the {@link TVIElevationCompareResult_ComparedTour} item and updates the item with the
    * saved data
    *
    * @param comparedTour_UIItem
    * @param em
    * @param ts
    */
   public static void saveComparedTourItem(final TVIElevationCompareResult_ComparedTour comparedTour_UIItem,
                                           final EntityManager em,
                                           final EntityTransaction ts) {

// SET_FORMATTING_OFF

      final TourData tourData          = comparedTour_UIItem.getComparedTourData();
      final int startIndex             = comparedTour_UIItem.computedStartIndex;
      final int endIndex               = comparedTour_UIItem.computedEndIndex;

      final float avgAltimeter         = tourData.computeAvg_FromValues(tourData.getAltimeterSerie(), startIndex, endIndex);
      final float avgPulse             = tourData.computeAvg_PulseSegment(startIndex, endIndex);
      final float maxPulse             = tourData.computeMax_FromValues(tourData.getPulse_SmoothedSerie(), startIndex, endIndex);
      final int tourDeviceTime_Elapsed = TourManager.computeTourDeviceTime_Elapsed(tourData, startIndex, endIndex);
      final float speed                = TourManager.computeTourSpeed(tourData, startIndex, endIndex);
      final float pace                 = TourManager.computeTourPace(tourData, startIndex, endIndex);

// SET_FORMATTING_ON

      final TourCompared comparedTour = new TourCompared();

      comparedTour.setStartIndex(startIndex);
      comparedTour.setEndIndex(endIndex);
      comparedTour.setTourId(tourData.getTourId());
      comparedTour.setRefTourId(comparedTour_UIItem.refTour.refId);

      comparedTour.setTourDate(tourData.getTourStartTimeMS());
      comparedTour.setStartYear(tourData.getTourStartTime().getYear());

      comparedTour.setAvgAltimeter(avgAltimeter);
      comparedTour.setAvgPulse(avgPulse);
      comparedTour.setMaxPulse(maxPulse);
      comparedTour.setTourDeviceTime_Elapsed(tourDeviceTime_Elapsed);
      comparedTour.setTourSpeed(speed);
      comparedTour.setTourPace(pace);

      // persist entity
      ts.begin();
      em.persist(comparedTour);
      ts.commit();

      // updata saved data
      comparedTour_UIItem.compareId = comparedTour.getComparedId();
      comparedTour_UIItem.savedStartIndex = startIndex;
      comparedTour_UIItem.savedEndIndex = endIndex;

      comparedTour_UIItem.savedElapsedTime = tourDeviceTime_Elapsed;

      comparedTour_UIItem.savedSpeed = speed;
      comparedTour_UIItem.savedPace = pace;
   }

   public static void saveState() {

      _state.put(STATE_REFERENCE_TOUR_VIEW_LAYOUT, _referenceTour_ViewLayout);
   }

   public static void setReferenceTour_ViewLayout(final int refTourViewLayout) {

      _referenceTour_ViewLayout = refTourViewLayout;
   }

   private static void showCompareResults() {

      Display.getDefault().asyncExec(() -> {

         final IWorkbench workbench = PlatformUI.getWorkbench();
         final IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();

         if (window != null) {

            try {

               // show compare result perspective
               workbench.showPerspective(PerspectiveFactoryCompareTours.PERSPECTIVE_ID, window);

               final ElevationCompareResultView view = (ElevationCompareResultView) Util.showView(
                     ElevationCompareResultView.ID,
                     true);

               if (view != null) {
                  view.updateViewer();
               }

            } catch (final WorkbenchException e) {
               StatusUtil.log(e);
            }
         }
      });
   }
}
