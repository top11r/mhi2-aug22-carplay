/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 top11r
 *
 * cursor_render: luka-dev's native ring (cursor_overlay.c) as a process of its own, as
 * chefranov's altscreen_render and maneuver_render are on this unit (design D2). It is
 * the client of touch_cursor.jar's ring channel on 127.0.0.1:19812; cursor_render_sup.sh
 * restarts it if it exits. */
#include "cursor_overlay.h"
#include "framework/bus.h"
#include "framework/logging.h"

#include <fcntl.h>
#include <signal.h>
#include <stdlib.h>
#include <unistd.h>

/* One renderer per unit: a second one (supervisor race, manual start) exits at once. A pid
 * file and kill(pid, 0), as the shell supervisors do: fcntl locks fail on QNX's /dev/shmem
 * (every start read as a second copy in the emulator, 2026-12-06). */
#define PID_FILE "/dev/shmem/cursor_render.pid"
static bool single_instance(void) {
    char buf[16] = {0};
    int fd = open(PID_FILE, O_RDONLY);
    if (fd >= 0) {
        ssize_t n = read(fd, buf, sizeof(buf) - 1);
        close(fd);
        int old = n > 0 ? atoi(buf) : 0;
        if (old > 0 && old != (int)getpid() && kill((pid_t)old, 0) == 0) return false;
    }
    fd = open(PID_FILE, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd >= 0) {
        int n = snprintf(buf, sizeof(buf), "%d\n", (int)getpid());
        (void)write(fd, buf, (size_t)n);
        close(fd);
    }
    return true;
}

int main(void) {
    signal(SIGPIPE, SIG_IGN);
    log_open("/tmp/cursor_render.log");
    if (!single_instance()) {
        log_write("INFO", "RENDER", "another cursor_render runs; exiting");
        return 0;
    }
    sigset_t stop;
    sigemptyset(&stop);
    sigaddset(&stop, SIGTERM);
    sigaddset(&stop, SIGINT);
    sigaddset(&stop, SIGHUP);
    pthread_sigmask(SIG_BLOCK, &stop, NULL); /* every thread inherits it; main waits for it */
    cursor_overlay_module.on_init();          /* READY=0 is sticky before the first connect */
    bus_set_periodic_tick(cursor_overlay_tick);
    if (bus_init_port(BUS_PORT_CURSOR) != HOOK_OK) {
        log_write("ERROR", "RENDER", "bus thread failed");
        return 1;
    }
    log_write("INFO", "RENDER", "started, ring channel %d", BUS_PORT_CURSOR);
    int sig = 0;
    sigwait(&stop, &sig);
    log_write("INFO", "RENDER", "signal %d, stopping", sig);
    cursor_overlay_module.on_shutdown();
    return 0;
}
