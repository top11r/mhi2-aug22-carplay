// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.settings.mount.connectivity;

/*
 * Ids of the CarPlay settings entry in Connection manager (module 25): the "CarPlay settings ›" row in
 * the options drawer and the include slot that opens the smartphone interface's
 * exported settings composite (TerminalModeIds.EXPORT), as stock opens Sound's
 * "toneSystem" from "Apple CarPlay sound settings".
 */
public final class ConnectivityIds {
    public static final int MODULE = 25;

    /* Stock: the state that takes the drawer's row events, and the sound row's event. */
    public static final int CONNECTIVITY_CENTER = 2500004;
    public static final int EVENT_SOUND_SETTINGS = 2500227;

    /* Stock: the options drawer and its context (IDrawerContextConnectivity.CONTEXT_CONNECTIVITY_CONNECTIVITY). */
    public static final int DRAWER_OPTIONS = 2500001;
    public static final int CONTEXT_CONNECTIVITY = -601412079;

    /* Ours: the row's event (no stock trigger uses it), focus-restore key and label text. */
    public static final int EVENT_OPEN = 2509001;
    public static final int INTERNAL_ROW = 2509101;
    public static final int TEXT_ROW = 2509000;

    /* PropertyObject: TYPE_MENU_SPECIFIC (not filtered by the highlighted device), CONDITION_TRUE. */
    public static final int ROW_TYPE = 1;
    public static final int CONDITION_TRUE = -2;

    /* AbstractSMM: include slot flags; slot ENTER/COMPLETION triggers; inter-module transition flag. */
    public static final int SLOT_FLAGS = 593;
    public static final int ENTER = 1;
    public static final int COMPLETION = 2;
    public static final int TRANS_INTER_MODULE = 1;

    private ConnectivityIds() {
    }
}
