// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package de.audi.tghu.connectivity.hmi;

import com.mhi2.settings.Log;
import com.mhi2.settings.mount.connectivity.ConnectivityScreenFactoryExt;
import de.audi.atip.activator.AbstractHMIActivator;
import de.audi.atip.base.IFrameworkAccess;
import de.audi.atip.hmi.HMIConditionBank;
import de.audi.atip.hmi.view.AbstractScreenFactory;
import de.audi.atip.model.ConnectivityModelBank;
import de.audi.tghu.connectivity.hmi.evohigh.ConnectivityConditionBank;
import de.audi.tghu.connectivity.hmi.evohigh.ConnectivityScreenFactory;

/*
 * Replaces the stock Activator of the Connection manager HMI (module 25) on the
 * boot classpath. Same as stock except that the screen factory is ours; it falls
 * back to the stock one if it cannot be made.
 */
public class Activator extends AbstractHMIActivator {
    private ConnectivityScreenFactory instance = null;
    private ConnectivityConditionBank conditionBank;

    public Activator() {
        super(25, "Connectivity", System.getProperty("variant.skin", "EvoHigh"), new ConnectivityModelBank());
    }

    protected synchronized AbstractScreenFactory getScreenFactory() {
        if (this.instance == null) {
            IFrameworkAccess framework = this.getFramework();
            try {
                this.instance = new ConnectivityScreenFactoryExt(framework);
            } catch (Throwable t) {
                Log.log("connectivity factory: left stock: " + t);
                this.instance = new ConnectivityScreenFactory(framework);
            }
        }
        return this.instance;
    }

    public HMIConditionBank getConditionBank() {
        if (this.conditionBank == null) {
            this.conditionBank = new ConnectivityConditionBank((ConnectivityScreenFactory)this.getScreenFactory());
        }
        return this.conditionBank;
    }
}
