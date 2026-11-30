// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.settings.mount.connectivity;

import com.mhi2.settings.Log;
import com.mhi2.settings.Texts;
import com.mhi2.settings.mount.HmiLanguage;
import com.mhi2.settings.mount.MenuRows;
import de.audi.atip.base.IFrameworkAccess;
import de.audi.atip.hmi.view.IDrawerController;
import de.audi.tghu.connectivity.hmi.evohigh.ConnectivityScreenFactory;
import de.esolutions.hmi.widgets.audi.base.AbstractWidget;
import de.esolutions.hmi.widgets.audi.evo.PropertyObject;
import de.esolutions.hmi.widgets.audi.evo.high.widgets.CompositeRendererHigh;
import de.esolutions.hmi.widgets.audi.evo.widgets.DrawerController;
import de.esolutions.hmi.widgets.audi.evo.widgets.menu.MenuController;
import de.esolutions.hmi.widgets.audi.evo.widgets.menu.MenuItemController;

/*
 * Connection manager's screen factory plus the "CarPlay settings ›" row in its
 * options drawer, right after "Apple CarPlay sound settings" and built like it.
 * Unlike that row it has no visibility condition and is "menu specific", so it is
 * shown whatever device is highlighted, with or without a phone. A failure leaves
 * the drawer stock.
 */
public class ConnectivityScreenFactoryExt extends ConnectivityScreenFactory {
    public ConnectivityScreenFactoryExt(IFrameworkAccess framework) {
        super(framework);
        HmiLanguage.set(framework);
    }

    /* Stock builds a new drawer on every call. */
    public IDrawerController[] getOptionDrawers(int terminal) {
        IDrawerController[] drawers = super.getOptionDrawers(terminal);
        for (int i = 0; drawers != null && i < drawers.length; i++) {
            if (drawers[i] instanceof DrawerController && ((DrawerController)drawers[i]).getID() == ConnectivityIds.DRAWER_OPTIONS) {
                try {
                    addRow((DrawerController)drawers[i]);
                } catch (Throwable t) {
                    Log.log("connectivity factory: options row failed, drawer left stock: " + t);
                }
            }
        }
        return drawers;
    }

    public String getText(int id) {
        return id == ConnectivityIds.TEXT_ROW ? rowText() : super.getText(id);
    }

    public String getAltText(int id) {
        return id == ConnectivityIds.TEXT_ROW ? rowText() : super.getAltText(id);
    }

    public String getText(int id, int terminal) {
        return id == ConnectivityIds.TEXT_ROW ? rowText() : super.getText(id, terminal);
    }

    /* The settings screen's title. */
    private static String rowText() {
        return Texts.get("screen.main", HmiLanguage.iso());
    }

    private static void addRow(DrawerController drawer) {
        MenuItemController sound = MenuRows.withEvent((AbstractWidget)drawer.getDrawerMain(), ConnectivityIds.EVENT_SOUND_SETTINGS);
        if (sound == null) {
            throw new IllegalStateException("row with event " + ConnectivityIds.EVENT_SOUND_SETTINGS + " not found");
        }
        MenuItemController row = new MenuItemController();
        row.setRenderer(new CompositeRendererHigh(row));
        row.setEvent(ConnectivityIds.EVENT_OPEN);
        row.setLabelId(ConnectivityIds.TEXT_ROW);
        row.setGlassplateInsetsBottom(6);
        row.setGlassplateInsetsTop(7);
        row.setInternalID(ConnectivityIds.INTERNAL_ROW);
        row.setType(4);   /* TYPE_SUBMENU */

        PropertyObject[] stock = drawer.getPropertyObjects();
        int length = stock == null ? 0 : stock.length;
        PropertyObject[] all = new PropertyObject[length + 1];
        if (length > 0) {
            System.arraycopy(stock, 0, all, 0, length);
        }
        all[length] = new PropertyObject(row, ConnectivityIds.ROW_TYPE, ConnectivityIds.CONDITION_TRUE,
            ConnectivityIds.CONDITION_TRUE, new int[] {ConnectivityIds.CONTEXT_CONNECTIVITY}, null, null, null, null);

        MenuController menu = (MenuController)sound.getParent();
        int at = menu.getChildren().indexOf(sound) + 1;
        menu.addWithPosition(row, at);
        drawer.setPropertyObjects(all);
        Log.log("connectivity factory: options row added at " + at + ", property " + length);
    }
}
