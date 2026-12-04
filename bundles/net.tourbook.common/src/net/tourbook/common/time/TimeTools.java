/*******************************************************************************
 * Copyright (C) 2005, 2025 Wolfgang Schramm and Contributors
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
package net.tourbook.common.time;

import static java.time.temporal.ChronoField.DAY_OF_WEEK;

import com.skedgo.converter.TimezoneMapper;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.Year;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.chrono.IsoChronology;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.time.temporal.ChronoField;
import java.time.temporal.ValueRange;
import java.time.temporal.WeekFields;
import java.time.zone.ZoneRules;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import net.tourbook.common.CommonActivator;
import net.tourbook.common.Messages;
import net.tourbook.common.UI;
import net.tourbook.common.preferences.ICommonPreferences;

import org.eclipse.collections.impl.map.mutable.primitive.IntObjectHashMap;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.osgi.util.NLS;
import org.joda.time.Period;
import org.joda.time.format.PeriodFormatter;
import org.joda.time.format.PeriodFormatterBuilder;
import org.shredzone.commons.suncalc.SunTimes;

public class TimeTools {

   private static final String                   YEAR_Y                = "y";                                  //$NON-NLS-1$
   private static final String                   YEAR_YY               = "yy";                                 //$NON-NLS-1$
   private static final String                   YEAR_YYY              = "yyy";                                //$NON-NLS-1$
   private static final String                   YEAR_YYYY             = "yyyy";                               //$NON-NLS-1$
   private static final String                   ZERO_0                = ":0";                                 //$NON-NLS-1$
   private static final String                   ZERO_00_00            = "+00:00";                             //$NON-NLS-1$
   private static final String                   ZERO_00_00_DEFAULT    = "*";                                  //$NON-NLS-1$

   /**
    * Cached time zone labels.
    */
   private static final IntObjectHashMap<String> _timeZoneOffsetLabels = new IntObjectHashMap<>();

   /** Minutes per hour */
   private static final int                      MINUTES_PER_HOUR      = 60;

   /** Seconds per minute */
   private static final int                      SECONDS_PER_MINUTE    = 60;

   /** Seconds per hour */
   private static final int                      SECONDS_PER_HOUR      = SECONDS_PER_MINUTE * MINUTES_PER_HOUR;

   /**
    * Number of seconds for one day
    */
   public static final int                       DAY_SECONDS           = 86400;

   /**
    * Number of milliseconds for one day
    */
   public static final int                       DAY_MILLISECONDS      = DAY_SECONDS * 1000;

   private static final PeriodFormatter          DURATION_FORMATTER;

   public static final ZoneId                    UTC                   = ZoneId.of("UTC");                     //$NON-NLS-1$

   /**
    * Calendar week which is defined in the preferences and applied in the whole app.
    */
   public static WeekFields                      calendarWeek;

   /**
    * Contains the short weekday strings. For example: "S", "M", etc.
    */
   public static String[]                        weekDays_Narrow;

   /**
    * Contains the weekday with 2 letters. For example: "Su", "Mo", etc.
    */
   public static String[]                        weekDays_TwoLetter;

   /**
    * Contains the short weekday strings. For example: "Sun", "Mon", etc.
    */
   public static String[]                        weekDays_Short;

   /**
    * Contains the full text, typically the full description. For example, day-of-week Monday might
    * output "Monday".
    */
   public static String[]                        weekDays_Full;

   /**
    * Contains the full text of a month
    */
   public static String[]                        month_Full;

// SET_FORMATTING_OFF

   public static final DateTimeFormatter   Formatter_Date_NoYear;
   public static final DateTimeFormatter   Formatter_Date_S;
   public static final DateTimeFormatter   Formatter_Date_M             = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM);
   public static final DateTimeFormatter   Formatter_Date_L             = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG);
   public static final DateTimeFormatter   Formatter_Date_F             = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL);

   public static final DateTimeFormatter   Formatter_Time_S             = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT);
   public static final DateTimeFormatter   Formatter_Time_M             = DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM);
   public static final DateTimeFormatter   Formatter_Time_F             = DateTimeFormatter.ofLocalizedTime(FormatStyle.FULL);

   public static final DateTimeFormatter   Formatter_DateTime_S;
   public static final DateTimeFormatter   Formatter_DateTime_SM;
   public static final DateTimeFormatter   Formatter_DateTime_M         = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM);
   public static final DateTimeFormatter   Formatter_DateTime_MS        = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT);
   public static final DateTimeFormatter   Formatter_DateTime_ML        = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.LONG);
   public static final DateTimeFormatter   Formatter_DateTime_LL        = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG,   FormatStyle.LONG);
   public static final DateTimeFormatter   Formatter_DateTime_F         = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.FULL);
   public static final DateTimeFormatter   Formatter_DateTime_FL        = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.FULL,   FormatStyle.LONG);

   public static final DateTimeFormatter   Formatter_FileName           = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");    //$NON-NLS-1$

   public static final DateTimeFormatter   Formatter_Day                = DateTimeFormatter.ofPattern("d");                      //$NON-NLS-1$
   public static final DateTimeFormatter   Formatter_DayMonth           = DateTimeFormatter.ofPattern("d MMM");                  //$NON-NLS-1$
   public static final DateTimeFormatter   Formatter_DayMonthYear       = DateTimeFormatter.ofPattern("d MMM uu");               //$NON-NLS-1$
   public static final DateTimeFormatter   Formatter_Month              = DateTimeFormatter.ofPattern("MMM");                    //$NON-NLS-1$
   public static final DateTimeFormatter   Formatter_Month_Full         = DateTimeFormatter.ofPattern("MMMM");                   //$NON-NLS-1$
   public static final DateTimeFormatter   Formatter_Week_Month         = DateTimeFormatter.ofPattern("dd MMM");                 //$NON-NLS-1$
   public static final DateTimeFormatter   Formatter_Weekday            = DateTimeFormatter.ofPattern("E");                      //$NON-NLS-1$
   public static final DateTimeFormatter   Formatter_Weekday_L          = DateTimeFormatter.ofPattern("EEEE");                   //$NON-NLS-1$
   public static final DateTimeFormatter   Formatter_YearMonthDay       = DateTimeFormatter.ofPattern("yyyy-MM-dd");             //$NON-NLS-1$
   public static final DateTimeFormatter   Formatter_DayTimeSecondsAmPm = DateTimeFormatter.ofPattern("h:mm:ss a");              //$NON-NLS-1$

   public static final DateTimeFormatter  Formatter_Time_ISO;

// SET_FORMATTING_ON

   private static final IPreferenceStore  _prefStoreCommon     = CommonActivator.getPrefStore();

   private static ArrayList<TimeZoneData> _allSortedTimeZones;

   /**
    * Default time zone ID which is set in the preferences.
    */
   private static ZoneId                  _defaultTimeZoneId;

   /**
    * The date must not be in the first or last week of the year.
    */
   private static LocalDate               _dateToGetNumOfWeeks = LocalDate.of(2000, 5, 5);

   private static final Object            TIME_ZONE_LOCK       = new Object();

   public static final long               MAX_TIME_IN_EPOCH_MILLI;

   static {

      MAX_TIME_IN_EPOCH_MILLI = TimeTools.toEpochMilli(LocalDateTime.of(9999, 12, 31, 23, 59, 59));

      /**
       * Force 4 year digits, for some locales e.g. german the short formatting for a year has 2
       * digits
       * <p>
       * Source:
       * https://stackoverflow.com/questions/40813476/force-4-digit-year-in-localized-strings-generated-from-datetimeformatter-ofloca#answer-40870943
       */
      final Locale defaultLocale = Locale.getDefault();

      String shortDatePattern = DateTimeFormatterBuilder.getLocalizedDateTimePattern(
            FormatStyle.SHORT, //      date
            null, //                   time
            IsoChronology.INSTANCE,
            defaultLocale);

      String shortDatePatternNoYear = DateTimeFormatterBuilder.getLocalizedDateTimePattern(
            FormatStyle.SHORT, //      date
            null, //                   time
            IsoChronology.INSTANCE,
            defaultLocale);

      String shortDateTimePattern = DateTimeFormatterBuilder.getLocalizedDateTimePattern(
            FormatStyle.SHORT, //      date
            FormatStyle.SHORT, //      time
            IsoChronology.INSTANCE,
            defaultLocale);

      String shortDateMediumTimePattern = DateTimeFormatterBuilder.getLocalizedDateTimePattern(
            FormatStyle.SHORT, //      date
            FormatStyle.MEDIUM, //     time
            IsoChronology.INSTANCE,
            defaultLocale);

      if (shortDatePattern.contains(YEAR_YY) && shortDatePattern.contains(YEAR_YYY) == false) {
         shortDatePattern = shortDatePattern.replace(YEAR_YY, YEAR_YYYY);
      }

      if (shortDateTimePattern.contains(YEAR_YY) && shortDateTimePattern.contains(YEAR_YYY) == false) {
         shortDateTimePattern = shortDateTimePattern.replace(YEAR_YY, YEAR_YYYY);
      }

      if (shortDateMediumTimePattern.contains(YEAR_YY) && shortDateMediumTimePattern.contains(YEAR_YYY) == false) {
         shortDateMediumTimePattern = shortDateMediumTimePattern.replace(YEAR_YY, YEAR_YYYY);
      }

      shortDatePatternNoYear = shortDatePatternNoYear.replace(YEAR_Y, UI.EMPTY_STRING);
      shortDatePatternNoYear = shortDatePatternNoYear.replace(YEAR_YY, UI.EMPTY_STRING);
      shortDatePatternNoYear = shortDatePatternNoYear.replace(YEAR_YYY, UI.EMPTY_STRING);
      shortDatePatternNoYear = shortDatePatternNoYear.replace(YEAR_YYYY, UI.EMPTY_STRING);

      // remove trailing slash /
      if (shortDatePatternNoYear.endsWith(UI.SLASH)) {
         shortDatePatternNoYear = shortDatePatternNoYear.subSequence(0, shortDatePatternNoYear.length() - 1).toString();
      }

// SET_FORMATTING_OFF

      Formatter_Date_S        = DateTimeFormatter.ofPattern(shortDatePattern,             defaultLocale);
      Formatter_DateTime_S    = DateTimeFormatter.ofPattern(shortDateTimePattern,         defaultLocale);
      Formatter_DateTime_SM   = DateTimeFormatter.ofPattern(shortDateMediumTimePattern,   defaultLocale);
      Formatter_Date_NoYear   = DateTimeFormatter.ofPattern(shortDatePatternNoYear,       defaultLocale);

// SET_FORMATTING_ON

      Formatter_Time_ISO = new DateTimeFormatterBuilder()

            .appendValue(ChronoField.HOUR_OF_DAY, 2)
            .appendLiteral(':')

            .appendValue(ChronoField.MINUTE_OF_HOUR, 2)
            .appendLiteral(':')

            .appendValue(ChronoField.SECOND_OF_MINUTE, 2)
            .toFormatter();

      DURATION_FORMATTER = new PeriodFormatterBuilder()

            .appendHours()
            .appendSuffix(Messages.Period_Format_Hour_Short, Messages.Period_Format_Hour_Short)

            .appendMinutes()
            .appendSuffix(Messages.Period_Format_Minute_Short, Messages.Period_Format_Minute_Short)

            .toFormatter();

      _defaultTimeZoneId = ZoneId.of(_prefStoreCommon.getString(ICommonPreferences.TIME_ZONE_LOCAL_ID));

      /*
       * Set calendar week
       */
      final int firstDayOfWeek = _prefStoreCommon.getInt(ICommonPreferences.CALENDAR_WEEK_FIRST_DAY_OF_WEEK);
      final int minDaysInFirstWeek = _prefStoreCommon.getInt(ICommonPreferences.CALENDAR_WEEK_MIN_DAYS_IN_FIRST_WEEK);

      setCalendarWeek(firstDayOfWeek, minDaysInFirstWeek);

      month_Full = new String[] {

            Formatter_Month_Full.format(Month.JANUARY),
            Formatter_Month_Full.format(Month.FEBRUARY),
            Formatter_Month_Full.format(Month.MARCH),
            Formatter_Month_Full.format(Month.APRIL),
            Formatter_Month_Full.format(Month.MAY),
            Formatter_Month_Full.format(Month.JUNE),
            Formatter_Month_Full.format(Month.JULY),
            Formatter_Month_Full.format(Month.AUGUST),
            Formatter_Month_Full.format(Month.SEPTEMBER),
            Formatter_Month_Full.format(Month.OCTOBER),
            Formatter_Month_Full.format(Month.NOVEMBER),
            Formatter_Month_Full.format(Month.DECEMBER)
      };

      /*
       * Create week day names. Found no better solution, the old API contained
       * "DateFormatSymbols.getInstance().getShortWeekdays()"
       */
      final DateTimeFormatter weekDayFormatter_Narrow = new DateTimeFormatterBuilder()
            .appendText(DAY_OF_WEEK, TextStyle.NARROW)
            .toFormatter();

      final DateTimeFormatter weekDayFormatter_Short = new DateTimeFormatterBuilder()
            .appendText(DAY_OF_WEEK, TextStyle.SHORT)
            .toFormatter();

      final DateTimeFormatter weekDayFormatter_Full = new DateTimeFormatterBuilder()
            .appendText(DAY_OF_WEEK, TextStyle.FULL)
            .toFormatter();

      weekDays_Narrow = new String[] {

            weekDayFormatter_Narrow.format(DayOfWeek.MONDAY),
            weekDayFormatter_Narrow.format(DayOfWeek.TUESDAY),
            weekDayFormatter_Narrow.format(DayOfWeek.WEDNESDAY),
            weekDayFormatter_Narrow.format(DayOfWeek.THURSDAY),
            weekDayFormatter_Narrow.format(DayOfWeek.FRIDAY),
            weekDayFormatter_Narrow.format(DayOfWeek.SATURDAY),
            weekDayFormatter_Narrow.format(DayOfWeek.SUNDAY) //
      };

// SET_FORMATTING_OFF

      weekDays_TwoLetter = new String[] {

            weekDayFormatter_Full.format(DayOfWeek.MONDAY)     .substring(0, 2),
            weekDayFormatter_Full.format(DayOfWeek.TUESDAY)    .substring(0, 2),
            weekDayFormatter_Full.format(DayOfWeek.WEDNESDAY)  .substring(0, 2),
            weekDayFormatter_Full.format(DayOfWeek.THURSDAY)   .substring(0, 2),
            weekDayFormatter_Full.format(DayOfWeek.FRIDAY)     .substring(0, 2),
            weekDayFormatter_Full.format(DayOfWeek.SATURDAY)   .substring(0, 2),
            weekDayFormatter_Full.format(DayOfWeek.SUNDAY)     .substring(0, 2) //
      };

// SET_FORMATTING_ON

      weekDays_Short = new String[] {

            weekDayFormatter_Short.format(DayOfWeek.MONDAY),
            weekDayFormatter_Short.format(DayOfWeek.TUESDAY),
            weekDayFormatter_Short.format(DayOfWeek.WEDNESDAY),
            weekDayFormatter_Short.format(DayOfWeek.THURSDAY),
            weekDayFormatter_Short.format(DayOfWeek.FRIDAY),
            weekDayFormatter_Short.format(DayOfWeek.SATURDAY),
            weekDayFormatter_Short.format(DayOfWeek.SUNDAY) //
      };

      weekDays_Full = new String[] {

            weekDayFormatter_Full.format(DayOfWeek.MONDAY),
            weekDayFormatter_Full.format(DayOfWeek.TUESDAY),
            weekDayFormatter_Full.format(DayOfWeek.WEDNESDAY),
            weekDayFormatter_Full.format(DayOfWeek.THURSDAY),
            weekDayFormatter_Full.format(DayOfWeek.FRIDAY),
            weekDayFormatter_Full.format(DayOfWeek.SATURDAY),
            weekDayFormatter_Full.format(DayOfWeek.SUNDAY) //
      };
   }

   private TimeTools() {}

   /**
    * Creates a {@link ZonedDateTime} from the number: YYYYMMDDhhmmss
    *
    * @param yyyymmddhhmmss
    *
    * @return
    */
   public static ZonedDateTime createDateTimeFromYMDhms(final long yyyymmddhhmmss) {

      final int year = (int) (yyyymmddhhmmss / 10_000_000_000L) % 10000;
      final int month = (int) (yyyymmddhhmmss / 100_000_000L) % 100;
      final int day = (int) (yyyymmddhhmmss / 1_000_000L) % 100;
      final int hour = (int) (yyyymmddhhmmss / 10_000L) % 100;
      final int minute = (int) (yyyymmddhhmmss / 100 % 100);
      final int second = (int) (yyyymmddhhmmss % 100);

      return ZonedDateTime.of(year, month, day, hour, minute, second, 0, getDefaultTimeZone());
   }

   /**
    * @return Returns a long value for the current date/time in the YYYYMMDDhhmmss format
    */
   public static long createdNowAsYMDhms() {

      return createYMDhms_From_DateTime(ZonedDateTime.now());
   }

   private static SunTimes createSunTimes(final ZonedDateTime zonedDateTime, final double latitude, final double longitude) {

      // Because giving a date with a specific hour could result into getting the
      // sunset of the previous day,
      // we adjust the date to the beginning of the day

      final SunTimes times = SunTimes.compute()
            .on(zonedDateTime.getYear(), zonedDateTime.getMonthValue(), zonedDateTime.getDayOfMonth())
            .timezone(zonedDateTime.getZone())
            .at(latitude, longitude)
            .execute();
      return times;
   }

   /**
    * Creates a tour date time with the tour time zone.
    *
    * @param epochMilli
    *           The number of milliseconds from 1970-01-01T00:00:00Z
    * @param dbTimeZoneId
    *           Time zone ID or <code>null</code> when the time zone ID is not defined, then the
    *           local time zone is used.
    *
    * @return
    */
   public static TourDateTime createTourDateTime(final long epochMilli, final String dbTimeZoneId) {

      final Instant tourStartInstant = Instant.ofEpochMilli(epochMilli);

      final boolean isDefaultZone = dbTimeZoneId == null;
      final boolean isTourTimeZone = dbTimeZoneId != null;

      final ZoneId zoneId = isDefaultZone
            ? _defaultTimeZoneId
            : ZoneId.of(dbTimeZoneId);

      ZonedDateTime tourZonedDateTime;
      String timeZoneOffsetLabel = null;

      if (isTourTimeZone) {

         // use tour time zone

         tourZonedDateTime = ZonedDateTime.ofInstant(tourStartInstant, zoneId);

         final ZonedDateTime tourDateTimeWithDefaultZoneId = tourZonedDateTime.withZoneSameInstant(_defaultTimeZoneId);

         final int tourOffset = tourZonedDateTime.getOffset().getTotalSeconds();
         final int defaultOffset = tourDateTimeWithDefaultZoneId.getOffset().getTotalSeconds();

         final int offsetDiff = tourOffset - defaultOffset;
         timeZoneOffsetLabel = printOffset(offsetDiff, isDefaultZone);

      } else {

         tourZonedDateTime = ZonedDateTime.ofInstant(tourStartInstant, zoneId);

         timeZoneOffsetLabel = printOffset(0, true);
      }

      final int weekDayIndex = tourZonedDateTime.getDayOfWeek().getValue()
            // use an offset to have the index in the week array
            - 1;

      return new TourDateTime(tourZonedDateTime, timeZoneOffsetLabel, weekDays_Short[weekDayIndex]);
   }

   /**
    * @return Returns a long value for the given date/time in the YYYYMMDDhhmmss format
    */
   public static long createYMDhms_From_DateTime(final ZonedDateTime zonedDateTime) {

      final long dtYMDhms = 0

            + (zonedDateTime.getYear() * 10_000_000_000L)
            + (zonedDateTime.getMonthValue() * 100_000_000L)
            + (zonedDateTime.getDayOfMonth() * 1_000_000L)

            + (zonedDateTime.getHour() * 10_000L)
            + (zonedDateTime.getMinute() * 100L)
            + zonedDateTime.getSecond();

      return dtYMDhms;
   }

   public static ZonedDateTime determineSunriseTimes(final ZonedDateTime zonedDateTime,
                                                     final double latitude,
                                                     final double longitude) {

      final SunTimes times = createSunTimes(zonedDateTime, latitude, longitude);

      return times.getRise();
   }

   public static ZonedDateTime determineSunsetTimes(final ZonedDateTime zonedDateTime,
                                                    final double latitude,
                                                    final double longitude) {

      final SunTimes times = createSunTimes(zonedDateTime, latitude, longitude);

      return times.getSet();
   }

   /**
    * @return Returns a list with all available time zones which are sorted by zone offset, zone id
    *         and zone name key.
    */
   public static List<TimeZoneData> getAllTimeZones() {

      if (_allSortedTimeZones == null) {

         synchronized (TIME_ZONE_LOCK) {

            // check again, it could be created in another thread
            if (_allSortedTimeZones == null) {

               final int currentYear = LocalDate.now().getYear();

               final ArrayList<TimeZoneData> sortedTimeZones = new ArrayList<>();

               for (final String rawZoneId : ZoneId.getAvailableZoneIds()) {

                  final ZoneId zoneId = ZoneId.of(rawZoneId);
                  final ZoneRules zoneRules = zoneId.getRules();

                  final ZonedDateTime zonedDateTimeWinter = ZonedDateTime.of(currentYear, 1, 1, 12, 0, 0, 0, zoneId);
                  final ZonedDateTime zonedDateTimeSummer = ZonedDateTime.of(currentYear, 6, 1, 12, 0, 0, 0, zoneId);

                  final ZoneOffset zoneOffsetWinter = zonedDateTimeWinter.getOffset();
                  final ZoneOffset zoneOffsetSummer = zonedDateTimeSummer.getOffset();
                  final int utcTimeZoneSecondsWinter = zoneOffsetWinter.getTotalSeconds();
                  final int utcTimeZoneSecondsSummer = zoneOffsetSummer.getTotalSeconds();

                  final Instant nowInstantWinter = zonedDateTimeWinter.toInstant();
                  final Instant nowInstantSummer = zonedDateTimeSummer.toInstant();

                  final Boolean isDstWinter = zoneRules.isDaylightSavings(nowInstantWinter);
                  final Boolean isDstSummer = zoneRules.isDaylightSavings(nowInstantSummer);

                  final Duration dstDurationWinter = zoneRules.getDaylightSavings(nowInstantWinter);
                  final Duration dstDurationSummer = zoneRules.getDaylightSavings(nowInstantSummer);

                  final String dstSouth = NLS.bind(
                        Messages.Time_Tools_DST_South,
                        printDSTDuration(dstDurationWinter.getSeconds() * 1000));

                  final String dstNorth = NLS.bind(
                        Messages.Time_Tools_DST_North,
                        printDSTDuration(dstDurationSummer.getSeconds() * 1000));

                  final String dst = UI.EMPTY_STRING
                        + (isDstWinter ? dstSouth : UI.EMPTY_STRING)
                        + (isDstSummer ? dstNorth : UI.EMPTY_STRING);

                  final String label = UI.EMPTY_STRING
                        + printOffset(utcTimeZoneSecondsWinter, false) + UI.SPACE4
                        + printOffset(utcTimeZoneSecondsSummer, false) + UI.SPACE4
                        + zoneId.getId()
                        + (dst.length() == 0
                              ? UI.EMPTY_STRING
                              : UI.DASH_WITH_DOUBLE_SPACE + dst);

                  final TimeZoneData timeZone = new TimeZoneData();

                  timeZone.label = label;
                  timeZone.zoneId = zoneId.getId();
                  timeZone.zoneOffsetSeconds = utcTimeZoneSecondsWinter;

                  sortedTimeZones.add(timeZone);
               }

               Collections.sort(sortedTimeZones, (timeZoneData1, timeZoneData2) -> {

                  int result = timeZoneData1.zoneId.compareTo(timeZoneData2.zoneId);

                  if (result == 0) {
                     result = timeZoneData1.zoneOffsetSeconds - timeZoneData2.zoneOffsetSeconds;
                  }

                  return result;
               });

               _allSortedTimeZones = sortedTimeZones;
            }
         }
      }

      return _allSortedTimeZones;
   }

   /**
    * @return Returns the time zone which is defined in the preferences.
    */
   public static ZoneId getDefaultTimeZone() {

      return _defaultTimeZoneId;
   }

   /**
    * @return Returns the time zone ID which is defined in the preferences.
    */
   public static String getDefaultTimeZoneId() {

      return _defaultTimeZoneId.getId();
   }

   /**
    * @return Returns the time zone offset for the default time zone.
    */
   public static String getDefaultTimeZoneOffset() {

      final ZonedDateTime zdt = ZonedDateTime.now();
      final int tzOffset = zdt.getOffset().getTotalSeconds();

      final Period period = new Period(tzOffset * 1000L);

      return period.toString(DURATION_FORMATTER);
   }

   /**
    * @return Returns the app first day of week
    */
   public static DayOfWeek getFirstDayOfWeek() {

      return calendarWeek.getFirstDayOfWeek();
   }

   /**
    * @param year
    *
    * @return Returns the number of days in a year
    */
   public static int getNumberOfDaysWithYear(final int year) {

      return Year.of(year).length();
   }

   /**
    * @param year
    *
    * @return Returns the number of weeks in a year, this do NOT include weeks which are belonging
    *         to other week years, e.g. 1.1.2012 is week 52 in weekyear 2011
    */
   public static int getNumberOfWeeksWithYear(final int year) {

      /*
       * The date MUST not be in the first or last week of the year, this is very tricky to get
       * the number of weeks in a year, found in the www.
       */
      final LocalDate date = _dateToGetNumOfWeeks.withYear(year);
      final ValueRange range = date.range(calendarWeek.weekOfWeekBasedYear());

      final long numOfWeeks = range.getMaximum();

      return (int) numOfWeeks;
   }

   /**
    * @param timeZoneId
    *
    * @return Returns the timezone for the ID or <code>null</code> when not available.
    */
   private static TimeZoneData getTimeZone(final String timeZoneId) {

      final List<TimeZoneData> allTimeZones = getAllTimeZones();

      for (final TimeZoneData timeZone : allTimeZones) {

         if (timeZone.zoneId.equals(timeZoneId)) {
            return timeZone;
         }
      }

      return null;
   }

   public static TimeZoneData getTimeZone_ByIndex(final int selectedTimeZoneIndex) {

      final List<TimeZoneData> allTimeZone = getAllTimeZones();

      if (selectedTimeZoneIndex == -1) {
         return allTimeZone.get(0);
      }

      final TimeZoneData selectedTimeZone = allTimeZone.get(selectedTimeZoneIndex);

      return selectedTimeZone;
   }

   /**
    * @param latitude
    * @param longitude
    *
    * @return Returns the time zone index in {@link #getAllTimeZones()}, when latitude is
    *         {@link Double#MIN_VALUE} then the time zone index for the default time zone is
    *         returned.
    */
   public static int getTimeZoneIndex(final double latitude, final double longitude) {

      TimeZoneData timeZoneData = null;

      if (latitude != Double.MIN_VALUE) {

         final String timeZoneIdFromLatLon = TimezoneMapper.latLngToTimezoneString(latitude, longitude);
         final TimeZoneData timeZoneFromLatLon = getTimeZone(timeZoneIdFromLatLon);

         timeZoneData = timeZoneFromLatLon;
      }

      if (timeZoneData == null) {

         // use default
         timeZoneData = getTimeZone(_defaultTimeZoneId.getId());
      }

      return getTimeZoneIndex(timeZoneData.zoneId);
   }

   /**
    * @param timeZoneId
    *
    * @return Returns the time zone index for the time zone ID or -1 when not available.
    */
   public static int getTimeZoneIndex(final String timeZoneId) {

      final List<TimeZoneData> allTimeZones = getAllTimeZones();

      for (int timeZoneIndex = 0; timeZoneIndex < allTimeZones.size(); timeZoneIndex++) {

         final TimeZoneData timeZone = allTimeZones.get(timeZoneIndex);

         if (timeZone.zoneId.equals(timeZoneId)) {
            return timeZoneIndex;
         }
      }

      return -1;
   }

   /**
    * @return Returns the time zone index for the default time zone.
    */
   public static int getTimeZoneIndex_Default() {
      return getTimeZoneIndex(_defaultTimeZoneId.getId());
   }

   /**
    * @param timeZoneId
    *
    * @return Returns the time zone index for the time zone ID or the index for the default time
    *         zone when not available.
    */
   public static int getTimeZoneIndex_WithDefault(final String timeZoneId) {

      int tzIndex = getTimeZoneIndex(timeZoneId);

      if (tzIndex == -1) {
         tzIndex = getTimeZoneIndex(_defaultTimeZoneId.getId());
      }

      return tzIndex;
   }

   public static String getUTCISODateTime(final long epochOfMilli) {

      return Instant.ofEpochMilli(epochOfMilli)
            .atZone(TimeTools.UTC)
            .format(DateTimeFormatter.ISO_DATE_TIME);
   }

   /**
    * @param instant
    *
    * @return Returns a zoned date time with the default time zone
    */
   public static ZonedDateTime getZonedDateTime(final Instant instant) {

      return ZonedDateTime.ofInstant(
            instant,
            getDefaultTimeZone());
   }

   /**
    * @param epochOfMilli
    *           The number of milliseconds from 1970-01-01T00:00:00Z
    *
    * @return Returns a zoned date time from epochOfMilli with the default time zone.
    */
   public static ZonedDateTime getZonedDateTime(final long epochOfMilli) {

      return ZonedDateTime.ofInstant(
            Instant.ofEpochMilli(epochOfMilli),
            getDefaultTimeZone());
   }

   /**
    * @param epochOfMilli
    *           The number of milliseconds from 1970-01-01T00:00:00Z
    * @param timeZoneText
    *           Can be <code>null</code> then the default timezome is used
    *
    * @return Returns a zoned date time from epochOfMilli
    */
   public static ZonedDateTime getZonedDateTime(final long epochOfMilli, final String timeZoneText) {

      ZoneId timeZoneID = getDefaultTimeZone();

      if (timeZoneText != null) {

         timeZoneID = ZoneId.of(timeZoneText);
      }

      return ZonedDateTime.ofInstant(
            Instant.ofEpochMilli(epochOfMilli),
            timeZoneID);
   }

   /**
    * @param epochOfMilli
    *           The number of milliseconds from 1970-01-01T00:00:00Z
    * @param timeZoneID
    *           Can be <code>null</code> then the default timezome is used
    *
    * @return Returns a zoned date time from epochOfMilli
    */
   public static ZonedDateTime getZonedDateTime(final long epochOfMilli, final ZoneId timeZoneID) {

      ZoneId timeZoneChecked = timeZoneID;

      if (timeZoneID == null) {
         timeZoneChecked = getDefaultTimeZone();
      }

      return ZonedDateTime.ofInstant(
            Instant.ofEpochMilli(epochOfMilli),
            timeZoneChecked);
   }

   /**
    * @param epochOfMilli
    *           The number of milliseconds from 1970-01-01T00:00:00Z
    *
    * @return Returns a zoned date time from epochOfMilli with the UTC time zone.
    */
   public static ZonedDateTime getZonedDateTimeWithUTC(final long epochOfMilli) {

      return ZonedDateTime.ofInstant(
            Instant.ofEpochMilli(epochOfMilli),
            ZoneOffset.UTC);
   }

   public static boolean isTimeSliceAtNight(final ZonedDateTime sunsetTimes,
                                            final ZonedDateTime sunriseTimes,
                                            final long time) {

      return time >= sunsetTimes.toEpochSecond() || time <= sunriseTimes.toEpochSecond();
   }

   /**
    * @return Return now with the default time zone.
    */
   public static ZonedDateTime now() {

      return ZonedDateTime.now(getDefaultTimeZone());
   }

   /**
    * @return Return now with the default time zone in milliseconds
    */
   public static long nowInMilliseconds() {

      return now().toInstant().toEpochMilli();
   }

   /**
    * @param duration
    *           in milliseconds.
    *
    * @return
    */
   public static String printDSTDuration(final long duration) {

      final Period period = new Period(duration);

      return period.toString(DURATION_FORMATTER);
   }

   /*
    * Copied (and modified) from java.time.ZoneOffset.buildId(int)
    */
   /**
    * @param timeZoneOffset
    *           Time zone offset in seconds
    * @param isDefaultZone
    *           When <code>true</code>, then a star is added to the offset value to indicate the
    *           default zone
    *
    * @return Returns a time offset string
    */
   private static String printOffset(final int timeZoneOffset, final boolean isDefaultZone) {

      if (timeZoneOffset == 0) {

         if (isDefaultZone) {

            return ZERO_00_00_DEFAULT;

         } else {

            return ZERO_00_00;
         }

      } else {

         String tzText = _timeZoneOffsetLabels.get(timeZoneOffset);

         if (tzText == null) {

            // create text

            final int absTotalSeconds = Math.abs(timeZoneOffset);
            final int absHours = absTotalSeconds / SECONDS_PER_HOUR;
            final int absMinutes = (absTotalSeconds / SECONDS_PER_MINUTE) % MINUTES_PER_HOUR;

            final StringBuilder sb = new StringBuilder()
                  .append(timeZoneOffset < 0 ? '-' : '+')
                  .append(absHours < 10 ? '0' : UI.EMPTY_STRING)
                  .append(absHours)
                  .append(absMinutes < 10 ? ZERO_0 : ':')
                  .append(absMinutes);

            final int absSeconds = absTotalSeconds % SECONDS_PER_MINUTE;

            if (absSeconds != 0) {
               sb.append(absSeconds < 10 ? ZERO_0 : ':').append(absSeconds);
            }

            tzText = sb.toString();

            if (isDefaultZone) {
               // mark the default zone with a star
               tzText += UI.SYMBOL_STAR;
            }

            _timeZoneOffsetLabels.put(timeZoneOffset, tzText);
         }

         return tzText;
      }
   }

   /**
    * Define when a calendar week starts for the whole app.
    *
    * @param firstDayOfWeek
    * @param minimalDaysInFirstWeek
    */
   public static void setCalendarWeek(final int firstDayOfWeek, final int minimalDaysInFirstWeek) {

      final DayOfWeek dow = DayOfWeek.SUNDAY.plus(firstDayOfWeek);

      calendarWeek = WeekFields.of(dow, minimalDaysInFirstWeek);
   }

   public static void setDefaultTimeZone(final String selectedTimeZoneId) {

      _defaultTimeZoneId = ZoneId.of(selectedTimeZoneId);
   }

   public static long toEpochMilli(final LocalDate localDate) {

      return localDate.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli();

   }

   /**
    * Converts a {@link LocalDateTime} to the number of milliseconds from the epoch of
    * 1970-01-01T00:00:00Z.
    *
    * @param localDateTime
    *
    * @return
    */
   public static long toEpochMilli(final LocalDateTime localDateTime) {

      return localDateTime.toInstant(ZoneOffset.UTC).toEpochMilli();
   }

   public static long toEpochMilli(final ZonedDateTime zonedDateTime) {

      return zonedDateTime.toInstant().toEpochMilli();
   }

   /**
    * Converts a {@link LocalDateTime} to the number of milliseconds from the epoch of
    * 1970-01-01T00:00:00Z by using the default time zone
    *
    * @param localDate
    *
    * @return
    */
   public static long toEpochMilliWithDefaultTimeZone(final LocalDate localDate) {

      final LocalDateTime localDateTime = localDate.atStartOfDay();
      final ZoneId zoneId = getDefaultTimeZone();
      final ZoneOffset offsetForZone = zoneId.getRules().getOffset(localDateTime);

      return localDateTime.toInstant(offsetForZone).toEpochMilli();
   }

   /**
    * Converts a {@link LocalDateTime} to the number of milliseconds from the epoch of
    * 1970-01-01T00:00:00Z by using the default time zone
    *
    * @param localDateTime
    *
    * @return
    */
   public static long toEpochMilliWithDefaultTimeZone(final LocalDateTime localDateTime) {

      final ZoneId zoneId = getDefaultTimeZone();
      final ZoneOffset offsetForZone = zoneId.getRules().getOffset(localDateTime);

      return localDateTime.toInstant(offsetForZone).toEpochMilli();
   }

   /**
    * @param epochOfMilli
    *           The number of milliseconds from 1970-01-01T00:00:00Z.
    *           <p>
    *           When epoch days are provided, they had to be multiplied with
    *           {@link #DAY_MILLISECONDS}
    *
    * @return Returns a date from epochOfMilli
    */
   public static LocalDate toLocalDate(final long epochOfMilli) {

      return LocalDate.ofEpochDay(epochOfMilli / 86_400_000L);
   }

   /**
    * @param epochOfMilli
    *           The number of milliseconds from 1970-01-01T00:00:00Z
    *
    * @return Returns a zoned date time from epochOfMilli with the default time zone.
    */
   public static LocalDateTime toLocalDateTime(final long epochOfMilli) {

      return LocalDateTime.ofInstant(
            Instant.ofEpochMilli(epochOfMilli),
            ZoneOffset.UTC);
   }

}
