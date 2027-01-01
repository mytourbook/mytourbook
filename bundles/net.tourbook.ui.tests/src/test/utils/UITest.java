/*******************************************************************************
 * Copyright (C) 2022, 2027 Frédéric Bard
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
package utils;

import net.tourbook.application.PluginProperties;
import net.tourbook.application.TourbookPlugin;

import org.eclipse.swtbot.eclipse.finder.SWTWorkbenchBot;
import org.eclipse.swtbot.eclipse.finder.widgets.SWTBotView;
import org.eclipse.swtbot.swt.finder.utils.SWTBotPreferences;
import org.eclipse.swtbot.swt.finder.widgets.SWTBotShell;
import org.junit.jupiter.api.BeforeEach;

public abstract class UITest {

   protected static SWTWorkbenchBot bot                                     = new SWTWorkbenchBot();
   protected static SWTBotView      tourBookView;

   protected static int             tourBookView_StartTime_Column_Index     = 2;
   protected static int             tourBookView_Calories_Column_Index      = 3;
   protected static int             tourBookView_Distance_Column_Index      = 10;
   protected static int             tourBookView_ElevationGain_Column_Index = 11;
   protected static int             tourBookView_TimeZone_Column_Index      = 15;
   protected static int             tourBookView_ElapsedTime_Column_Index   = 16;
   protected static int             tourBookView_RecordedTime_Column_Index  = 17;
   protected static int             tourBookView_PausedTime_Column_Index    = 18;

   {
      PluginProperties.getInstance().populate(TourbookPlugin.getBundleContext().getBundle());

      SWTBotPreferences.KEYBOARD_LAYOUT = "EN_US"; //$NON-NLS-1$
   }

   @BeforeEach
   void resetWorkbenchBeforeEachTest() {

      final SWTBotShell activeShell = bot.activeShell();

      if (activeShell != null && activeShell.isOpen() && !activeShell.getText().contains("MyTourbook")) { //$NON-NLS-1$
         activeShell.close();
      }

      for (final SWTBotShell shell : bot.shells()) {

         if (shell.isOpen() && shell.getText().contains("MyTourbook")) { //$NON-NLS-1$
            shell.activate();
            break;
         }
      }
   }

}
