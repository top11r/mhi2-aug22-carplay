// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.settings.mount;

import de.esolutions.hmi.widgets.audi.base.AbstractWidget;
import de.esolutions.hmi.widgets.audi.evo.widgets.menu.MenuController;
import de.esolutions.hmi.widgets.audi.evo.widgets.menu.MenuItemController;
import java.util.List;

/* Finding a stock menu row in a widget tree, to place ours next to it. */
public final class MenuRows {
    private MenuRows() {
    }

    /* The first menu row below widget that sends event; null if none. */
    public static MenuItemController withEvent(AbstractWidget widget, int event) {
        if (widget instanceof MenuItemController && widget.getEvent() == event
                && widget.getParent() instanceof MenuController) {
            return (MenuItemController)widget;
        }
        List children = widget.getChildren();
        if (children == null) {
            return null;
        }
        for (int i = 0; i < children.size(); i++) {
            Object child = children.get(i);
            if (child instanceof AbstractWidget) {
                MenuItemController found = withEvent((AbstractWidget)child, event);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
