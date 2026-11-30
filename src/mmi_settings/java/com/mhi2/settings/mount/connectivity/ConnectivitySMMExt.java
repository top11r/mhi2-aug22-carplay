// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.settings.mount.connectivity;

import com.mhi2.settings.Log;
import com.mhi2.settings.mount.SmmArrays;
import com.mhi2.settings.mount.terminalmode.TerminalModeIds;
import de.audi.atip.base.IFrameworkAccess;
import de.audi.tghu.connectivity.sm.ConnectivitySMM;

/*
 * Connection manager's state machine plus the way into CarPlay settings, built like
 * the stock way into "Apple CarPlay sound settings":
 *   connectivityCenter --our row's event--> settings slot     (next to the sound slot)
 *   settings slot --ENTER--> the smartphone interface's exported settings composite
 *   settings slot --COMPLETION--> the sound slot's completion transition (back as from sound settings)
 *
 * Only appends to the stock arrays; if anything throws, the stock arrays stay.
 * init() runs inside the AbstractSMM constructor, before the requested labels are bound.
 */
public class ConnectivitySMMExt extends ConnectivitySMM {
    public ConnectivitySMMExt(IFrameworkAccess framework, int terminal, String name) {
        super(framework, terminal, name);
    }

    protected void init() {
        super.init();
        int[] superstates = this.stateSuperstateList;
        int[] screens = this.stateDHSList;
        int[] flags = this.stateFlagList;
        int[][] triggers = this.stateTriggerEventList;
        int[][] outs = this.stateOutTransList;
        int[][] mediators = this.stateMediatorList;
        int[][] syncTriggers = this.stateSyncTriggerList;
        int[][] syncExitTriggers = this.stateSyncExitTriggerList;
        int[][] syncTargets = this.stateSyncTargetList;
        int[] transFlags = this.transFlagList;
        int[][] transTargets = this.transTrgtStateList;
        int[][] transTargetFlags = this.transTrgtFlagList;
        String[] requested = this.reqExtStateLabelList;
        int[] slots = this.incSlotList;
        int[] slotStates = this.incSlotStateIDList;
        try {
            Log.log("smm connectivity " + this.getTerminalName() + ": " + extend());
        } catch (Throwable t) {
            this.stateSuperstateList = superstates;
            this.stateDHSList = screens;
            this.stateFlagList = flags;
            this.stateTriggerEventList = triggers;
            this.stateOutTransList = outs;
            this.stateMediatorList = mediators;
            this.stateSyncTriggerList = syncTriggers;
            this.stateSyncExitTriggerList = syncExitTriggers;
            this.stateSyncTargetList = syncTargets;
            this.transFlagList = transFlags;
            this.transTrgtStateList = transTargets;
            this.transTrgtFlagList = transTargetFlags;
            this.reqExtStateLabelList = requested;
            this.incSlotList = slots;
            this.incSlotStateIDList = slotStates;
            Log.log("smm connectivity " + this.getTerminalName() + ": left stock: " + t);
        }
    }

    private int base() {
        return ConnectivityIds.MODULE * 100000;
    }

    /* Returns what was added, for the log. */
    private String extend() {
        int center = ConnectivityIds.CONNECTIVITY_CENTER - base();
        int toSound = outOn(center, ConnectivityIds.EVENT_SOUND_SETTINGS);
        int soundSlot = this.transTrgtStateList[toSound - base()][0] - base();
        if (this.stateFlagList[soundSlot] != ConnectivityIds.SLOT_FLAGS) {
            throw new IllegalStateException("sound row does not lead to an include slot: " + (base() + soundSlot));
        }
        int completion = outOn(soundSlot, ConnectivityIds.COMPLETION);

        int label = this.reqExtStateLabelList.length;
        this.reqExtStateLabelList = SmmArrays.append(this.reqExtStateLabelList, TerminalModeIds.EXPORT);

        int slot = base() + this.stateFlagList.length;
        this.stateSuperstateList = SmmArrays.append(this.stateSuperstateList, this.stateSuperstateList[soundSlot]);
        this.stateDHSList = SmmArrays.append(this.stateDHSList, -1);
        this.stateFlagList = SmmArrays.append(this.stateFlagList, ConnectivityIds.SLOT_FLAGS);
        this.stateTriggerEventList = SmmArrays.append(this.stateTriggerEventList,
            new int[] {ConnectivityIds.ENTER, ConnectivityIds.COMPLETION});
        int enter = addTransition(ConnectivityIds.TRANS_INTER_MODULE, -label);
        this.stateOutTransList = SmmArrays.append(this.stateOutTransList, new int[] {enter, completion});
        if (this.stateMediatorList != null) {
            this.stateMediatorList = SmmArrays.append(this.stateMediatorList, null);
        }
        if (this.stateSyncTriggerList != null) {
            this.stateSyncTriggerList = SmmArrays.append(this.stateSyncTriggerList, null);
        }
        if (this.stateSyncExitTriggerList != null) {
            this.stateSyncExitTriggerList = SmmArrays.append(this.stateSyncExitTriggerList, null);
        }
        if (this.stateSyncTargetList != null) {
            this.stateSyncTargetList = SmmArrays.append(this.stateSyncTargetList, null);
        }
        this.incSlotList = SmmArrays.append(this.incSlotList, slot);
        this.incSlotStateIDList = SmmArrays.append(this.incSlotStateIDList, -label);

        int open = addTransition(0, slot);
        this.stateTriggerEventList[center] = SmmArrays.append(this.stateTriggerEventList[center], ConnectivityIds.EVENT_OPEN);
        this.stateOutTransList[center] = SmmArrays.append(this.stateOutTransList[center], open);
        return "slot " + slot + " includes '" + TerminalModeIds.EXPORT + "' (requested -" + label + "), transitions "
            + open + "/" + enter + ", completion " + completion;
    }

    /* The transition a state takes on an event. */
    private int outOn(int state, int event) {
        int[] events = this.stateTriggerEventList[state];
        for (int i = 0; events != null && i < events.length; i++) {
            if (events[i] == event) {
                return this.stateOutTransList[state][i];
            }
        }
        throw new IllegalStateException("state " + (base() + state) + " has no trigger " + event);
    }

    /* Appends a transition to one target (target flags 0, as the stock sound slot's); returns its id. */
    private int addTransition(int flags, int target) {
        int id = base() + this.transFlagList.length;
        this.transFlagList = SmmArrays.append(this.transFlagList, flags);
        this.transTrgtStateList = SmmArrays.append(this.transTrgtStateList, new int[] {target});
        this.transTrgtFlagList = SmmArrays.append(this.transTrgtFlagList, new int[] {0});
        return id;
    }
}
