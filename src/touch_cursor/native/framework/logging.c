/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 top11r */
#include "logging.h"

#include <pthread.h>
#include <stdarg.h>
#include <stdio.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>

#define LOG_MAX_BYTES (256L * 1024L)

static pthread_mutex_t g_log_lock = PTHREAD_MUTEX_INITIALIZER;
static const char *g_path;

void log_open(const char *path) {
    g_path = path;
}

bool log_verbose(void) {
    static int verbose = -1;
    if (verbose < 0) verbose = access("/mnt/app/.mhi2_trace", F_OK) == 0 || access("/mnt/app/.mhi2_trace_all", F_OK) == 0;
    return verbose == 1;
}

void log_write(const char *level, const char *module, const char *fmt, ...) {
    if (!g_path) return;
    pthread_mutex_lock(&g_log_lock);
    struct stat st;
    if (stat(g_path, &st) != 0 || st.st_size < LOG_MAX_BYTES) {
        FILE *f = fopen(g_path, "a");
        if (f) {
            struct timespec ts;
            clock_gettime(CLOCK_REALTIME, &ts);
            fprintf(f, "%ld.%03ld %s %s ", (long)ts.tv_sec, ts.tv_nsec / 1000000L, level, module);
            va_list ap;
            va_start(ap, fmt);
            vfprintf(f, fmt, ap);
            va_end(ap);
            fputc('\n', f);
            fclose(f);
        }
    }
    pthread_mutex_unlock(&g_log_lock);
}
