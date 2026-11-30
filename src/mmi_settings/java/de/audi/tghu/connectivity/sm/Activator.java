// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package de.audi.tghu.connectivity.sm;

import com.mhi2.settings.Log;
import com.mhi2.settings.mount.connectivity.ConnectivitySMMExt;
import de.audi.atip.activator.AbstractSMMActivator;
import de.audi.atip.base.IFrameworkAccess;

/*
 * Replaces the stock Activator of the Connection manager state machine (module 25)
 * on the boot classpath. Same terminals as stock; each state machine is ours
 * (ConnectivitySMMExt keeps the stock arrays if it cannot extend them).
 */
public class Activator extends AbstractSMMActivator {
    public void init() {
        this.smmList = new ConnectivitySMM[8];
        if (this.framework.isFrontMU()) {
            this.smmList[0] = newSmm(this.framework, 0, "main");
            if (this.framework.isDualView()) {
                this.smmList[2] = newSmm(this.framework, 2, "frontPassenger");
            }
        }
        this.reqActionProxies = ConnectivitySMMActions.REQUIRED_ACTION_PROXY_MODULE_IDS;
    }

    private static ConnectivitySMM newSmm(IFrameworkAccess framework, int terminal, String name) {
        try {
            return new ConnectivitySMMExt(framework, terminal, name);
        } catch (Throwable t) {
            Log.log("smm connectivity " + name + ": left stock: " + t);
            return new ConnectivitySMM(framework, terminal, name);
        }
    }
}
